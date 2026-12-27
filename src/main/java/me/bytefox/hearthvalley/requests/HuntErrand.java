package me.bytefox.hearthvalley.requests;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.api.event.RequestClosed;
import me.bytefox.hearthvalley.api.event.RequestFailed;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.gifts.GiftService;
import me.bytefox.hearthvalley.gifts.Taste;
import me.bytefox.hearthvalley.personality.PersonalityService;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.util.FakePlayer;

/**
 * "Thin out the zombies" or "bring me some bones". Kills count from the moment it is taken, when made by hand or with
 * something shot by its taker, or by another player of the colony near them. Spoils are brought like any other thing.
 * Without monsters in the world nobody asks, and one already asked is off for good.
 */
public final class HuntErrand implements Errand {
    /** The world is peaceful now, or monsters don't come any more. */
    public static final String NO_MONSTERS = "no_monsters";
    /** One in so many is asked for in the author's own way, without a word on which monster. */
    private static final int OWN_WORDS = 3;

    private static final String TARGET = "target";
    private static final String ALSO = "also";
    private static final String COUNT = "count";
    private static final String KILLED = "killed";
    private static final String PLAIN = "own_words";

    private final Requests requests;
    private final Supplier<HuntTargets> hunts;
    private final GiftService gifts;
    private final PersonalityService personalities;
    private final RequestWorld world;
    private final Supplier<List<ServerPlayer>> players;

    public HuntErrand(Requests requests, Supplier<HuntTargets> hunts, GiftService gifts, PersonalityService personalities, RequestWorld world,
                      Supplier<List<ServerPlayer>> players, ModEvents events) {
        this.requests = requests;
        this.hunts = hunts;
        this.gifts = gifts;
        this.personalities = personalities;
        this.world = world;
        this.players = players;
        events.on(RequestFailed.class, failed -> inVain(failed.request()));
        events.on(RequestClosed.class, closed -> {
            if (closed.reason().equals(Ending.UNTAKEN)) {
                inVain(closed.request());
            }
        });
    }

    /** Maybe there is none of it anywhere near. */
    private void inVain(UUID id) {
        Request request = requests.get(id);
        if (request != null && request.kind().equals(id())) {
            requests.rest(ColonyKey.parse(Citizens.colonyOf(request.citizen())), target(request), hunts.get().restDays());
        }
    }

    @Override
    public String id() {
        return RequestKind.HUNT.id();
    }

    @Override
    public Optional<RequestKind> kind() {
        return Optional.of(RequestKind.HUNT);
    }

    // What to ask for

    @Override
    public boolean possible(ICitizenData author, Difficulty difficulty) {
        return !fitting(author, difficulty).isEmpty();
    }

    @Override
    public double eagerness(ICitizenData author) {
        HuntTargets.Eager eager = hunts.get().eager();
        return eager.jobs().contains(Citizens.jobOf(author)) || eager.characters().contains(personalities.archetype(author).id()) ? eager.times() : 1;
    }

    @Override
    public void begin(ICitizenData author, Request request) {
        List<HuntTargets.Target> fitting = fitting(author, request.difficulty());
        begin(request, fitting.get(Dice.random().nextInt(fitting.size())));
        request.data().putBoolean(PLAIN, Dice.random().nextInt(OWN_WORDS) == 0);
    }

    /** All of it is kept with the request: the lists may change before it is done. */
    private static void begin(Request request, HuntTargets.Target target) {
        if (target.loot()) {
            Fetched.ask(request, target.id(), target.count());
            return;
        }
        request.data().putString(TARGET, target.id());
        request.data().putInt(COUNT, target.count());
        ListTag also = new ListTag();
        target.also().stream().sorted().forEach(id -> also.add(StringTag.valueOf(id)));
        request.data().put(ALSO, also);
    }

    private List<HuntTargets.Target> fitting(ICitizenData author, Difficulty difficulty) {
        IColony colony = author.getColony();
        if (!world.monsters(colony)) {
            return List.of();
        }
        boolean nether = players.get().stream().anyMatch(player -> Colonies.member(colony, player.getUUID()) && world.beenToNether(player));
        return hunts.get().of(difficulty).stream().filter(target -> target.exists() && (nether || !hunts.get().nether().contains(target.id()))
                && !requests.rests(ColonyKey.of(colony), target.id()) && !(target.loot() && disliked(author, target.id()))).toList();
    }

    private boolean disliked(ICitizenData author, String item) {
        return gifts.set(author).taste(item).filter(taste -> taste == Taste.DISLIKE || taste == Taste.HATE).isPresent();
    }

    /** A target chosen by hand, and the request for it. */
    public record Chosen(Errand errand, Difficulty difficulty) {
    }

    /** Every target there is, by id. */
    public List<String> targets() {
        return Stream.of(Difficulty.values()).flatMap(difficulty -> hunts.get().of(difficulty).stream()).filter(HuntTargets.Target::exists)
                .map(HuntTargets.Target::id).distinct().toList();
    }

    /** A request for this very target, whoever asks and whatever they think of it; "zombie" is enough for one of the game's own. */
    public Optional<Chosen> asking(String id) {
        for (Difficulty difficulty : Difficulty.values()) {
            for (HuntTargets.Target target : hunts.get().of(difficulty)) {
                if (target.exists() && (target.id().equals(id) || target.id().equals("minecraft:" + id))) {
                    return Optional.of(new Chosen(new Errand() {
                        @Override
                        public String id() {
                            return HuntErrand.this.id();
                        }

                        @Override
                        public boolean possible(ICitizenData author, Difficulty asked) {
                            return asked == difficulty;
                        }

                        @Override
                        public void begin(ICitizenData author, Request request) {
                            HuntErrand.begin(request, target);
                        }
                    }, difficulty));
                }
            }
        }
        return Optional.empty();
    }

