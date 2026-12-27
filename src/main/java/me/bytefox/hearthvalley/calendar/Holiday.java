package me.bytefox.hearthvalley.calendar;

import java.util.List;

/**
 * A colony holiday, from {@code content/calendar.json}; its name is the lang key {@code hearthvalley.holiday.<id>}.
 *
 * @param season   0 spring, 1 summer, 2 autumn, 3 winter
 * @param day      day of the season, from 1
 * @param fromYear the first year it is kept (Founding Day isn't on the colony's very first day)
 * @param festive  whether the colony is in a festive mood that day; the Night of Remembrance is quiet
 * @param favours  gifts that count as loved that day: an item id, {@code #tag} or {@code food}
 * @param needs    what must have happened in the colony for it to be kept: {@code death} (someone to remember), or ""
 */
public record Holiday(String id, int season, int day, int fromYear, boolean festive, List<String> favours, String needs) {
    public boolean on(CalendarDate date) {
        return date.season() == season && date.dayOfSeason() == day && date.year() >= fromYear;
    }
}
