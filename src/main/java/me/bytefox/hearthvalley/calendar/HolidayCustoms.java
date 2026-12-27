package me.bytefox.hearthvalley.calendar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.api.event.CalendarDayStarted;
import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;

/**
 * What some holidays do on their own, beyond the festive day: at the Gift Exchange colonists give each other something
 * and grow a little closer. The mayors' part is each holiday's {@link HolidayActivity}.
 */
public final class HolidayCustoms {
    /** How much closer two colonists who give each other something grow. */
    static final int EXCHANGE = 5;

    private final ColonyCalendar calendar;
    private final ColonistBonds bonds;
    /** Whether holidays touch the game (the server's switch). */
    private java.util.function.BooleanSupplier on = () -> true;

    public HolidayCustoms(ColonyCalendar calendar, ColonistBonds bonds, ModEvents events) {
        this.calendar = calendar;
        this.bonds = bonds;
        events.on(CalendarDayStarted.class, started -> calendar.holiday(ColonyKey.of(started.colony()), started.date())
                .ifPresent(holiday -> keep(started.colony(), holiday.id())));
    }

    /** The server's switch: off, no customs. */
    public void on(java.util.function.BooleanSupplier on) {
        this.on = on;
    }

    private void keep(IColony colony, String holiday) {
        if (!on.getAsBoolean()) {
            return;
        }
        try {
            if (holiday.equals("gift_exchange")) {
                exchange(colony);
            }
        } catch (RuntimeException e) {
            HearthValley.LOGGER.warn("Could not keep the {} in colony {}", holiday, colony.getName(), e);
        }
    }

    /** Colonists give each other presents in pairs, everyone once. */
    private void exchange(IColony colony) {
        List<ICitizenData> people = new ArrayList<>(colony.getCitizenManager().getCitizens());
        Collections.shuffle(people, Dice.random());
        for (int i = 0; i + 1 < people.size(); i += 2) {
            bonds.nudge(people.get(i), people.get(i + 1), EXCHANGE);
        }
    }
}
