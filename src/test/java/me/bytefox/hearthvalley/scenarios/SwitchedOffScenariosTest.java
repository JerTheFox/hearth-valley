package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import me.bytefox.hearthvalley.api.event.CalendarDayStarted;
import me.bytefox.hearthvalley.events.Guarded;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A MineColonies that no longer has what the mod calls throws a {@link LinkageError}: the part that asked is switched
 * off with one line in the log, and the game and the rest of the mod go on.
 */
class SwitchedOffScenariosTest {
    private Stage stage;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Kim Lee");
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    @Test
    void lettersThatCannotAskWhoTheMayorsAreStopAlone() {
        when(stage.colony.getPermissions().getPlayers()).thenThrow(new NoSuchMethodError("IPermissions.getPlayers()"));
        stage.calendar.next(stage.colony);
        stage.calendar.next(stage.colony);
        assertEquals(1, stage.calendar.date(Stage.COLONY).orElseThrow().day(), "the calendar goes on");
        assertTrue(stage.birthdays.birthday(stage.citizens.get(0)).isPresent(), "birthdays go on");
        assertEquals(1, stage.warnings.size(), "one line: " + stage.warnings);
        assertTrue(stage.warnings.get(0).startsWith("ERROR Letters (on CalendarDayStarted) is switched off"), stage.warnings.get(0));
        assertTrue(stage.warnings.get(0).contains("IPermissions.getPlayers()"), "what is missing: " + stage.warnings.get(0));
    }

    @Test
    void aHandlerThatNoLongerFitsIsNotAskedAgain() {
        List<String> got = new ArrayList<>();
        stage.events.on(CalendarDayStarted.class, started -> {
            got.add("broken");
            throw new NoSuchMethodError("IColony.getOverallHappiness()");
        });
        stage.events.on(CalendarDayStarted.class, started -> got.add("day " + started.date().day()));
        stage.calendar.next(stage.colony);
        stage.calendar.next(stage.colony);
        assertEquals(List.of("broken", "day 0", "day 1"), got);
        assertEquals(1, stage.warnings.size(), "one line: " + stage.warnings);
    }

    @Test
    void aTickThatNoLongerFitsStopsAloneAndAnyOtherFailureIsToldOnce() {
        List<String> ran = new ArrayList<>();
        Guarded broken = new Guarded("Growing up");
        Guarded clumsy = new Guarded("Care");
        Guarded sound = new Guarded("The calendar");
        for (int tick = 0; tick < 3; tick++) {
            broken.run(() -> {
                ran.add("broken");
                throw new NoClassDefFoundError("com/minecolonies/api/colony/ICitizenData");
            });
            clumsy.run(() -> {
                ran.add("clumsy");
                throw new IllegalStateException("not now");
            });
            sound.run(() -> ran.add("sound"));
        }
        assertEquals(List.of("broken", "clumsy", "sound", "clumsy", "sound", "clumsy", "sound"), ran);
        assertEquals(2, stage.warnings.size(), "a line for each: " + stage.warnings);
        assertTrue(stage.warnings.get(0).startsWith("ERROR Growing up is switched off"), stage.warnings.get(0));
        assertTrue(stage.warnings.get(1).startsWith("WARN Care failed and goes on"), stage.warnings.get(1));
    }

    @Test
    void aLineThatFailsDoesNotHoldUpTheOthers() throws Exception {
        List<String> ran = new ArrayList<>();
        stage.pacer.after(1, () -> {
            throw new NoSuchMethodError("ICitizenData.getEntity()");
        });
        stage.pacer.after(1, () -> ran.add("the next one"));
        stage.runTicks(5);
        assertEquals(List.of("the next one"), ran);
        assertFalse(stage.warnings.isEmpty());
    }
}
