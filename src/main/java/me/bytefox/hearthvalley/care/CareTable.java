package me.bytefox.hearthvalley.care;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.content.ContentLibrary;

/**
 * How friends look after the mayor, from {@code content/care.json}: what counts as trouble and how long it is remembered,
 * how near a friend stands, the waits, and what each job can do. Any grown-up can bandage a wound.
 *
 * @param healthShare  below which share of their health the player is badly hurt
 * @param foodLevel    at which hunger, or less, a friend feeds them
 * @param radius       how near a friend comes to help, in blocks; {@code effectRadius} for an effect after a fight
 * @param fightHearts  hearts lost to monsters that make a fight
 * @param effectMinutes how long an effect after a fight lasts
 * @param jobs         by MineColonies' job id ("healer", "cook")
 */
public record CareTable(double healthShare, int foodLevel, int radius, int effectRadius, int guardRadius, int calmSeconds,
                        int rememberMinutes, int fightHearts, int playerCooldownMinutes, double colonistCooldownDays, int effectMinutes,
                        Cheer cheer, Map<String, Job> jobs) {
    public static final String FILE = "care.json";
    /** The rules the file is written for: 2 since care gives no things. */
    private static final int FORMAT = 2;
    private static final int MINUTE = 60 * 20;
    private static final int DAY = 24000;

    /** Which harmful effects someone can take away: poison and wither, or all of the game's own. */
    public enum Cures { NOTHING, POISON, ALL }

    /** @param level as the player sees it: 1 is the plain effect */
    public record Effect(String id, int level) {
    }

    /**
     * @param heals      what healing by this job is called: bandage, heal or potion
     * @param hearts     hearts healed of ten
     * @param afterFight the effect after a fight with monsters, null for none
     * @param cheer      the effect a close friend gives now and then, null for none
     */
    public record Job(String heals, int hearts, Cures cures, boolean feeds, boolean mends, Effect afterFight, Effect cheer) {
        public static final Job ANYONE = new Job("bandage", 1, Cures.NOTHING, false, false, null, null);
    }

    /**
     * A close friend's cheer: from which friendship, one chance in how many once a day, how many days the same friend
     * waits, and for how long it lasts.
     */
    public record Cheer(int friendship, int oneIn, int restDays, int minutes) {
    }

    /** Before the file is read, and when it can't be: a friend bandages wounds. */
    public static final CareTable DEFAULT = new CareTable(0.5, 10, 8, 4, 24, 10, 3, 3, 15, 2, 5, new Cheer(60, 3, 3, 8), Map.of());

    /** The table; a file of older rules is read as the mod's own. */
    public static CareTable parse(String json) {
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (!root.has("format") || root.get("format").getAsInt() != FORMAT) {
                HearthValley.LOGGER.warn("{} is for other rules than this version's, so the mod's own numbers are used. "
                        + "Delete the file to get the new one, then change it again if you like.", FILE);
                root = JsonParser.parseString(ContentLibrary.bundled(FILE)).getAsJsonObject();
            }
            Map<String, Job> jobs = new HashMap<>();
            root.getAsJsonObject("jobs").entrySet().forEach(entry -> jobs.put(entry.getKey(), job(entry.getValue().getAsJsonObject())));
            JsonObject cheer = root.getAsJsonObject("cheer");
            return new CareTable(root.get("healthShare").getAsDouble(), root.get("foodLevel").getAsInt(), root.get("radius").getAsInt(),
                    root.get("effectRadius").getAsInt(), root.get("guardRadius").getAsInt(), root.get("calmSeconds").getAsInt(),
                    root.get("rememberMinutes").getAsInt(), root.get("fightHearts").getAsInt(), root.get("playerCooldownMinutes").getAsInt(),
                    root.get("colonistCooldownDays").getAsDouble(), root.get("effectMinutes").getAsInt(),
                    new Cheer(cheer.get("friendship").getAsInt(), Math.max(1, cheer.get("oneIn").getAsInt()),
                            cheer.get("restDays").getAsInt(), cheer.get("minutes").getAsInt()), Map.copyOf(jobs));
        } catch (RuntimeException e) {
            HearthValley.LOGGER.warn("{} can't be read, friends only bandage wounds: {}", FILE, e.toString());
            return DEFAULT;
        }
    }

    private static Job job(JsonObject object) {
        return new Job(object.has("heals") ? object.get("heals").getAsString() : Job.ANYONE.heals(),
                object.has("hearts") ? object.get("hearts").getAsInt() : Job.ANYONE.hearts(),
                object.has("cures") ? Cures.valueOf(object.get("cures").getAsString().toUpperCase(Locale.ROOT)) : Cures.NOTHING,
                object.has("feeds") && object.get("feeds").getAsBoolean(), object.has("mends") && object.get("mends").getAsBoolean(),
                effect(object, "afterFight"), effect(object, "cheer"));
    }

    private static Effect effect(JsonObject job, String when) {
        if (!job.has(when)) {
            return null;
        }
        JsonObject effect = job.getAsJsonObject(when);
        return new Effect(effect.get("effect").getAsString(), effect.has("level") ? effect.get("level").getAsInt() : 1);
    }

    /** What a grown-up with this job ("" for none) can do. */
    public Job job(String id) {
        return jobs.getOrDefault(id, Job.ANYONE);
    }

    /** Ticks after the last blow before anyone helps. */
    public long calmTicks() {
        return calmSeconds * 20L;
    }

    /** Ticks a wound or a fight is remembered. */
    public long remembered() {
        return (long) rememberMinutes * MINUTE;
    }

    /** Ticks a player waits between two helps. */
    public long playerWait() {
        return (long) playerCooldownMinutes * MINUTE;
    }

    /** Ticks a colonist rests after helping a player. */
    public long colonistRest() {
        return Math.round(colonistCooldownDays * DAY);
    }
}
