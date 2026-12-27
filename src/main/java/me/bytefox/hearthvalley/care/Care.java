package me.bytefox.hearthvalley.care;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.afterlife.Afterlife;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.ColonistCared;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.Guarded;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.feed.Feed;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.voice.Speech;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;

/**
 * Looking after a player who came through trouble ({@link Trouble}: badly hurt, poisoned, or a fight with monsters), once
 * they are back in the colony and nothing has hit them for a while. One friend helps, on the spot, by what the player
 * needs most: poison first, then wounds, then hunger, by whoever does it best; with nothing urgent the nearest friend
 * gives an effect by their job, but only after a fight. If nobody has anything to give, one of them says kind words.
 * A player is helped once in a while and each colonist rests a couple of days from helping that player; words have waits
 * of their own, so they never stand in the way. A guard who is the player's friend goes for whoever hurts them
 * ({@link Defence}). The waits are saved with the world ({@link CareData}), the trouble isn't. Server thread only.
 */
public final class Care {
    /** Rapport from which the player is the colonist's friend. */
    static final int FRIEND = 20;
    /** How often the online players are looked at, in server ticks: a second. */
    private static final int CHECK_TICKS = 20;
    /** Health points in a heart. */
    private static final int HEART = 2;

    /** What took the player's health. */
    public enum Blow {
        MONSTER,
        /** Poison, wither and hunger: no blow at all, the player may be helped while they last. */
        LINGERING,
        /** A fall, fire, a player, an animal: a wound, but no fight. */
        OTHER
    }

    /** A colonist, how far they stand from the player, in blocks, and whether they see them. */
    public record Near(ICitizenData citizen, double distance, BooleanSupplier sees) {
        public Near(ICitizenData citizen, double distance) {
            this(citizen, distance, () -> true);
        }
    }

    /** Does the help in the world. */
    @FunctionalInterface
    public interface Hands {
        /** False if there was nothing to do (no armour to mend, the effect is there already), and someone else may. */
        boolean help(ServerPlayer player, ICitizenData helper, Help help);

        /** Whether the effect would do the player any good now. */
        default boolean takes(ServerPlayer player, CareTable.Effect effect) {
            return true;
        }
    }

    private final Supplier<CareTable> table;
    private final FriendshipService friendship;
    private final Feed feed;
    private final Speech speech;
    private final ModEvents events;
    private final BooleanSupplier enabled;
    private final LongSupplier now;
    private final BiFunction<IColony, ServerPlayer, List<Near>> nearby;
    private final Hands hands;
    private final Guarded guarded = new Guarded("Care");
    private final Map<UUID, Trouble> troubles = new HashMap<>();
    private CareData data = new CareData();

    public Care(Supplier<CareTable> table, FriendshipService friendship, Feed feed, Speech speech, ModEvents events,
                BooleanSupplier enabled, LongSupplier now, BiFunction<IColony, ServerPlayer, List<Near>> nearby, Hands hands) {
        this.table = table;
        this.friendship = friendship;
        this.feed = feed;
        this.speech = speech;
        this.events = events;
        this.enabled = enabled;
        this.now = now;
        this.nearby = nearby;
        this.hands = hands;
    }

    /** The world's waits, once the server has loaded it. */
    public void attach(CareData data) {
        this.data = data;
    }

    /** What is kept for a colonist goes with them, and comes back with them. */
    public void follow(Afterlife afterlife) {
        afterlife.onForget(gone -> data.removeIf(gone));
        afterlife.onPark((from, to) -> data.move(from, to));
        events.on(CitizenCameBack.class, back -> data.move(back.before(), back.after()));
    }

