package me.bytefox.hearthvalley.friendship;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.content.ContentLibrary;

/**
 * Friendship levels with players, from {@code content/friendship.json}: one scale of rapport for the notebook and
 * milestones, how much a talk gives, how a friendship cools without contact and a grudge fades.
 */
public final class FriendshipLevels {
    public static final String FILE = "friendship.json";

    /**
     * @param from the lowest rapport of the level
     * @param rank its place on the scale, 0 the coldest
     */
    public record Level(String id, int from, int rank) {
    }

    /** After {@code graceDays} days without contact rapport drops by {@code perDay} a day, down to the start of its level. */
    private record Cooling(int graceDays, int perDay) {
    }

    /** Below 0 rapport rises by {@code perDay} a day once {@code quietDays} days have passed without a new reason. */
    private record Grudge(int quietDays, int perDay) {
    }

    /** The first talk of the day gives {@code perDay}, up to rapport {@code upTo}. */
    private record Talk(int perDay, int upTo) {
    }

    /**
     * Thanking a colonist for something they did gives {@code gives}, once in {@code everyDays} days; what they did is
     * remembered for {@code occasionDays}, and {@code workDays} days of work without thanks are worth them too.
     */
    private record Thanks(int gives, int everyDays, int occasionDays, int workDays) {
    }

    /** Before the file is read, and when it can't be: one neutral level, nothing cools, talk gives nothing. */
    public static final FriendshipLevels NONE = new FriendshipLevels(List.of(new Level("neutral", -100, 0)), Set.of(), new Cooling(0, 0),
            new Grudge(0, 0), new Talk(0, 0), new Thanks(0, 1, 0, Integer.MAX_VALUE), Map.of("neutral", 1));
    /** The rules this code goes by; 0.4.0 had others, whose files don't say. */
    static final int FORMAT = 2;
    /** How many of their tastes a colonist tells, from each level up, when the file doesn't say. */
    private static final Map<String, Integer> TASTES_TOLD = Map.of("neutral", 1, "friend", 2, "good", 3, "close", 99);

    private final List<Level> levels;
    private final Set<String> milestones;
    private final Cooling cooling;
    private final Grudge grudge;
    private final Talk talk;
    private final Thanks thanks;
    private final Map<String, Integer> tastesTold;

    private FriendshipLevels(List<Level> levels, Set<String> milestones, Cooling cooling, Grudge grudge, Talk talk, Thanks thanks,
                             Map<String, Integer> tastesTold) {
        this.levels = List.copyOf(levels);
        this.milestones = Set.copyOf(milestones);
        this.cooling = cooling;
        this.grudge = grudge;
        this.talk = talk;
        this.thanks = thanks;
        this.tastesTold = Map.copyOf(tastesTold);
    }

    /**
     * The table; a file of older rules is read as the mod's own, a broken one leaves one neutral level, nothing cools and
     * talk gives nothing.
     */
    public static FriendshipLevels parse(String json) {
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (!root.has("format") || root.get("format").getAsInt() != FORMAT) {
                HearthValley.LOGGER.warn("{} is for other rules than this version's, so the mod's own numbers are used. "
                        + "Delete the file to get the new one, then change it again if you like.", FILE);
                root = JsonParser.parseString(ContentLibrary.bundled(FILE)).getAsJsonObject();
            }
            List<Level> read = new ArrayList<>();
            for (JsonElement element : root.getAsJsonArray("levels")) {
                JsonObject level = element.getAsJsonObject();
                read.add(new Level(level.get("id").getAsString(), level.get("from").getAsInt(), read.size()));
            }
            if (read.isEmpty()) {
                throw new IllegalArgumentException("no levels");
            }
            Set<String> marked = new HashSet<>();
            root.getAsJsonArray("milestones").forEach(id -> marked.add(id.getAsString()));
            JsonObject cooling = root.getAsJsonObject("cooling");
            JsonObject grudge = root.getAsJsonObject("grudge");
            JsonObject talk = root.getAsJsonObject("talk");
            JsonObject thanks = root.getAsJsonObject("thanks");
            Map<String, Integer> told = new java.util.HashMap<>(TASTES_TOLD);
            if (root.has("tastesTold")) {
                told.clear();
                root.getAsJsonObject("tastesTold").entrySet().forEach(entry -> told.put(entry.getKey(), entry.getValue().getAsInt()));
            }
            return new FriendshipLevels(read, marked,
                    new Cooling(cooling.get("graceDays").getAsInt(), cooling.get("perDay").getAsInt()),
                    new Grudge(grudge.get("quietDays").getAsInt(), grudge.get("perDay").getAsInt()),
                    new Talk(talk.get("perDay").getAsInt(), talk.get("upTo").getAsInt()),
                    new Thanks(thanks.get("gives").getAsInt(), thanks.get("everyDays").getAsInt(),
                            thanks.get("occasionDays").getAsInt(), thanks.get("workDays").getAsInt()), told);
        } catch (RuntimeException e) {
            HearthValley.LOGGER.warn("{} can't be read, friendship stands still: {}", FILE, e.toString());
            return NONE;
        }
    }

    public Level level(int rapport) {
        Level found = levels.get(0);
        for (Level level : levels) {
            if (rapport >= level.from()) {
                found = level;
            }
        }
        return found;
    }

    /** Whether one level, by its id, is as warm as another or warmer; false if the file has no such level. */
    boolean atLeast(String id, String other) {
        return rank(other) >= 0 && rank(id) >= rank(other);
    }

    /** The level's place on the scale; -1 if the file has no such level. */
    int rank(String id) {
        return levels.stream().filter(level -> level.id().equals(id)).mapToInt(Level::rank).findFirst().orElse(-1);
    }

    /** How many of their tastes a colonist tells at this level: the count of the highest level at or below it, else none. */
    public int tastesTold(Level level) {
        int told = 0;
        int best = -1;
        for (Level each : levels) {
            Integer count = tastesTold.get(each.id());
            if (count != null && each.rank() <= level.rank() && each.rank() > best) {
                best = each.rank();
                told = count;
            }
        }
        return told;
    }

    /** Whether first reaching the level is an occasion. */
    public boolean milestone(Level level) {
        return milestones.contains(level.id());
    }

    /** Rapport after a day {@code daysSinceContact} days after the last contact; a grudge doesn't cool, it fades. */
    public int cooled(int rapport, long daysSinceContact) {
        if (rapport <= 0 || daysSinceContact <= cooling.graceDays()) {
            return rapport;
        }
        int floor = Math.max(0, level(rapport).from());
        return Math.max(floor, rapport - cooling.perDay());
    }

    /** Rapport after a day {@code daysSinceReason} days after the last thing that hurt it; only a grudge fades. */
    public int forgiven(int rapport, long daysSinceReason) {
        return rapport >= 0 || daysSinceReason <= grudge.quietDays() ? rapport : Math.min(0, rapport + grudge.perDay());
    }

    /** What thanks give. */
    public int thanks() {
        return thanks.gives();
    }

    /** Days between thanks to the same colonist. */
    public int thanksEvery() {
        return thanks.everyDays();
    }

    /** Days a colonist's deed can be thanked for. */
    int occasionDays() {
        return thanks.occasionDays();
    }

    /** Days of work without thanks that are worth them. */
    int workDays() {
        return thanks.workDays();
    }

    /** What the day's first talk gives at this rapport. */
    public int talk(int rapport) {
        return Math.max(0, Math.min(talk.perDay(), talk.upTo() - rapport));
    }
}
