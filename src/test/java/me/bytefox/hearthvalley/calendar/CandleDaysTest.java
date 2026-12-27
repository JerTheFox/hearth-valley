package me.bytefox.hearthvalley.calendar;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.UUID;

import org.junit.jupiter.api.Test;

/** The days somebody comes to a candle of their own accord. */
class CandleDaysTest {
    private static int due(int born, int died, int today, int seasonDays) {
        return CandleVisits.due(new Departed(UUID.randomUUID(), "Darcy Abbott", "", "", born, died), new CalendarDate(today, seasonDays));
    }

    @Test
    void onTheirBirthdayAndTheDayTheyDied() {
        assertEquals(1, due(19, 40, 96 + 19, 24));
        assertEquals(1, due(19, 40, 96 + 40, 24));
        assertEquals(0, due(19, 40, 40, 24), "not on the day itself");
        assertEquals(0, due(-1, 40, 96 + 95, 24), "nobody knows when they were born");
    }

    /** The server made the seasons shorter: day 90 is none of a year of 48. */
    @Test
    void aBirthdayOfALongerYearStillComes() {
        assertEquals(1, due(90, -1, 48 + 42, 12));
        assertEquals(1, due(90, -1, 42, 12));
    }
}
