package me.bytefox.hearthvalley.mood;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.content.ContentLibrary;

/**
 * What stirs the colony's mood, from {@code content/moods.json}: for each occasion the mood, how strongly, how many game
 * days it takes to fade, whether it holds while a trouble lasts (a raid, an outbreak), whether it breaks into any mood at
 * once (a raid, a death), whether it waits a raid out (a birth) and how long the village mourns; and how strong a mood must be to be felt at all ({@code calm}).
 */
public record MoodTable(double calm, Map<String, Row> rows) {
    public static final String FILE = "moods.json";
    /** The rules this code goes by; 0.4.0 had others, whose files don't say. */
    static final int FORMAT = 2;
    public static final MoodTable NONE = new MoodTable(2, Map.of());
    /** A game day, in ticks. */
    public static final long DAY = 24000;

    public record Row(Mood mood, double strength, long fadeTicks, boolean ongoing, boolean urgent, boolean waits, Mourning mourning) {
        static final Row CALM = new Row(Mood.CALM, 0, 1, false, false, false, null);
    }

    /**
     * How long the whole village mourns, in game days: {@code days}, and {@code daysByClose} times the share of its
     * people who were close to the dead, {@code most} at most, and no more than {@code mostAWeek} in seven days.
     */
    public record Mourning(double days, double daysByClose, double most, double mostAWeek) {
        long ticks(int close, int residents) {
            return Math.round(DAY * Math.min(most, days + daysByClose * close / Math.max(1, residents)));
        }
    }

    public Row row(String occasion) {
        return rows.getOrDefault(occasion, Row.CALM);
    }

    public static MoodTable parse(String json) {
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (!root.has("format") || root.get("format").getAsInt() != FORMAT) {
                HearthValley.LOGGER.warn("{} is for other rules than this version's, so the mod's own numbers are used. "
                        + "Delete the file to get the new one, then change it again if you like.", FILE);
                root = JsonParser.parseString(ContentLibrary.bundled(FILE)).getAsJsonObject();
            }
            Map<String, Row> rows = new HashMap<>();
            root.getAsJsonObject("occasions").entrySet().forEach(entry -> {
                JsonObject row = entry.getValue().getAsJsonObject();
                rows.put(entry.getKey(), new Row(Mood.valueOf(row.get("mood").getAsString().toUpperCase(Locale.ROOT)),
                        row.get("strength").getAsDouble(),
                        row.has("fadeDays") ? Math.max(1, Math.round(row.get("fadeDays").getAsDouble() * DAY)) : 1,
                        flag(row, "ongoing"), flag(row, "urgent"), flag(row, "waits"), mourning(row)));
            });
            return new MoodTable(root.get("calm").getAsDouble(), Map.copyOf(rows));
        } catch (RuntimeException e) {
            HearthValley.LOGGER.warn("{} can't be read, the colonies stay calm: {}", FILE, e.toString());
            return NONE;
        }
    }

    private static boolean flag(JsonObject row, String name) {
        return row.has(name) && row.get(name).getAsBoolean();
    }

    private static Mourning mourning(JsonObject row) {
        if (!row.has("mourning")) {
            return null;
        }
        JsonObject mourning = row.getAsJsonObject("mourning");
        return new Mourning(mourning.get("days").getAsDouble(), mourning.get("daysByClose").getAsDouble(),
                mourning.get("most").getAsDouble(), mourning.get("mostAWeek").getAsDouble());
    }
}
