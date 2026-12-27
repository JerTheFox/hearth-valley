package me.bytefox.hearthvalley.calendar;

import static org.junit.jupiter.api.Assertions.assertEquals;

import me.bytefox.hearthvalley.content.ContentLibrary;
import org.junit.jupiter.api.Test;

class CalendarDateTest {
    /** Year's End is no more, but a server keeps the calendar.json it has edited. */
    @Test
    void aHolidayTheModNoLongerHasIsLeftOut() {
        CalendarTable table = CalendarTable.parse("""
                {"seasonDays": 24, "nearMinutes": 1, "holidays": [{"id": "fair", "season": 1, "day": 1}, {"id": "year_end", "season": 3, "day": 24}]}""");
        assertEquals(java.util.List.of("fair"), table.holidays().stream().map(Holiday::id).toList());
    }

    @Test
    void theFirstDayIsTheFirstOfSpringInYearOne() {
        CalendarDate date = new CalendarDate(0, 24);
        assertEquals(1, date.year());
        assertEquals(0, date.season());
        assertEquals(1, date.dayOfSeason());
    }

    @Test
    void aYearIsFourSeasons() {
        assertEquals(1, new CalendarDate(24, 24).season());
        assertEquals(1, new CalendarDate(24, 24).dayOfSeason());
        assertEquals(3, new CalendarDate(95, 24).season());
        assertEquals(24, new CalendarDate(95, 24).dayOfSeason());
        CalendarDate nextYear = new CalendarDate(96, 24);
        assertEquals(2, nextYear.year());
        assertEquals(0, nextYear.season());
        assertEquals(1, nextYear.dayOfSeason());
    }

    @Test
    void theBundledTableIsFourSeasonsOf24DaysAndAMinute() {
        CalendarTable table = CalendarTable.parse(ContentLibrary.bundled(CalendarTable.FILE));
        assertEquals(24, table.seasonDays());
        assertEquals(96, table.yearDays());
        assertEquals(60 * 20, table.nearTicks());
    }

    @Test
    void aBrokenTableFallsBackToTheDefault() {
        assertEquals(CalendarTable.DEFAULT, CalendarTable.parse("{ not json"));
    }
}