    /** The player lost this much health. */
    public void hurt(ServerPlayer player, Blow blow, float damage) {
        if (!enabled.getAsBoolean()) {
            return;
        }
        CareTable table = this.table.get();
        long time = now.getAsLong();
        Trouble trouble = troubles.computeIfAbsent(player.getUUID(), id -> new Trouble());
        if (blow != Blow.LINGERING) {
            trouble.blow(time);
        }
        if (blow == Blow.MONSTER) {
            trouble.monster(damage, time, table.remembered());
        }
        if (low(player, table)) {
            trouble.wound(time);
        }
    }

    /** The player died or left the game: what they came through is over. */
    public void forget(UUID player) {
        troubles.remove(player);
    }

    public void tick(MinecraftServer server) {
        if (server.getTickCount() % CHECK_TICKS != 0 || !enabled.getAsBoolean()) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            guarded.run(() -> check(player));
        }
    }

    /** Notes how the player is; if they came through trouble and it's calm, a friend near helps or says kind words. */
    public void check(ServerPlayer player) {
        if (!enabled.getAsBoolean()) {
            return;
        }
        UUID id = player.getUUID();
        if (player.isDeadOrDying()) {
            forget(id);
            return;
        }
        CareTable table = this.table.get();
        long time = now.getAsLong();
        if (low(player, table) || poisoned(player)) {
            troubles.computeIfAbsent(id, one -> new Trouble()).wound(time);
        }
        Trouble trouble = troubles.get(id);
        if (trouble == null) {
            return;
        }
        if (trouble.over(time, table.remembered())) {
            forget(id);
            return;
        }
        IColony colony = Colonies.at(player);
        if (colony == null) {
            return;
        }
        if (colony.getRaiderManager().isRaided()) {
            trouble.hold(time, table.remembered());
            return;
        }
        boolean wounded = trouble.wounded(time, table.remembered());
        boolean fought = trouble.fought(time, table.remembered(), table.fightHearts() * HEART);
        if (!wounded && !fought || !trouble.calm(time, table.calmTicks()) || data.waits(id, time)) {
            return;
        }
        boolean hurt = wounded && player.getHealth() < player.getMaxHealth();
        boolean hungry = hungry(player, table);
        if (!fought && !hurt && !hungry && !poisoned(player)) {
            return;
        }
        List<Near> friends = nearby.apply(colony, player).stream()
                .filter(near -> near.distance() <= table.radius() && friendOf(near.citizen(), player)
                        && !near.citizen().getCitizenDiseaseHandler().isSick()
                        && !data.rests(Citizens.key(near.citizen()), id, time) && near.sees().getAsBoolean())
                .sorted(Comparator.comparingDouble(Near::distance)).toList();
        List<Near> grown = friends.stream().filter(near -> !near.citizen().isChild()).toList();
        Optional<ColonistCared> done = Optional.empty();
        if (poisoned(player)) {
            done = best(player, grown, job -> job.cures() != CareTable.Cures.NOTHING, job -> job.cures().ordinal(), Help::cure);
        }
        if (done.isEmpty() && hurt) {
            done = best(player, grown, job -> true, CareTable.Job::hearts, Help::heal);
        }
        if (done.isEmpty() && hungry) {
            done = best(player, grown, CareTable.Job::feeds, job -> 0, job -> Help.of(Help.FOOD));
        }
        if (done.isEmpty() && fought && !low(player, table) && !poisoned(player)) {
            done = effect(player, grown, table);
        }
        done.ifPresentOrElse(cared -> {
            data.helped(Citizens.key(cared.citizen()), id, time, time + table.playerWait(), time + table.colonistRest());
            trouble.close();
            cared(player, cared);
        }, () -> console(player, friends, table, time));
    }

    /** The best at it of those who can; of equals the closest friend, then the nearest. */
    private Optional<ColonistCared> best(ServerPlayer player, List<Near> friends, Predicate<CareTable.Job> can,
                                         Function<CareTable.Job, Integer> skill, Function<CareTable.Job, Help> help) {
        List<Near> able = friends.stream().filter(near -> can.test(job(near.citizen())))
                .sorted(Comparator.<Near>comparingInt(near -> -skill.apply(job(near.citizen())))
                        .thenComparingInt(near -> -friendship.rapport(near.citizen(), player.getUUID()))
                        .thenComparingDouble(Near::distance)).toList();
        for (Near near : able) {
            Optional<ColonistCared> done = give(player, near.citizen(), help.apply(job(near.citizen())));
            if (done.isPresent()) {
                return done;
            }
        }
        return Optional.empty();
    }

    /** The nearest friend the player came up to who has something to give. */
    private Optional<ColonistCared> effect(ServerPlayer player, List<Near> friends, CareTable table) {
        for (Near near : friends) {
            Optional<ColonistCared> done = near.distance() <= table.effectRadius() ? boost(player, near.citizen(), table) : Optional.empty();
            if (done.isPresent()) {
                return done;
            }
        }
        return Optional.empty();
    }

    /** An effect by the colonist's job; a smith looks at the armour first. */
    private Optional<ColonistCared> boost(ServerPlayer player, ICitizenData citizen, CareTable table) {
        CareTable.Job job = job(citizen);
        Optional<ColonistCared> mended = job.mends() ? give(player, citizen, Help.of(Help.REPAIR)) : Optional.empty();
        return mended.isPresent() || job.afterFight() == null ? mended
                : give(player, citizen, Help.effect(Help.BOOST, job.afterFight(), table.effectMinutes()));
    }

    private Optional<ColonistCared> give(ServerPlayer player, ICitizenData citizen, Help help) {
        return hands.help(player, citizen, help) ? Optional.of(new ColonistCared(citizen, player.getUUID(), help.kind())) : Optional.empty();
    }

    /** Nobody had anything to give: the nearest friend who hasn't lately says kind words, a child too. */
    private void console(ServerPlayer player, List<Near> friends, CareTable table, long time) {
        UUID id = player.getUUID();
        if (data.heard(id, time)) {
            return;
        }
        friends.stream().map(Near::citizen).filter(citizen -> !data.said(Citizens.key(citizen), time)).findFirst().ifPresent(citizen -> {
            data.spoke(Citizens.key(citizen), id, time, time + table.playerWait(), time + table.colonistRest());
            cared(player, new ColonistCared(citizen, id, Help.SYMPATHY));
        });
    }

    /**
     * The colonist helps the player by their job now, whatever the waits, health and distance (the debug commands): what
     * the job does best, kind words if that is nothing; what they did.
     */
    public String help(ServerPlayer player, ICitizenData citizen) {
        CareTable table = this.table.get();
        CareTable.Job job = job(citizen);
        Optional<ColonistCared> done = Optional.empty();
        if (!citizen.isChild()) {
            if (poisoned(player) && job.cures() != CareTable.Cures.NOTHING) {
                done = give(player, citizen, Help.cure(job));
            } else if (job.hearts() > CareTable.Job.ANYONE.hearts()) {
                done = give(player, citizen, Help.heal(job));
            } else if (job.feeds()) {
                done = give(player, citizen, Help.of(Help.FOOD));
            } else {
                done = boost(player, citizen, table).or(() -> give(player, citizen, Help.heal(job)));
            }
        }
        ColonistCared cared = done.orElseGet(() -> new ColonistCared(citizen, player.getUUID(), Help.SYMPATHY));
        cared(player, cared);
        return cared.kind();
    }

    /** The colonist bandages the player now, whatever the waits (the debug commands). */
    public boolean bandage(ServerPlayer player, ICitizenData citizen) {
        return now(player, give(player, citizen, Help.heal(CareTable.Job.ANYONE)));
    }

    /** The colonist gives what they have for after a fight now (the debug commands); false if that is nothing. */
    public boolean boost(ServerPlayer player, ICitizenData citizen) {
        return now(player, boost(player, citizen, table.get()));
    }

    private boolean now(ServerPlayer player, Optional<ColonistCared> done) {
        done.ifPresent(cared -> cared(player, cared));
        return done.isPresent();
    }

    /** The player has just fought monsters (the debug commands). */
    public void fought(ServerPlayer player) {
        hurt(player, Blow.MONSTER, table.get().fightHearts() * HEART);
    }

    private void cared(ServerPlayer player, ColonistCared cared) {
        ICitizenData citizen = cared.citizen();
        speech.say(citizen, cared.player(), Help.line(cared.kind()));
        if (!cared.kind().equals(Help.SYMPATHY)) {
            feed.add(ColonyKey.of(citizen.getColony()), "care", List.of(citizen), List.of(player.getGameProfile().getName()));
        }
        events.post(cared);
    }

    /** The game time the waits are counted in, in ticks. */
    long now() {
        return now.getAsLong();
    }

    /** The guard went for whoever hurt the player. */
    public void defended(ICitizenData guard, ServerPlayer player) {
        events.post(new ColonistCared(guard, player.getUUID(), ColonistCared.DEFEND));
    }

    /** Guards who are the player's friends, awake and near enough to go for whoever hurts the player. */
    public List<ICitizenData> defenders(ServerPlayer player) {
        if (!enabled.getAsBoolean()) {
            return List.of();
        }
        IColony colony = Colonies.at(player);
        if (colony == null) {
            return List.of();
        }
        List<ICitizenData> guards = new ArrayList<>();
        for (Near near : nearby.apply(colony, player)) {
            ICitizenData citizen = near.citizen();
            if (near.distance() <= table.get().guardRadius() && citizen.getJob() != null && citizen.getJob().isGuard()
                    && friendOf(citizen, player)) {
                guards.add(citizen);
            }
        }
        return guards;
    }

    private boolean friendOf(ICitizenData citizen, ServerPlayer player) {
        return !citizen.isAsleep() && friendship.rapport(citizen, player.getUUID()) >= FRIEND;
    }

    private CareTable.Job job(ICitizenData citizen) {
        return job(table.get(), citizen);
    }

    static CareTable.Job job(CareTable table, ICitizenData citizen) {
        return table.job(citizen.getJob() == null ? "" : citizen.getJob().getJobRegistryEntry().getKey().getPath());
    }

    private static boolean low(ServerPlayer player, CareTable table) {
        return player.getHealth() < player.getMaxHealth() * table.healthShare();
    }

    private static boolean poisoned(ServerPlayer player) {
        return player.hasEffect(MobEffects.POISON) || player.hasEffect(MobEffects.WITHER);
    }

    private static boolean hungry(ServerPlayer player, CareTable table) {
        return player.getFoodData().getFoodLevel() <= table.foodLevel();
    }

    /** How things stand with the player: for the debug commands. */
    public String status(ServerPlayer player) {
        long time = now.getAsLong();
        CareTable table = this.table.get();
        Trouble trouble = troubles.getOrDefault(player.getUUID(), new Trouble());
        long since = trouble.sinceBlow(time);
        return String.format(Locale.ROOT, "Care %s; health %.1f of %.1f, food %d; wound %s; fight %s, %.1f health lost; last blow %s; "
                        + "next help in %d s; colonists resting: %d",
                enabled.getAsBoolean() ? "on" : "off", player.getHealth(), player.getMaxHealth(), player.getFoodData().getFoodLevel(),
                trouble.wounded(time, table.remembered()) ? "remembered" : "none",
                trouble.fought(time, table.remembered(), table.fightHearts() * HEART) ? "remembered" : "none", trouble.lost(),
                since < 0 ? "none" : since / 20 + " s ago", data.waitLeft(player.getUUID(), time) / 20, data.resting(player.getUUID(), time));
    }

    /** Forgets every wait: for the debug commands. */
    public void reset() {
        troubles.clear();
        data.clear();
    }

    /** The server stopped: the waits stay in the world's file. */
    public void clear() {
        troubles.clear();
        data = new CareData();
    }
}
