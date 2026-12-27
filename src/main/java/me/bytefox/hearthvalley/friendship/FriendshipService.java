package me.bytefox.hearthvalley.friendship;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.afterlife.Afterlife;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.FriendshipLevelReached;
import me.bytefox.hearthvalley.api.event.RapportChanged;
import me.bytefox.hearthvalley.api.event.TalkedToday;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;

/**
 * Friendship of colonists with players: a talk raises it once a day, any change posts {@link RapportChanged},
 * the first time a warm level is reached posts {@link FriendshipLevelReached}, and without contact it cools day by day, as a
 * grudge fades.
 * Days come from {@code today} (game days until the colony calendar). Server thread only.
 */
public final class FriendshipService {
    private final Supplier<FriendshipLevels> levels;
    private final LongSupplier today;
    private final ModEvents events;
    /** Whether a player has been in the game today: an absent player's friendships wait. */
    private final Predicate<UUID> present;
    /** Who hears of every talk, not of the day's first alone. */
    private final List<BiConsumer<ICitizenData, UUID>> listeners = new ArrayList<>();
    private FriendshipData data = new FriendshipData();

    public FriendshipService(Supplier<FriendshipLevels> levels, LongSupplier today, ModEvents events, Afterlife afterlife) {
        this(levels, today, events, afterlife, player -> true);
    }

    public FriendshipService(Supplier<FriendshipLevels> levels, LongSupplier today, ModEvents events, Afterlife afterlife,
                             Predicate<UUID> present) {
        this.levels = levels;
        this.today = today;
        this.events = events;
        this.present = present;
        events.on(CitizenCameBack.class, back -> data.move(back.before(), back.after()));
        afterlife.onForget(citizen -> data.removeIf(citizen));
        afterlife.onPark((from, to) -> data.move(from, to));
    }

    /** The world's friendships, once the server has loaded it. */
    public void attach(FriendshipData data) {
        this.data = data;
    }

    public int rapport(ICitizenData citizen, UUID player) {
        return data.bond(key(citizen, player)).rapport();
    }

    /** Friendship in half hearts, 0 to 10: a heart for every 20 rapport. */
    public static int halfHearts(int rapport) {
        return Math.max(0, Math.min(10, rapport / 10));
    }

    public FriendshipLevels.Level level(ICitizenData citizen, UUID player) {
        return levels.get().level(rapport(citizen, player));
    }

    /** How many of their tastes the colonist tells this player, by their friendship. */
    public int tastesTold(ICitizenData citizen, UUID player) {
        return levels.get().tastesTold(level(citizen, player));
    }

    /** The day any player last talked with, praised or gave the colonist something; -1 if nobody ever did. */
    public long lastContact(ICitizenData citizen) {
        return data.of(Citizens.key(citizen)).values().stream().mapToLong(Bond::contact).max().orElse(-1);
    }

    /** The day any of these players (a colony's mayors) last had contact with the colonist; -1 if none ever did. */
    public long lastContact(ICitizenData citizen, Set<UUID> among) {
        return among(citizen, among).mapToLong(Bond::contact).max().orElse(-1);
    }

    /**
     * How the colonist feels about these players (a colony's active mayors) on average: those they have a history with,
     * so one mayor's quarrel is weighed with the others' friendship; empty if none of them has had to do with them.
     */
    public java.util.OptionalDouble average(ICitizenData citizen, Set<UUID> among) {
        return among(citizen, among).filter(bond -> bond.contact() >= 0).mapToInt(Bond::rapport).average();
    }

    /** The colonist's warmest feeling towards any of these players, 0 if none is above it. */
    public int warmest(ICitizenData citizen, Set<UUID> among) {
        return Math.max(0, among(citizen, among).mapToInt(Bond::rapport).max().orElse(0));
    }

    /** The colonist's coldest feeling towards any of these players. */
    public int coldest(ICitizenData citizen, Set<UUID> among) {
        return among(citizen, among).mapToInt(Bond::rapport).min().orElse(0);
    }

    private java.util.stream.Stream<Bond> among(ICitizenData citizen, Set<UUID> players) {
        return data.of(Citizens.key(citizen)).entrySet().stream()
                .filter(entry -> players.stream().anyMatch(player -> player.toString().equals(entry.getKey())))
                .map(Map.Entry::getValue);
    }

    /** The colonist's coldest feeling towards any player: below the warm floor of a quarrel, it's a grudge. */
    public int coldest(ICitizenData citizen) {
        return data.of(Citizens.key(citizen)).values().stream().mapToInt(Bond::rapport).min().orElse(0);
    }

