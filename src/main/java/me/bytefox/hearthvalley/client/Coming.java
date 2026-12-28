package me.bytefox.hearthvalley.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;

import me.bytefox.hearthvalley.book.MayorBook;
import net.minecraft.network.chat.Component;

/**
 * Something coming in a colony's calendar.
 *
 * @param in      in how many days, 0 for today
 * @param day     the day of the year, from 0
 * @param holiday the holiday's id, "" for a birthday
 * @param citizen whose birthday it is, -1 for a holiday
 */
record Coming(int in, int day, String holiday, int citizen) {
    boolean feast() {
        return !holiday.isEmpty();
    }

    /** "today", "tomorrow", "in 3 days". */
    Component when() {
        return in == 0 ? Component.translatable("hearthvalley.book.visit.short.today")
                : in == 1 ? Component.translatable("hearthvalley.book.calendar.tomorrow") : Component.translatable("hearthvalley.book.calendar.in", in);
    }

    /** Every holiday and known birthday after today for a year, soonest first; none before the calendar begins. */
    static List<Coming> after(MayorBook.Calendar calendar) {
        List<Coming> ahead = new ArrayList<>();
        if (calendar == null || calendar.date() == null) {
            return ahead;
        }
        int year = 4 * calendar.seasonDays();
        Map<Integer, List<Coming>> days = new HashMap<>();
        for (MayorBook.Day one : calendar.holidays()) {
            // One holiday a day: the first.
            days.computeIfAbsent(one.day(), day -> new ArrayList<>(List.of(new Coming(in(calendar, day), day, one.what(), -1))));
        }
        for (MayorBook.Birthday one : calendar.birthdays()) {
            days.computeIfAbsent(one.day(), day -> new ArrayList<>()).add(new Coming(in(calendar, one.day()), one.day(), "", one.citizenId()));
        }
        for (int in = 1; in <= year; in++) {
            ahead.addAll(days.getOrDefault((today(calendar) + in) % year, List.of()));
        }
        return ahead;
    }

    /**
     * What the village page tells of: today's birthdays first, then what comes within half a season; with none of it the
     * next holiday, however far.
     *
     * @param known whether the book knows the colonist
     */
    static List<Coming> near(MayorBook.Calendar calendar, IntPredicate known) {
        List<Coming> ahead = after(calendar).stream().filter(one -> one.feast() || known.test(one.citizen())).toList();
        List<Coming> near = new ArrayList<>();
        // Today's birthday comes last in the year ahead. Until the colony begins its new day the date is yesterday's.
        ahead.stream().filter(one -> calendar.today() && !one.feast() && one.day() == today(calendar)).forEach(one -> near.add(new Coming(0, one.day(), "", one.citizen())));
        ahead.stream().filter(one -> one.in() <= window(calendar)).forEach(near::add);
        return near.isEmpty() ? ahead.stream().filter(Coming::feast).limit(1).toList() : near;
    }

    /** How many days ahead the village page looks: half a season. */
    static int window(MayorBook.Calendar calendar) {
        return calendar.seasonDays() / 2;
    }

    /** In how many days a day of the year comes: today's in a year. */
    private static int in(MayorBook.Calendar calendar, int day) {
        int year = 4 * calendar.seasonDays();
        return Math.floorMod(day - today(calendar) - 1, year) + 1;
    }

    /** Today's day of the year, from 0. */
    static int today(MayorBook.Calendar calendar) {
        MayorBook.Date date = calendar.date();
        return date == null ? 0 : date.season() * calendar.seasonDays() + date.day() - 1;
    }
}