    // What is asked

    /** Whether a saved request still says what to hunt and how many. */
    static boolean whole(CompoundTag data) {
        return Fetched.whole(data) || !data.getString(TARGET).isEmpty() && data.getInt(COUNT) > 0;
    }

    private static boolean loot(Request request) {
        return !Fetched.id(request).isEmpty();
    }

    private static String target(Request request) {
        return loot(request) ? Fetched.id(request) : request.data().getString(TARGET);
    }

    /** Each target of the game's own has a line of its own; where there is none, the author's usual one is found by itself. */
    @Override
    public String topic(Request request) {
        return request.data().getBoolean(PLAIN) ? kindOf(loot(request)) : topic(target(request), loot(request));
    }

    static String topic(HuntTargets.Target target) {
        return topic(target.id(), target.loot());
    }

    private static String topic(String target, boolean loot) {
        String name = target.startsWith("minecraft:") ? target.substring("minecraft:".length()) : target.equals(HuntTargets.HOSTILE) ? target : "";
        return name.isEmpty() ? kindOf(loot) : kindOf(loot) + "." + name;
    }

    private static String kindOf(boolean loot) {
        return RequestKind.HUNT.id() + (loot ? ".loot" : "");
    }

    @Override
    public Optional<Need> need(Request request) {
        return Optional.of(loot(request) ? Fetched.need(request) : Need.target(name(target(request)), request.data().getInt(COUNT)));
    }

    private static Component name(String target) {
        return target.equals(HuntTargets.HOSTILE) ? Component.translatable("hearthvalley.request.hunt.hostile")
                : HuntTargets.monster(target).map(type -> (Component) type.getDescription()).orElse(Component.literal(target));
    }

    @Override
    public Set<Item> things(Request request) {
        return loot(request) ? Set.of(Fetched.item(request)) : Set.of();
    }

    @Override
    public Optional<String> over(Request request, IColony colony) {
        if (!world.monsters(colony)) {
            return Optional.of(NO_MONSTERS);
        }
        boolean there = loot(request) ? Fetched.item(request) != Items.AIR
                : target(request).equals(HuntTargets.HOSTILE) || HuntTargets.monster(target(request)).isPresent();
        return there ? Optional.empty() : Optional.of(BringErrand.THING_GONE);
    }

    // The kills

    /** Someone was killed: it counts for each hunt whose taker did it or was near when another of the colony did. */
    public void died(LivingEntity dead, DamageSource source) {
        ServerPlayer hunter = hunter(dead, source);
        if (hunter == null) {
            return;
        }
        requests.each(request -> {
            if (request.kind().equals(id()) && wanted(request, dead) && huntsFor(request, hunter) && requests.stands(request)) {
                count(request, 1);
            }
        });
    }

    /**
     * The player who struck or shot them, or was the last to do so before they burned down: the game itself remembers that
     * for five seconds. Null for anything else, a machine under a player's name too.
     */
    private static ServerPlayer hunter(LivingEntity dead, DamageSource source) {
        Entity by = source.is(DamageTypes.ON_FIRE) ? dead.getLastHurtByMob() : source.getEntity();
        Entity direct = source.getDirectEntity();
        return by instanceof ServerPlayer player && !(player instanceof FakePlayer)
                && (direct == player || direct instanceof Projectile || source.is(DamageTypes.ON_FIRE)) ? player : null;
    }

    private static boolean wanted(Request request, LivingEntity dead) {
        if (loot(request)) {
            return false;
        }
        String target = target(request);
        if (target.equals(HuntTargets.HOSTILE)) {
            return dead instanceof Enemy || dead.getType().getCategory() == MobCategory.MONSTER;
        }
        String id = BuiltInRegistries.ENTITY_TYPE.getKey(dead.getType()).toString();
        return id.equals(target) || request.data().getList(ALSO, Tag.TAG_STRING).contains(StringTag.valueOf(id));
    }

    private boolean huntsFor(Request request, ServerPlayer hunter) {
        if (request.state() != RequestState.TAKEN || request.isBy(hunter.getUUID())) {
            return request.state() == RequestState.TAKEN;
        }
        double near = hunts.get().helperBlocks();
        IColony colony = Citizens.colony(ColonyKey.parse(Citizens.colonyOf(request.citizen())));
        return colony != null && Colonies.member(colony, hunter.getUUID()) && players.get().stream()
                .anyMatch(player -> request.isBy(player.getUUID()) && player.level() == hunter.level() && player.distanceToSqr(hunter) <= near * near);
    }

    /** So many more are killed; nothing for a request that isn't taken, isn't a hunt or is for spoils. */
    public void count(Request request, int kills) {
        if (!request.kind().equals(id()) || request.state() != RequestState.TAKEN || loot(request)) {
            return;
        }
        int count = request.data().getInt(COUNT);
        int killed = Math.min(count, request.data().getInt(KILLED) + kills);
        request.data().putInt(KILLED, killed);
        if (killed == count) {
            requests.done(request);
        } else {
            requests.changed(request);
        }
    }

    // The spoils

    @Override
    public boolean ready(Request request, ServerPlayer player) {
        return loot(request) && Fetched.ready(request, player);
    }

    @Override
    public Bag bag(Request request, ServerPlayer player) {
        return loot(request) ? Fetched.bag(request, player) : Bag.EMPTY;
    }

    @Override
    public boolean handOver(Request request, ServerPlayer player) {
        return loot(request) && Fetched.handOver(request, player);
    }

    @Override
    public Progress progress(Request request) {
        return loot(request) ? Fetched.progress(request) : Progress.of(new Progress.Kills(request.data().getInt(KILLED), request.data().getInt(COUNT)));
    }
}
