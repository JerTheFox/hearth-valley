package me.bytefox.hearthvalley.advancements;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;

import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.api.event.BirthdayWished;
import me.bytefox.hearthvalley.api.event.BouquetGiven;
import me.bytefox.hearthvalley.api.event.ColonistCared;
import me.bytefox.hearthvalley.api.event.ColonistComforted;
import me.bytefox.hearthvalley.api.event.FriendshipLevelReached;
import me.bytefox.hearthvalley.api.event.GiftGiven;
import me.bytefox.hearthvalley.api.event.HolidayDeedDone;
import me.bytefox.hearthvalley.api.event.LetterWritten;
import me.bytefox.hearthvalley.api.event.MayorBookHandedOver;
import me.bytefox.hearthvalley.api.event.RequestDone;
import me.bytefox.hearthvalley.api.event.RequestHandedIn;
import me.bytefox.hearthvalley.api.event.RequestTaken;
import me.bytefox.hearthvalley.api.event.TalkedToday;
import me.bytefox.hearthvalley.api.event.TasteLearned;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.care.Help;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.gifts.Taste;
import me.bytefox.hearthvalley.requests.RequestKind;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * Gives the mod's advancements to whoever earned them, by what the mod's events say. Someone out of the game gets theirs on
 * login, along with what they did before there were advancements, as far as {@link PastDeeds} knows. Server thread only.
 */
public final class Achievements {
    /** How often colonies are looked at for {@link Achievement#FAMILY}, in server ticks (ten seconds). */
    public static final int CHECK = 200;
    /** The cohesion of a colony that is like a family. */
    public static final int FAMILY_FROM = 90;
    /** Up to so many the game tells of as always; more of them on login come in silence, with one line for all. */
    static final int ONE_BY_ONE = 2;
    static final String FRIEND = "friend";
    static final String BEST = "best";

    private final Supplier<Awards> awards;
    private final Supplier<List<ServerPlayer>> players;
    private final Function<ServerPlayer, Set<Achievement.Step>> past;
    private final ToIntFunction<IColony> cohesion;
    /** Who came into the game with a few to get. */
    private final Set<UUID> waiting = new HashSet<>();

    /**
     * @param players  the players in the game
     * @param past     what a player did, by what the world has saved
     * @param cohesion the colony's cohesion now
     * @param atLeast  whether one level of friendship is as warm as another
     */
    public Achievements(Supplier<Awards> awards, Supplier<List<ServerPlayer>> players, Function<ServerPlayer, Set<Achievement.Step>> past,
                        ToIntFunction<IColony> cohesion, BiPredicate<String, String> atLeast, ModEvents events) {
        this.awards = awards;
        this.players = players;
        this.past = past;
        this.cohesion = cohesion;
        events.on(MayorBookHandedOver.class, handed -> earned(handed.player(), Achievement.ROOT));
        events.on(TalkedToday.class, talked -> earned(talked.player(), Achievement.FIRST_TALK));
        events.on(FriendshipLevelReached.class, reached -> {
            if (atLeast.test(reached.level(), FRIEND)) {
                earned(reached.player(), Achievement.FIRST_FRIEND);
            }
            if (atLeast.test(reached.level(), BEST)) {
                earned(reached.player(), Achievement.BEST_FRIEND);
            }
        });
        events.on(LetterWritten.class, letter -> {
            if (!letter.author().isEmpty()) {
                earned(letter.player(), Achievement.FRIEND_LETTER);
            }
        });
        events.on(ColonistCared.class, cared -> {
            if (!cared.kind().equals(Help.SYMPATHY)) {
                earned(cared.player(), Achievement.CARE);
            }
        });
        events.on(TasteLearned.class, learned -> earned(learned.player(), Achievement.LEARN_TASTE));
        events.on(GiftGiven.class, gift -> {
            if (gift.taste() == Taste.LOVE) {
                earned(gift.player(), Achievement.LOVED_GIFT);
            }
        });
        events.on(BirthdayWished.class, wished -> earned(wished.player(), Achievement.BIRTHDAY));
        events.on(RequestTaken.class, taken -> earned(taken.player(), Achievement.TAKE_REQUEST));
        events.on(ColonistComforted.class, comforted -> earned(comforted.player(), Achievement.BE_THERE));
        events.on(RequestDone.class, done -> {
            if (done.kind().equals(RequestKind.CHECK_ON.id())) {
                earned(done.player(), Achievement.BE_THERE);
            } else if (done.kind().equals(RequestKind.RECONCILE.id())) {
                earned(done.player(), Achievement.MAKE_PEACE);
            }
        });
        events.on(RequestHandedIn.class, done -> earned(done.player(), Achievement.ALL_REQUESTS.step(done.kind())));
        events.on(BouquetGiven.class, bouquet -> earned(bouquet.player(), Achievement.BOUQUET));
        events.on(HolidayDeedDone.class, deed -> earned(deed.player(), Achievement.ALL_SEASONS.step(CalendarDate.SEASONS[deed.date().season()])));
    }

