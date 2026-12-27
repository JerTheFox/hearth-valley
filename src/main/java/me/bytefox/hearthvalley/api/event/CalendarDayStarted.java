package me.bytefox.hearthvalley.api.event;

import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.calendar.CalendarDate;

/**
 * A new day of the colony's calendar began: members spent a minute in the colony on a game day. Holidays,
 * birthdays and letters come from it. Experimental until 1.0.
 */
public record CalendarDayStarted(IColony colony, CalendarDate date) {
}
