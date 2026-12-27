package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CalendarTabTest {
    @Test
    void whatAHolidayMeansTodayIsSaidOnlyToday() {
        assertTrue(CalendarTab.explained(58, 58, "harvest", null));
        assertFalse(CalendarTab.explained(57, 58, "harvest", null));
        assertFalse(CalendarTab.explained(59, 58, "harvest", null));
    }

    @Test
    void besideItsPageAHolidayIsNotExplainedTwice() {
        assertFalse(CalendarTab.explained(58, 58, "harvest", "harvest"));
        assertTrue(CalendarTab.explained(58, 58, "harvest", "flowers"));
    }
}