    private void earned(UUID player, Achievement achievement) {
        earned(player, achievement.step());
    }

    /** One out of the game has nowhere to keep it: they get it on login. */
    private void earned(UUID player, Achievement.Step step) {
        players.get().stream().filter(one -> one.getUUID().equals(player)).findFirst().ifPresent(one -> awards.get().give(one, step));
    }

    /**
     * On login: what the player did while away, or before there were advancements. Many at once are given before the game
     * first tells the client of its advancements, and then it shows none of them as new; a few wait for the next
     * {@link #check} and are shown as ever.
     */
    public void welcome(ServerPlayer player) {
        List<Achievement.Step> missing = missing(player);
        if (missing.stream().map(Achievement.Step::achievement).distinct().count() <= ONE_BY_ONE) {
            if (!missing.isEmpty()) {
                waiting.add(player.getUUID());
            }
            return;
        }
        Awards game = awards.get();
        game.quietly(player, () -> missing.forEach(step -> game.give(player, step)));
        long done = missing.stream().map(Achievement.Step::achievement).distinct().filter(one -> game.has(player, one)).count();
        if (done > 0) {
            player.sendSystemMessage(Component.translatable("hearthvalley.advancements.past", (int) done));
        }
    }

    private List<Achievement.Step> missing(ServerPlayer player) {
        Awards game = awards.get();
        return past.apply(player).stream().filter(step -> game.there(player, step.achievement()) && !game.has(player, step)).toList();
    }

    /** Every {@link #CHECK} ticks: the few that waited for their player, and the mayors of a colony like a family. */
    public void check(Collection<IColony> colonies) {
        Awards game = awards.get();
        List<ServerPlayer> without = new ArrayList<>();
        for (ServerPlayer player : players.get()) {
            if (waiting.remove(player.getUUID())) {
                missing(player).forEach(step -> game.give(player, step));
            }
            if (game.there(player, Achievement.FAMILY) && !game.has(player, Achievement.FAMILY)) {
                without.add(player);
            }
        }
        if (without.isEmpty()) {
            return;
        }
        for (IColony colony : colonies) {
            Set<UUID> mayors = Colonies.mayors(colony);
            List<ServerPlayer> theirs = without.stream().filter(player -> mayors.contains(player.getUUID())).toList();
            if (!theirs.isEmpty() && cohesion.applyAsInt(colony) >= FAMILY_FROM) {
                theirs.forEach(player -> game.give(player, Achievement.FAMILY.step()));
            }
        }
    }

    public void clear() {
        waiting.clear();
    }

    /** For {@code /hvdebug}: each advancement and what the player has of it. */
    public List<String> state(ServerPlayer player) {
        Awards game = awards.get();
        List<String> state = new ArrayList<>();
        for (Achievement one : Achievement.values()) {
            String counted = one.criteria().size() == 1 ? "" : " " + one.criteria().stream()
                    .filter(criterion -> game.has(player, one.step(criterion))).toList() + " of " + one.criteria().size();
            state.add(one.id() + ": " + (game.has(player, one) ? "done" : "-") + counted);
        }
        return state;
    }

    /** For {@code /hvdebug}: gives the player all of the advancement or takes it all back; whether anything changed. */
    public boolean set(ServerPlayer player, Achievement achievement, boolean give) {
        boolean changed = false;
        for (String criterion : achievement.criteria()) {
            changed |= set(player, achievement, criterion, give);
        }
        return changed;
    }

    /** The same for one of the things an advancement counts. */
    public boolean set(ServerPlayer player, Achievement achievement, String criterion, boolean give) {
        return give ? awards.get().give(player, achievement.step(criterion)) : awards.get().take(player, achievement.step(criterion));
    }
}
