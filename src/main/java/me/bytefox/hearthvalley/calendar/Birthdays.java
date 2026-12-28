package me.bytefox.hearthvalley.calendar;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.afterlife.Afterlife;
import me.bytefox.hearthvalley.api.event.BirthdayWished;
import me.bytefox.hearthvalley.api.event.CalendarDayStarted;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.ColonistGrewUp;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.feed.Feed;

/**
 * Each colonist's birthday on the colony calendar: a free day of the year, but not today, picked when the calendar first
 * meets them, a child met after its first day the day it does (they were born in the colony). On the day the village
 * hears of it. A player learns a birthday from the colonist or a neighbour and may wish them a happy birthday once a year. Server thread only.
 */
public final class Birthdays {
    private final ColonyCalendar calendar;
    private final Feed feed;
    private final ModEvents events;

    public Birthdays(ColonyCalendar calendar, Feed feed, ModEvents events, Afterlife afterlife) {
        this.calendar = calendar;
        this.feed = feed;
        this.events = events;
        events.on(CalendarDayStarted.class, started -> newDay(started.colony(), started.date()));
        events.on(CitizenCameBack.class, back -> calendar.data().move(back.before(), back.after()));
        events.on(ColonistGrewUp.class, grown -> calendar.date(ColonyKey.of(grown.citizen().getColony())).ifPresent(date ->
                calendar.data().settled(Citizens.key(grown.citizen()), new CalendarData.Settled(date.day(), true, false))));
        afterlife.onForget(gone -> calendar.data().removeIf(gone));
        afterlife.onPark((from, to) -> calendar.data().move(from, to));
    }

    /** A new calendar day: everyone gets a birthday, and the village hears whose it is today. */
    private void newDay(IColony colony, CalendarDate date) {
        List<ICitizenData> today = new ArrayList<>();
        for (ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
            if (birthday(citizen, date) == date.dayOfYear()) {
                today.add(citizen);
            }
        }
        today.forEach(this::tell);
    }

    /** The village hears that it is the colonist's birthday, and the year counts it. */
    private void tell(ICitizenData citizen) {
        ColonyKey colony = ColonyKey.of(citizen.getColony());
        feed.add(colony, "birthday", List.of(citizen), List.of());
        calendar.data().clock(colony).year.birthdays++;
        calendar.data().setDirty();
    }

    /** The colonist's birthday as a day of the year, once the colony's calendar has begun. */
    public Optional<Integer> birthday(ICitizenData citizen) {
        return calendar.date(ColonyKey.of(citizen.getColony())).map(date -> birthday(citizen, date));
    }

    private int birthday(ICitizenData citizen, CalendarDate now) {
        String key = Citizens.key(citizen);
        Integer day = calendar.data().birth(key);
        if (day == null) {
            // A child met after the calendar's first day was born in the colony that day; those living there before get any day.
            boolean born = citizen.isChild() && now.day() > 0;
            day = born ? now.dayOfYear() : free(calendar.data().births(ColonyKey.of(citizen.getColony())), now);
            calendar.data().birth(key, day);
            // Met after the first day: born here, or come to live here this year.
            if (now.day() > 0) {
                CalendarData.Tally year = calendar.data().clock(ColonyKey.of(citizen.getColony())).year;
                if (born) {
                    year.born++;
                } else {
                    year.arrived++;
                    calendar.data().settled(key, new CalendarData.Settled(now.day(), false, false));
                }
            }
        }
        // The server may have made its year shorter since.
        return day % (now.seasonDays() * 4);
    }

    /**
     * A day nobody in the colony has yet, if there is one; any day once the year is full. Never today: the village has
     * heard whose day it is, and this one would pass in silence.
     */
    private static int free(Set<Integer> births, CalendarDate now) {
        int yearDays = now.seasonDays() * 4;
        Set<Integer> taken = births.stream().map(day -> day % yearDays).collect(Collectors.toSet());
        List<Integer> days = new ArrayList<>();
        for (int day = 0; day < yearDays; day++) {
            if (!taken.contains(day) && day != now.dayOfYear()) {
                days.add(day);
            }
        }
        return days.isEmpty() ? (now.dayOfYear() + 1 + Dice.random().nextInt(yearDays - 1)) % yearDays : days.get(Dice.random().nextInt(days.size()));
    }

    /** The colonist's birthday as a date of the current year, for words: season and day. */
    public Optional<CalendarDate> date(ICitizenData citizen) {
        return calendar.date(ColonyKey.of(citizen.getColony())).flatMap(now -> birthday(citizen).map(day ->
                new CalendarDate((now.year() - 1) * now.seasonDays() * 4 + day, now.seasonDays())));
    }

    /** Whether today is the colonist's birthday: a calendar day began today, and it's theirs. */
    public boolean today(ICitizenData citizen) {
        return calendar.today(ColonyKey.of(citizen.getColony())).map(date -> birthday(citizen).orElse(-1) == date.dayOfYear()).orElse(false);
    }

    public boolean knows(ICitizenData citizen, UUID player) {
        return calendar.data().knows(Citizens.key(citizen, player));
    }

    /** The player learns the colonist's birthday; whether it is news to them. */
    public boolean learn(ICitizenData citizen, UUID player) {
        return birthday(citizen).isPresent() && calendar.data().learn(Citizens.key(citizen, player));
    }

    /** Whether the player may wish the colonist a happy birthday now: it's today, and not yet this year. */
    public boolean mayGreet(ICitizenData citizen, UUID player) {
        Integer year = calendar.data().greeted(Citizens.key(citizen, player));
        return today(citizen) && calendar.today(ColonyKey.of(citizen.getColony())).map(date -> year == null || year != date.year()).orElse(false);
    }

    /** The player wished the colonist a happy birthday: whether it counted (once a year, on the day). */
    public boolean greet(ICitizenData citizen, UUID player) {
        if (!mayGreet(citizen, player)) {
            return false;
        }
        calendar.data().greet(Citizens.key(citizen, player), calendar.today(ColonyKey.of(citizen.getColony())).orElseThrow().year());
        learn(citizen, player);
        events.post(new BirthdayWished(citizen, player));
        return true;
    }

    /** Whether the player ever wished a colonist a happy birthday. */
    public boolean everGreeted(UUID player) {
        return calendar.data().wished(player);
    }

    /**
     * For {@code /hearthvalley}: the colonist's birthday becomes today's date and the village hears of it, but nothing else
     * of the day happens again. If today hasn't begun in the colony yet, it becomes the date today will have, and the new
     * day tells of it. Whether anything changed.
     */
    public boolean setToday(ICitizenData citizen) {
        ColonyKey colony = ColonyKey.of(citizen.getColony());
        CalendarDate date = calendar.date(colony).orElse(null);
        if (date == null) {
            return false;
        }
        boolean begun = calendar.today(colony).isPresent();
        int day = begun ? date.dayOfYear() : new CalendarDate(date.day() + 1, date.seasonDays()).dayOfYear();
        String key = Citizens.key(citizen);
        // Whoever the calendar meets only now gets a birthday first, and nobody has heard of it even if it is today.
        boolean met = calendar.data().birth(key) != null;
        if (birthday(citizen, date) == day && met) {
            return false;
        }
        calendar.data().birth(key, day);
        if (begun) {
            tell(citizen);
        }
        return true;
    }
}
