package me.bytefox.hearthvalley.scenarios;

import java.util.List;
import java.util.stream.Collectors;

import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.chronicle.Kind;

/**
 * What the village's chronicle has of the season it is, the first one before the calendar begins, for the tests of what gets into it.
 * Without the introduction of an old village, see {@link OldVillageScenariosTest}.
 */
final class Chronicles {
    private Chronicles() {
    }

    /** {@code helped Darcy Abbott Hunter Casey}, oldest first. */
    static List<String> village(Stage stage) {
        CalendarDate today = stage.calendar.date(Stage.COLONY).orElse(new CalendarDate(0, 24));
        return stage.chronicle.season(Stage.COLONY, today.year(), today.season()).entries().stream()
                .filter(entry -> entry.kind() != Kind.OLD_VILLAGE).map(entry -> entry.kind().id() + " "
                + entry.people().stream().map(number -> stage.chronicle.person(Stage.COLONY, number).orElseThrow().name())
                        .collect(Collectors.joining(" "))).toList();
    }
}
