package me.bytefox.hearthvalley.calendar;

import java.util.Collection;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;

import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.api.event.CalendarDayStarted;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;

/**
 * When it is evening on a holiday, posted once as {@link HolidayEvening}: at sunset, or two minutes after the holiday
 * began if that was late in the day, and not during a raid. Saved with the holiday. Server thread only.
 */
public final class Evenings {
    /** How often the colonies are looked at, in server ticks. */
    public static final int CHECK = 20;
    static final int DAY = 24000;
    /** The time of day of the evening, and how long a holiday goes on at least before it, in ticks. */
    static final int EVENING = 12000;
    static final int LEAST = 2400;

    private final ColonyCalendar calendar;
    private final ModEvents events;
    private final ToLongFunction<IColony> time;
    private final Predicate<IColony> raided;

    /**
     * Before whoever else hears of a new calendar day, or the holiday before it may be forgotten already.
     *
     * @param time   the world's day time where the colony is
     * @param raided whether the colony is being raided
     */
    public Evenings(ColonyCalendar calendar, ModEvents events, ToLongFunction<IColony> time, Predicate<IColony> raided) {
        this.calendar = calendar;
        this.events = events;
        this.time = time;
        this.raided = raided;
        events.on(CalendarDayStarted.class, this::missed);
    }

    public void check(Collection<IColony> colonies) {
        for (IColony colony : colonies) {
            ColonyKey key = ColonyKey.of(colony);
            if (!calendar.festive()) {
                continue;
            }
            calendar.festival(key).ifPresent(festival -> {
                int now = (int) Math.floorMod(time.applyAsLong(colony), (long) DAY);
                if (festival.evening < 0) {
                    festival.evening = Math.max(EVENING, now + LEAST);
                    calendar.data().setDirty();
                }
                if (!festival.evened && now >= festival.evening && !raided.test(colony)) {
                    post(colony, key, festival, false);
                }
            });
        }
    }

    /** For {@code /hvdebug}: the evening of today's holiday comes now, whatever the time; false if there is none or it has been. */
    public boolean now(IColony colony) {
        ColonyKey key = ColonyKey.of(colony);
        Festival festival = calendar.festive() ? calendar.festival(key).filter(one -> !one.evened).orElse(null) : null;
        if (festival == null) {
            return false;
        }
        festival.evening = (int) Math.floorMod(time.applyAsLong(colony), (long) DAY);
        post(colony, key, festival, false);
        return true;
    }

    /** The day was over first. One from before the evenings were counted has none. */
    private void missed(CalendarDayStarted started) {
        ColonyKey key = ColonyKey.of(started.colony());
        Festival last = calendar.lastFestival(key);
        if (calendar.festive() && last.evening >= 0 && !last.evened && last.day != started.date().day()) {
            post(started.colony(), key, last, true);
        }
    }

    private void post(IColony colony, ColonyKey key, Festival festival, boolean late) {
        festival.evened = true;
        calendar.data().setDirty();
        calendar.lastHoliday(key).ifPresent(holiday -> events.post(
                new HolidayEvening(colony, new CalendarDate(festival.day, calendar.table().seasonDays()), holiday.id(), late)));
    }
}
