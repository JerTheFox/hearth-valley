package me.bytefox.hearthvalley.api.event;

import java.util.UUID;

import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.calendar.CalendarDate;

/**
 * A player did what there is to do on the colony's holiday: brought a bouquet, chose the Craftsperson of the Year, gave a
 * guard a ribbon, shared a treat, helped a newcomer settle in, put a candle down or a present into its box. Each time
 * they do, so on some holidays more than once. Experimental until 1.0.
 *
 * @param holiday the holiday's id in the calendar: "flowers", "fair", "tournament", "harvest", "founding",
 *                "remembrance" or "gift_exchange"
 * @param date    the colony's date
 */
public record HolidayDeedDone(IColony colony, UUID player, String holiday, CalendarDate date) {
}
