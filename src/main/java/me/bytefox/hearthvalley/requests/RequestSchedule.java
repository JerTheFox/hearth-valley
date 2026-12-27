package me.bytefox.hearthvalley.requests;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.data.DataVersions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

/**
 * When the people of one colony ask for something, who asks and for what. Requests come by the day only: the part of one
 * that is due adds up, and what couldn't be asked on its day is let go, so nothing a player does with a request brings the
 * next one sooner. Knows nothing of the requests themselves: whoever keeps them tells how many are free, and saves this
 * with them. Days are the mod's ({@code GameDays}). Server thread only.
 */
public final class RequestSchedule {
    static final int VERSION = 1;
    private static final String NAME = "a colony's schedule of requests";
    /** Thirds and sevenths of a request add up to a whole one, but for the rounding. */
    private static final double ROUNDING = 1e-6;

    /**
     * A grown-up who can ask today: in the colony, with no request of theirs still open.
     *
     * @param known whether they know one of today's players
     * @param alone whether they are lonely or new here
     */
    public record Asker(int citizen, boolean known, boolean alone) {
    }

    /** A new request. */
    public record Asked(int citizen, RequestKind kind, Difficulty difficulty) {
    }

    /** Whether the colonist could ask for this now: there is somebody to visit, a pair to reconcile, a thing to bring. */
    @FunctionalInterface
    public interface Possible {
        boolean test(int citizen, RequestKind kind, Difficulty difficulty);

        /** How many times as often as others the colonist asks for this kind. */
        default double eagerness(int citizen, RequestKind kind) {
            return 1;
        }

        /** This one is drawn, and the next is chosen when it is already asked: two don't want the same visit. */
        default void drawn(Asked request) {
        }
    }

    /** The part of a request that is due, 0 to 1. */
    private double due;
    /** What is left in the bag, in the order it will be drawn. */
    private List<Difficulty> bag = new ArrayList<>();
    /** The day each kind was last asked for. */
    private final Map<RequestKind, Long> kinds = new EnumMap<>(RequestKind.class);
    /** The day each colonist last asked. */
    private final Map<Integer, Long> asked = new HashMap<>();
    /** By {@code citizen:player}, the day from which the colonist asks this player again. */
    private final Map<String, Long> wary = new HashMap<>();

    /**
     * The requests of a new day; call it once a day.
     *
     * @param players  those who played in the colony today; with nobody, no part of a request adds up
     * @param grownUps all the colony's grown-ups, those who can't ask now too
     * @param free     requests nobody has taken and whose time isn't up; one a player refused is still among them, or a
     *                 refusal would make room for the next
     */
    public List<Asked> day(RequestTable table, long today, Collection<UUID> players, int grownUps, int free, List<Asker> askers, Possible possible) {
        asked.values().removeIf(day -> today - day >= table.askers().everyDays());
        wary.values().removeIf(until -> today >= until);
        due += table.perDay(players.size(), grownUps);
        int whole = (int) (due + ROUNDING);
        due = Math.max(0, due - whole);
        List<Asked> requests = new ArrayList<>();
        for (int i = 0; i < whole && free + requests.size() < table.freeAtOnce(players.size()); i++) {
            draw(table, today, players, askers, possible).ifPresent(request -> {
                requests.add(request);
                possible.drawn(request);
            });
        }
        return requests;
    }

    /** The next request, or nothing if nobody can ask for anything. */
    private Optional<Asked> draw(RequestTable table, long today, Collection<UUID> players, List<Asker> askers, Possible possible) {
        List<Asker> order = order(table, askers.stream().filter(asker -> !asked.containsKey(asker.citizen())
                && players.stream().anyMatch(player -> asks(asker.citizen(), player, today))).toList());
        Optional<Asked> drawn = draw(table, today, bag, order, possible);
        if (drawn.isEmpty()) {
            // Nothing left in the bag can be asked for: a new one, unless that is no better.
            List<Difficulty> next = newBag(table);
            drawn = draw(table, today, next, order, possible);
            if (drawn.isPresent()) {
                bag = next;
            }
        }
        drawn.ifPresent(request -> {
            asked.put(request.citizen(), today);
            kinds.put(request.kind(), today);
        });
        return drawn;
    }

    /** The first difficulty in the bag that somebody can ask for something with, taken out of it; the others stay in their places. */
    private Optional<Asked> draw(RequestTable table, long today, List<Difficulty> from, List<Asker> order, Possible possible) {
        for (Difficulty difficulty : new LinkedHashSet<>(from)) {
            for (Asker asker : order) {
                Optional<RequestKind> kind = kind(table, today, difficulty, asker.citizen(), possible);
                if (kind.isPresent()) {
                    from.remove(difficulty);
                    return Optional.of(new Asked(asker.citizen(), kind.get(), difficulty));
                }
            }
        }
        return Optional.empty();
    }

    private static List<Difficulty> newBag(RequestTable table) {
        List<Difficulty> bag = new ArrayList<>();
        for (Difficulty difficulty : Difficulty.values()) {
            bag.addAll(Collections.nCopies(table.difficulties().get(difficulty).bag(), difficulty));
        }
        Collections.shuffle(bag, Dice.random());
        return bag;
    }

