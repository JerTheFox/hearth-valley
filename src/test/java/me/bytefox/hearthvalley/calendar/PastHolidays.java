package me.bytefox.hearthvalley.calendar;

import java.util.List;

import com.minecolonies.api.colony.IColony;

/** What a holiday is remembered for, as the evening of it would write. */
public final class PastHolidays {
    private PastHolidays() {
    }

    public static void record(ColonyCalendar calendar, IColony colony, String holiday, String event, String... names) {
        calendar.record(colony, holiday, event, List.of(names));
    }
}
