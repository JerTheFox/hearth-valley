package me.bytefox.hearthvalley.needs.kinds;

import java.util.List;

import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.calendar.Birthdays;
import me.bytefox.hearthvalley.calendar.ColonyCalendar;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.needs.Detector;
import me.bytefox.hearthvalley.needs.Need;
import me.bytefox.hearthvalley.needs.NeedInput;
import me.bytefox.hearthvalley.needs.NeedKind;

/**
 * Tomorrow is the birthday of a colonist whose birthday the mayor knows: a friend reminds them, so there is time for
 * a present.
 */
public final class BirthdayTomorrow implements Detector {
    private final ColonyCalendar calendar;
    private final Birthdays birthdays;
    private final Neighbours neighbours;

    public BirthdayTomorrow(ColonyCalendar calendar, Birthdays birthdays, ColonistBonds bonds) {
        this.calendar = calendar;
        this.birthdays = birthdays;
        this.neighbours = new Neighbours(bonds);
    }

    @Override
    public List<Need> detect(NeedInput input) {
        var today = calendar.date(ColonyKey.of(input.colony()));
        if (today.isEmpty()) {
            return List.of();
        }
        int tomorrow = (today.get().dayOfYear() + 1) % (today.get().seasonDays() * 4);
        return input.colony().getCitizenManager().getCitizens().stream()
                .filter(citizen -> birthdays.birthday(citizen).map(day -> day == tomorrow).orElse(false) && birthdays.knows(citizen, input.player()))
                .map(citizen -> neighbours.tell(input, NeedKind.BIRTHDAY_TOMORROW, List.of(citizen))).toList();
    }
}
