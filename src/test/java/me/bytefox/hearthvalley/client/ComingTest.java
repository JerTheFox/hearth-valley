package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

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

    @Test
    void nothingComesBeforeTheCalendarBegins() {
        assertEquals(List.of(), Coming.after(calendar(null)));
        assertEquals(List.of(), Coming.after(null));
    }
}
