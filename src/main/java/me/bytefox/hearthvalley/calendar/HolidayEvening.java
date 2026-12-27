package me.bytefox.hearthvalley.calendar;

import java.util.function.Consumer;

import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.events.ModEvents;

/**
 * The evening of a holiday has come in the colony, once a holiday; see {@link Evenings}.
 *
 * @param date    the holiday's date
 * @param holiday its id
 * @param late    the day was over before its evening came, and it is the next calendar day already: time to settle what
 *                was left, without a celebration. {@link ColonyCalendar#lastFestival} is still that holiday's.
 */
public record HolidayEvening(IColony colony, CalendarDate date, String holiday, boolean late) {
    /** Has the holiday do something on its evenings; {@code what} it is, for the log if it fails: "Could not … in colony …". */
    static void on(ModEvents events, String holiday, String what, Consumer<HolidayEvening> then) {
        events.on(HolidayEvening.class, evening -> {
            if (evening.holiday().equals(holiday)) {
                try {
                    then.accept(evening);
                } catch (RuntimeException e) {
                    HearthValley.LOGGER.warn("Could not {} in colony {}", what, evening.colony().getName(), e);
                }
            }
        });
    }
}