    /** The player talked with the colonist about something: the first talk of the day counts, up to a good friend. */
    public void talked(ICitizenData citizen, UUID player) {
        long day = today.getAsLong();
        Bond bond = data.bond(key(citizen, player));
        if (bond.talked() != day) {
            data.put(key(citizen, player), bond.withTalk(day));
            change(citizen, player, levels.get().talk(bond.rapport()));
            events.post(new TalkedToday(citizen, player));
        } else {
            data.put(key(citizen, player), bond.withContact(day));
        }
        spoke(citizen, player);
    }

    /** Hears of every talk of a player with a colonist, whatever it was about. */
    public void onTalk(BiConsumer<ICitizenData, UUID> listener) {
        listeners.add(listener);
    }

    /** The two have talked; what that does for the friendship is another matter. */
    public void spoke(ICitizenData citizen, UUID player) {
        listeners.forEach(listener -> listener.accept(citizen, player));
    }

    /** Days until the player's thanks count with the colonist again, 0 when they do now: not twice within a week. */
    public long thanksIn(ICitizenData citizen, UUID player) {
        long last = data.bond(key(citizen, player)).praised();
        return last < 0 ? 0 : Math.max(0, last + levels.get().thanksEvery() - today.getAsLong());
    }

    /** The player thanked the colonist for something they did; returns whether it counted. */
    public boolean thanked(ICitizenData citizen, UUID player) {
        if (thanksIn(citizen, player) > 0) {
            return false;
        }
        thankedNow(citizen, player);
        spoke(citizen, player);
        return true;
    }

    /** Thanks that count whenever the last were; the next ordinary ones wait a week from today. */
    public void thankedNow(ICitizenData citizen, UUID player) {
        String key = key(citizen, player);
        data.put(key, data.bond(key).withPraise(today.getAsLong()));
        change(citizen, player, levels.get().thanks());
    }

    /** Something happened between them that changes the rapport by {@code delta}; it counts as contact. */
    public void change(ICitizenData citizen, UUID player, int delta) {
        change(citizen, player, delta, true);
    }

    /** The same for something the player did, or didn't, without coming by: nobody was visited. */
    public void changeFromAfar(ICitizenData citizen, UUID player, int delta) {
        change(citizen, player, delta, false);
    }

    private void change(ICitizenData citizen, UUID player, int delta, boolean met) {
        String key = key(citizen, player);
        Bond before = data.bond(key);
        Bond after = before.withRapport(before.rapport() + delta);
        if (met) {
            after = after.withContact(today.getAsLong());
        }
        if (delta < 0) {
            after = after.withHurt(today.getAsLong());
        }
        FriendshipLevels.Level level = levels.get().level(after.rapport());
        boolean warmer = after.rapport() > before.rapport() && level.rank() > before.reached();
        if (warmer) {
            after = after.withReached(level.rank());
        }
        data.put(key, after);
        if (after.rapport() != before.rapport()) {
            events.post(new RapportChanged(citizen, player, before.rapport(), after.rapport()));
        }
        if (warmer && levels.get().milestone(level)) {
            events.post(new FriendshipLevelReached(citizen, player, level.id()));
        }
    }

    /**
     * A new day: friendships without contact for a while cool a step, and grudges without a new reason fade one. A day the player wasn't in the game doesn't
     * count: their friendships wait. The visit itself grows old all the same if another mayor played the colony; if none
     * did, the colony waits as it was, and the visit with it.
     */
    public void newDay() {
        long day = today.getAsLong();
        FriendshipLevels table = levels.get();
        Map<String, Boolean> played = new HashMap<>();
        data.update((key, bond) -> {
            if (bond.contact() < 0) {
                return bond;
            }
            if (!present.test(UUID.fromString(Citizens.playerOf(key)))) {
                return played.computeIfAbsent(Citizens.colonyOf(key), this::played) ? bond.withMissed() : bond.withStill();
            }
            return bond.withRapport(table.forgiven(table.cooled(bond.rapport(), day - bond.contact() - bond.missed()), day - bond.hurt()));
        });
    }

    /** Whether the player ever had a talk with a colonist who is remembered. */
    public boolean everTalked(UUID player) {
        return data.any(player, bond -> bond.talked() >= 0);
    }

    /** Whether the player's friendship with a colonist who is remembered ever was this warm. */
    public boolean everReached(UUID player, String level) {
        int rank = levels.get().rank(level);
        return rank >= 0 && data.any(player, bond -> bond.reached() >= rank);
    }

    /** Whether one level, by its id, is as warm as another or warmer. */
    public boolean atLeast(String level, String other) {
        return levels.get().atLeast(level, other);
    }

    /** Whether one of the colony's mayors was in the game today. */
    private boolean played(String colony) {
        IColony found = Citizens.colony(ColonyKey.parse(colony));
        return found != null && Colonies.mayors(found).stream().anyMatch(present);
    }

    private static String key(ICitizenData citizen, UUID player) {
        return Citizens.key(citizen, player);
    }
}
