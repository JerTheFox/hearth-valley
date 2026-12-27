package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.mood.Mood;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class RealHolidayTest {
    /** The first and the last day are the holiday, the days around them aren't. */
    @ParameterizedTest
    @CsvSource({
            "NEWYEAR, 2026-12-01, 2027-01-07",
            "VALENTINE, 2027-02-14, 2027-02-14",
            "LUNAR, 2027-02-06, 2027-02-12",
            "PATRICK, 2027-03-17, 2027-03-17",
            "EASTER, 2027-03-22, 2027-03-28",
            "FOOLS, 2027-04-01, 2027-04-01",
            "MINECRAFT, 2027-05-17, 2027-05-17",
            "PRIDE, 2027-06-22, 2027-06-28",
            "PIRATE, 2027-09-19, 2027-09-19",
            "HALLOWEEN, 2027-10-31, 2027-11-02"})
    void lastsFromItsFirstDayToItsLast(RealHoliday holiday, LocalDate first, LocalDate last) {
        assertNull(RealHoliday.on(first.minusDays(1)));
        for (LocalDate day = first; !day.isAfter(last); day = day.plusDays(1)) {
            assertEquals(holiday, RealHoliday.on(day), day.toString());
        }
        assertNull(RealHoliday.on(last.plusDays(1)));
    }

    @Test
    void theNewYearIsOneHolidayOnBothSidesOfMidnight() {
        assertEquals(RealHoliday.NEWYEAR, RealHoliday.on(LocalDate.of(2026, 12, 31)));
        assertEquals(RealHoliday.NEWYEAR, RealHoliday.on(LocalDate.of(2027, 1, 1)));
    }

    /** Easter Sundays of the Western churches, the earliest and the latest possible among them. */
    @ParameterizedTest
    @ValueSource(strings = {"2008-03-23", "2024-03-31", "2025-04-20", "2026-04-05", "2028-04-16", "2030-04-21", "2035-03-25", "2038-04-25",
            "2049-04-18", "2076-04-19", "2285-03-22"})
    void easterIsTheWesternOne(LocalDate sunday) {
        assertEquals(sunday, RealHoliday.easter(sunday.getYear()));
        for (LocalDate day = sunday.minusDays(6); !day.isAfter(sunday); day = day.plusDays(1)) {
            RealHoliday shorter = day.getMonthValue() == 3 && day.getDayOfMonth() == 17 ? RealHoliday.PATRICK
                    : day.getMonthValue() == 4 && day.getDayOfMonth() == 1 ? RealHoliday.FOOLS : null;
            assertEquals(shorter == null ? RealHoliday.EASTER : shorter, RealHoliday.on(day), day.toString());
        }
        assertNotEquals(RealHoliday.EASTER, RealHoliday.on(sunday.minusDays(7)));
        assertNotEquals(RealHoliday.EASTER, RealHoliday.on(sunday.plusDays(1)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-02-17", "2028-01-26", "2033-01-31", "2034-02-19", "2050-01-23", "2061-01-21", "2075-02-15"})
    void theLunarNewYearIsInTheTable(LocalDate first) {
        assertNotEquals(RealHoliday.LUNAR, RealHoliday.on(first.minusDays(1)));
        assertEquals(RealHoliday.LUNAR, RealHoliday.on(first));
        assertEquals(RealHoliday.LUNAR, RealHoliday.on(first.plusDays(6)));
        assertNull(RealHoliday.on(first.plusDays(7)));
    }

    @Test
    void outsideTheTableThereIsNoLunarNewYear() {
        for (int year : new int[] {2025, 2076, 2077}) {
            for (LocalDate day = LocalDate.of(year, 1, 8); day.getMonthValue() < 3; day = day.plusDays(1)) {
                if (day.getMonthValue() != 2 || day.getDayOfMonth() != 14) {
                    assertNull(RealHoliday.on(day), day.toString());
                }
            }
        }
    }

    /** A new moon every 29.53 days: a mistyped date in the table doesn't stand so far from the one before it. */
    @Test
    void theTableKeepsToTheMoon() {
        LocalDate before = RealHoliday.lunar(2026);
        for (int year = 2027; year <= 2075; year++) {
            LocalDate first = RealHoliday.lunar(year);
            double moons = (first.toEpochDay() - before.toEpochDay()) / 29.530588;
            assertTrue(Math.abs(moons - Math.round(moons)) < 0.05, year + ": " + moons);
            assertTrue(!first.isBefore(LocalDate.of(year, 1, 21)) && !first.isAfter(LocalDate.of(year, 2, 20)), first.toString());
            before = first;
        }
    }

    @Test
    void theShorterHolidayWins() {
        assertEquals(RealHoliday.LUNAR, RealHoliday.on(LocalDate.of(2029, 2, 13)));
        assertEquals(RealHoliday.VALENTINE, RealHoliday.on(LocalDate.of(2029, 2, 14)));
        assertEquals(RealHoliday.LUNAR, RealHoliday.on(LocalDate.of(2029, 2, 15)));
        assertEquals(RealHoliday.PATRICK, RealHoliday.on(LocalDate.of(2008, 3, 17)));
        assertEquals(RealHoliday.EASTER, RealHoliday.on(LocalDate.of(2029, 3, 31)));
        assertEquals(DayOfWeek.SUNDAY, LocalDate.of(2029, 4, 1).getDayOfWeek());
        assertEquals(RealHoliday.FOOLS, RealHoliday.on(LocalDate.of(2029, 4, 1)));
    }

    @Test
    void onlyTheCalmFireChanges() {
        for (Mood mood : Mood.values()) {
            boolean calm = BookStyle.mood(mood.id()).equals(BookStyle.picture("hearth_calm"));
            assertEquals(calm ? RealHoliday.PIRATE : null, RealHoliday.over(mood.id(), true, RealHoliday.PIRATE), mood.id());
        }
        assertEquals(RealHoliday.PIRATE, RealHoliday.over("calm", true, RealHoliday.PIRATE));
        assertNull(RealHoliday.over("festive", true, RealHoliday.PIRATE));
        assertNull(RealHoliday.over("calm", true, null));
    }

    @Test
    void mineColoniesSettingTurnsItOff() {
        assertNull(RealHoliday.over("calm", false, RealHoliday.PIRATE));
    }

    @ParameterizedTest
    @EnumSource(RealHoliday.class)
    void hasAPictureAndAGreetingInBothLanguages(RealHoliday holiday) throws IOException {
        var picture = holiday.picture();
        assertNotNull(getClass().getResource("/assets/" + picture.getNamespace() + "/" + picture.getPath()), picture.toString());
        for (String code : new String[] {"en_us", "ru_ru"}) {
            try (var in = new InputStreamReader(getClass().getResourceAsStream("/assets/hearthvalley/lang/" + code + ".json"), StandardCharsets.UTF_8)) {
                JsonObject lang = JsonParser.parseReader(in).getAsJsonObject();
                assertTrue(lang.has(holiday.greeting()), code + " " + holiday.greeting());
            }
        }
    }
}