    /** Who is to ask, then the others in case they can't: from the group the dice chose, from anyone if it has nobody. */
    private static List<Asker> order(RequestTable table, List<Asker> askers) {
        List<Asker> order = new ArrayList<>(askers);
        Collections.shuffle(order, Dice.random());
        double roll = Dice.random().nextDouble();
        if (roll < table.askers().known()) {
            order.sort(Comparator.comparing(asker -> !asker.known()));
        } else if (roll < table.askers().known() + table.askers().alone()) {
            order.sort(Comparator.comparing(asker -> !asker.alone()));
        }
        return order;
    }

    private Optional<RequestKind> kind(RequestTable table, long today, Difficulty difficulty, int citizen, Possible possible) {
        Map<RequestKind, Double> weights = new EnumMap<>(RequestKind.class);
        for (RequestKind kind : RequestKind.values()) {
            if (table.has(kind, difficulty) && possible.test(citizen, kind, difficulty)) {
                // One never asked for yet has rested as long as can be.
                Long last = kinds.get(kind);
                weights.put(kind, table.weight(kind, last == null ? Long.MAX_VALUE : today - last) * possible.eagerness(citizen, kind));
            }
        }
        double roll = Dice.random().nextDouble() * weights.values().stream().mapToDouble(Double::doubleValue).sum();
        RequestKind chosen = null;
        for (var entry : weights.entrySet()) {
            chosen = entry.getKey();
            roll -= entry.getValue();
            if (roll < 0) {
                break;
            }
        }
        return Optional.ofNullable(chosen);
    }

    /** The player failed what the colonist asked of them: the colonist won't ask them again for a while. */
    public void failed(RequestTable table, int citizen, UUID player, long today) {
        wary.put(key(citizen, player), today + table.askers().waryDays());
    }

    /** Whether the colonist asks this player for things: they do unless the player let them down lately. */
    public boolean asks(int citizen, UUID player, long today) {
        return today >= wary.getOrDefault(key(citizen, player), Long.MIN_VALUE);
    }

    private static String key(int citizen, UUID player) {
        return Citizens.key(Integer.toString(citizen), player);
    }

    /** Whom it remembers something of, by id. */
    Set<Integer> citizens() {
        Set<Integer> citizens = new HashSet<>(asked.keySet());
        wary.keySet().forEach(key -> citizens.add(Integer.parseInt(Citizens.citizenOf(key))));
        return citizens;
    }

    /** The colonist is gone; their id may soon be somebody else's. */
    public void forget(int citizen) {
        asked.remove(citizen);
        wary.keySet().removeIf(key -> Citizens.isAbout(key, Integer.toString(citizen)));
    }

    /** A colonist brought back from the dead has a new id. */
    public void move(int from, int to) {
        Long day = asked.remove(from);
        if (day != null) {
            asked.put(to, day);
        }
        Citizens.move(wary, Integer.toString(from), Integer.toString(to));
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putDouble("due", due);
        ListTag left = new ListTag();
        bag.forEach(difficulty -> left.add(StringTag.valueOf(difficulty.id())));
        tag.put("bag", left);
        CompoundTag byKind = new CompoundTag();
        kinds.forEach((kind, day) -> byKind.putLong(kind.id(), day));
        tag.put("kinds", byKind);
        CompoundTag byCitizen = new CompoundTag();
        asked.forEach((citizen, day) -> byCitizen.putLong(Integer.toString(citizen), day));
        tag.put("asked", byCitizen);
        CompoundTag byPair = new CompoundTag();
        wary.forEach(byPair::putLong);
        tag.put("wary", byPair);
        return DataVersions.stamp(tag, VERSION);
    }

    /**
     * As saved; a difficulty or a kind this version doesn't know is left out, and so is what can't be read.
     *
     * @param file the file it is a part of
     * @throws IllegalArgumentException if a newer version of the mod saved it
     */
    public static RequestSchedule load(String file, CompoundTag saved) {
        CompoundTag tag = DataVersions.read(NAME, saved.copy(), VERSION);
        RequestSchedule schedule = new RequestSchedule();
        double due = tag.getDouble("due");
        if (due >= 0 && due <= 1) {
            schedule.due = due;
        } else {
            DataVersions.damaged(file);
        }
        for (Tag each : tag.getList("bag", Tag.TAG_STRING)) {
            named(Difficulty.class, each.getAsString()).ifPresent(schedule.bag::add);
        }
        CompoundTag byKind = tag.getCompound("kinds");
        byKind.getAllKeys().forEach(id -> named(RequestKind.class, id).ifPresent(kind -> schedule.kinds.put(kind, byKind.getLong(id))));
        CompoundTag byCitizen = tag.getCompound("asked");
        byCitizen.getAllKeys().forEach(id -> DataVersions.piece(file, "Who asked", () -> schedule.asked.put(Integer.parseInt(id), byCitizen.getLong(id))));
        CompoundTag byPair = tag.getCompound("wary");
        byPair.getAllKeys().forEach(key -> DataVersions.piece(file, "Who was let down", () ->
                schedule.wary.put(key(Integer.parseInt(Citizens.citizenOf(key)), UUID.fromString(Citizens.playerOf(key))), byPair.getLong(key))));
        return schedule;
    }

    private static <E extends Enum<E>> Optional<E> named(Class<E> type, String id) {
        try {
            return Optional.of(Enum.valueOf(type, id.toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
