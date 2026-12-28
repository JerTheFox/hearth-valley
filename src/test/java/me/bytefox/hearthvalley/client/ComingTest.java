package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import me.bytefox.hearthvalley.book.MayorBook;
import org.junit.jupiter.api.Test;

class ComingTest {
    private static MayorBook.Calendar calendar(MayorBook.Date date) {
        MayorBook.Year none = new MayorBook.Year(0, 0, 0, 0, 0, 0);
        return new MayorBook.Calendar("Bytefox", 1, date, true, "", 24, List.of(new MayorBook.Day(95, "year_end"), new MayorBook.Day(5, "founding")),
                List.of(new MayorBook.Birthday(94, 7), new MayorBook.Birthday(93, 8), new MayorBook.Birthday(95, 9)), none, none, List.of(), null, List.of(), List.of());
    }

    @Test
    void theSoonestFirstOverTheTurnOfTheYearAndTodayLast() {
        // Winter, day 22: day 93 of the year, whose birthday comes again in a year.
        var ahead = Coming.after(calendar(new MayorBook.Date(3, 22, 1)));
        assertEquals(List.of(new Coming(1, 94, "", 7), new Coming(2, 95, "year_end", -1), new Coming(2, 95, "", 9), new Coming(8, 5, "founding", -1),
                new Coming(96, 93, "", 8)), ahead);
    }

    private static List<Coming> near(int today, int seasonDays, List<MayorBook.Day> holidays, List<MayorBook.Birthday> birthdays) {
        return near(today, true, seasonDays, holidays, birthdays);
    }

    private static List<Coming> near(int today, boolean begun, int seasonDays, List<MayorBook.Day> holidays, List<MayorBook.Birthday> birthdays) {
        MayorBook.Year none = new MayorBook.Year(0, 0, 0, 0, 0, 0);
        MayorBook.Date date = new MayorBook.Date(today / seasonDays, today % seasonDays + 1, 1);
        return Coming.near(new MayorBook.Calendar("Bytefox", 1, date, begun, "", seasonDays, holidays, birthdays, none, none, List.of(), null, List.of(), List.of()),
                citizen -> citizen != 99);
    }

    @Test
    void theVillageLooksHalfASeasonAhead() {
        assertEquals(List.of(new Coming(12, 32, "", 7)), near(20, 24, List.of(new MayorBook.Day(33, "fair")),
                List.of(new MayorBook.Birthday(32, 7), new MayorBook.Birthday(33, 8))));
        assertEquals(List.of(new Coming(5, 25, "fair", -1)), near(20, 10, List.of(new MayorBook.Day(25, "fair"), new MayorBook.Day(26, "harvest")), List.of()),
                "half of a shorter season");
        assertEquals(List.of(new Coming(12, 6, "", 7)), near(90, 24, List.of(), List.of(new MayorBook.Birthday(6, 7))), "over the turn of the year");
    }

    @Test
    void withNothingSoonTheNextHolidayAlone() {
        assertEquals(List.of(new Coming(13, 33, "fair", -1)), near(20, 24, List.of(new MayorBook.Day(40, "harvest"), new MayorBook.Day(33, "fair")),
                List.of(new MayorBook.Birthday(34, 7), new MayorBook.Birthday(25, 99))), "nor is a birthday of somebody the book doesn't know");
        assertEquals(List.of(), near(20, 24, List.of(), List.of(new MayorBook.Birthday(34, 7))));
    }

    @Test
    void todaysBirthdayComesFirstAndNotInAYear() {
        assertEquals(List.of(new Coming(0, 20, "", 7), new Coming(3, 23, "fair", -1)),
                near(20, 24, List.of(new MayorBook.Day(23, "fair")), List.of(new MayorBook.Birthday(20, 7), new MayorBook.Birthday(20, 99))));
        assertEquals(List.of(new Coming(0, 20, "", 7)), near(20, 24, List.of(new MayorBook.Day(60, "harvest")), List.of(new MayorBook.Birthday(20, 7))));
        assertTrue(new Coming(0, 20, "", 7).when().toString().contains("today"));
    }

    /** A new day of the world, and nobody was in the colony yet: its date is still the last one, and that birthday is over. */
    @Test
    void yesterdaysBirthdayIsntToday() {
        assertEquals(List.of(new Coming(1, 0, "", 8)), near(95, false, 24, List.of(), List.of(new MayorBook.Birthday(95, 7), new MayorBook.Birthday(0, 8))));
    }

    @Test
    void nothingComesBeforeTheCalendarBegins() {
        assertEquals(List.of(), Coming.near(calendar(null), citizen -> true));
        assertEquals(List.of(), Coming.after(calendar(null)));
        assertEquals(List.of(), Coming.after(null));
    }
}
