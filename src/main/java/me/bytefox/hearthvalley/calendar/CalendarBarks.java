package me.bytefox.hearthvalley.calendar;

import java.util.Optional;
import java.util.function.Function;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.colony.ColonyKey;

/**
 * What a word in passing is about on a special day: the colonist's own birthday; then a trouble the colony feels (a
 * raid, a death); then the colony's holiday ({@code holiday.<id>}); otherwise the colony's mood.
 */
public final class CalendarBarks {
    private static final java.util.Set<String> TROUBLE = java.util.Set.of("bark.mood.panic", "bark.mood.grief", "bark.mood.worry",
            "bark.mood.gloom");

    private final ColonyCalendar calendar;
    private final Birthdays birthdays;
    private final Function<ICitizenData, Optional<String>> mood;

    /** @param mood what a word in passing is about otherwise: the colony's mood, if it feels something */
    public CalendarBarks(ColonyCalendar calendar, Birthdays birthdays, Function<ICitizenData, Optional<String>> mood) {
        this.calendar = calendar;
        this.birthdays = birthdays;
        this.mood = mood;
    }

    public Optional<String> occasion(ICitizenData citizen) {
        if (birthdays.today(citizen)) {
            return Optional.of("birthday.bark");
        }
        // A raid, a death, an outbreak or gloom outweigh the holiday; joy and pride make way for it.
        Optional<String> felt = mood.apply(citizen);
        if (felt.isPresent() && TROUBLE.contains(felt.get())) {
            return felt;
        }
        Optional<Holiday> holiday = calendar.holiday(ColonyKey.of(citizen.getColony()));
        return holiday.isPresent() ? Optional.of("holiday." + holiday.get().id()) : felt;
    }
}
