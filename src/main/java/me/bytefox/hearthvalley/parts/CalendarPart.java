package me.bytefox.hearthvalley.parts;

import java.util.ArrayList;
import java.util.List;

import me.bytefox.hearthvalley.calendar.Birthdays;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.calendar.CalendarPages;
import me.bytefox.hearthvalley.calendar.CalendarTalk;
import me.bytefox.hearthvalley.calendar.Celebrations;
import me.bytefox.hearthvalley.calendar.ColonyCalendar;
import me.bytefox.hearthvalley.calendar.Evenings;
import me.bytefox.hearthvalley.calendar.HolidayActivities;
import me.bytefox.hearthvalley.calendar.HolidayActivity;
import me.bytefox.hearthvalley.calendar.HolidayCustoms;
import me.bytefox.hearthvalley.calendar.Holidays;
import me.bytefox.hearthvalley.calendar.Honors;
import me.bytefox.hearthvalley.calendar.MorningNotice;
import me.bytefox.hearthvalley.events.ModEvents;

/** The colony calendar: birthdays, holidays and what there is to do on them. */
public final class CalendarPart {
    /** Each colony's calendar: a day passes when members spent a few minutes in the colony. */
    public final ColonyCalendar calendar;
    /** When it is evening on a holiday. */
    public final Evenings evenings;
    public final Birthdays birthdays;
    public final HolidayCustoms customs;
    /** What the colony sees and hears of a holiday: a salute, petals, an announcement, congratulations. */
    public final Celebrations celebrations;
    /** The titles the holidays gave, each until its holiday comes round again. */
    public final Honors honors;
    /** What there is for a mayor to do on the holidays. */
    public final HolidayActivities activities;
    /** The same one by one; one added later takes part from then on. */
    public final List<HolidayActivity> all;
    /** The morning's line over the hotbar: today's holiday with the bell, tomorrow's, known birthdays. */
    public final MorningNotice morning;
    public final Holidays holidays;
    /** What the talk menu and the book say of all this. */
    final CalendarTalk talk;
    public final CalendarPages pages;

    CalendarPart(Outside outside, ModEvents events, FriendshipPart people, VoicePart voices, VillagePart village) {
        Tables tables = outside.tables();
        calendar = new ColonyCalendar(tables::calendar, outside::today, events);
        evenings = new Evenings(calendar, events, colony -> colony.getWorld().getDayTime(), colony -> colony.getRaiderManager().isRaided());
        birthdays = new Birthdays(calendar, village.feed, events, people.afterlife);
        customs = new HolidayCustoms(calendar, village.bonds, events);
        celebrations = new Celebrations(outside.sights(voices.pacer), voices.speech, voices.pacer, outside::players);
        honors = new Honors(calendar, events);
        activities = new HolidayActivities(calendar, village.bonds, people.friendship, people.occasions, village.loneliness, village.feed, events,
                honors, celebrations, people.gifts, outside.holidays());
        all = new ArrayList<>(activities.all());
        morning = new MorningNotice(calendar, birthdays, all, events, outside::players);
        holidays = new Holidays(calendar, village.moods, village.feed, events);
        talk = new CalendarTalk(calendar, birthdays, all, honors, people.friendship);
        pages = new CalendarPages(calendar, birthdays, all, honors);
    }

    /** A calendar day as a date: a letter knows only the day it was written on. */
    CalendarDate date(int calendarDay) {
        return new CalendarDate(calendarDay, calendar.table().seasonDays());
    }
}
