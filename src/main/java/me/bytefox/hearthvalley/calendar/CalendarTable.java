package me.bytefox.hearthvalley.calendar;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.HearthValley;

/**
 * The calendar's settings, from {@code content/calendar.json}: how many days a season has, how many minutes members must
 * spend in the colony over a game day for a calendar day to pass, how a birthday gift counts, the holidays and how often
 * close friends write letters.
 *
 * @param birthdayGift   how many times a birthday gift warms the friendship
 * @param letterChance   the chance a close friend writes to a player on a calendar day; a best friend twice as often
 * @param rareLetter     the chance a good friend does
 * @param lettersAWeek   at most this many letters a player gets in seven calendar days
 * @param keptLetters    read letters a player keeps
 * @param presents       which presents group a writer of each job (MineColonies' job id) sends from
 * @param goodChance     the chance a present is a good one, from a writer in a building of {@code goodFromLevel} or higher
 * @param specialEvery   calendar days between two special presents to a player, at least
 * @param known          whether this is the server's own file; if it couldn't be read, even the length of a season is a guess
 */
public record CalendarTable(int seasonDays, double nearMinutes, int birthdayGift, List<Holiday> holidays, double letterChance,
                            double rareLetter, int lettersAWeek, int keptLetters, java.util.Map<String, String> presents, double goodChance,
                            int goodFromLevel, int specialEvery, boolean known) {
    public static final String FILE = "calendar.json";
    /** A holiday the mod no longer has: a server's own calendar.json and news of old worlds may still name it. */
    public static final String YEAR_END = "year_end";
    /** Before the file is read, and when it can't be: no holidays, no letters. */
    public static final CalendarTable DEFAULT = new CalendarTable(24, 1, 2, List.of(), 0, 0, 0, 10, java.util.Map.of(), 0, 3, 14, false);

    public static CalendarTable parse(String json) {
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            List<Holiday> holidays = new ArrayList<>();
            if (root.has("holidays")) {
                for (JsonElement element : root.getAsJsonArray("holidays")) {
                    JsonObject h = element.getAsJsonObject();
                    if (h.get("id").getAsString().equals(YEAR_END)) {
                        continue;
                    }
                    holidays.add(new Holiday(h.get("id").getAsString(), h.get("season").getAsInt(), h.get("day").getAsInt(),
                            h.has("fromYear") ? h.get("fromYear").getAsInt() : 1, !h.has("festive") || h.get("festive").getAsBoolean(),
                            h.has("favours") ? h.getAsJsonArray("favours").asList().stream().map(JsonElement::getAsString).toList() : List.of(),
                            h.has("needs") ? h.get("needs").getAsString() : ""));
                }
            }
            JsonObject letters = root.has("letters") ? root.getAsJsonObject("letters") : new JsonObject();
            return new CalendarTable(Math.max(1, root.get("seasonDays").getAsInt()), Math.max(0, root.get("nearMinutes").getAsDouble()),
                    root.has("birthdayGift") ? Math.max(1, root.get("birthdayGift").getAsInt()) : 2, List.copyOf(holidays),
                    letters.has("chance") ? letters.get("chance").getAsDouble() : 0,
                    letters.has("goodFriend") ? letters.get("goodFriend").getAsDouble() : 0, letters.has("perWeek") ? letters.get("perWeek").getAsInt() : 0,
                    letters.has("kept") ? letters.get("kept").getAsInt() : 10, presents(letters),
                    letters.has("goodChance") ? letters.get("goodChance").getAsDouble() : 0.25,
                    letters.has("goodFromLevel") ? letters.get("goodFromLevel").getAsInt() : 3,
                    letters.has("specialEvery") ? letters.get("specialEvery").getAsInt() : 14, true);
        } catch (RuntimeException e) {
            HearthValley.LOGGER.warn("{} can't be read, the calendar keeps four seasons of 24 days and no holidays: {}", FILE, e.toString());
            return DEFAULT;
        }
    }

    private static java.util.Map<String, String> presents(JsonObject letters) {
        java.util.Map<String, String> presents = new java.util.HashMap<>();
        if (letters.has("presents")) {
            letters.getAsJsonObject("presents").entrySet().forEach(job -> presents.put(job.getKey(), job.getValue().getAsString()));
        }
        return java.util.Map.copyOf(presents);
    }

    /** The presents group a writer of this job sends from; "" for a job not listed. */
    public String presentsOf(String job) {
        return presents.getOrDefault(job, "");
    }

    /** The same for when it isn't from the server's file, as that one couldn't be read. */
    public CalendarTable guessed() {
        return new CalendarTable(seasonDays, nearMinutes, birthdayGift, holidays, letterChance, rareLetter, lettersAWeek, keptLetters, presents, goodChance,
                goodFromLevel, specialEvery, false);
    }

    public int yearDays() {
        return 4 * seasonDays;
    }

    /** The time members must spend in the colony over a game day, in ticks. */
    public long nearTicks() {
        return Math.round(nearMinutes * 60 * 20);
    }

    /** The holiday on this date, whatever happened in the colony. */
    public Optional<Holiday> holiday(CalendarDate date) {
        return holidays.stream().filter(holiday -> holiday.on(date)).findFirst();
    }
}
