package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import me.bytefox.hearthvalley.api.event.CalendarDayStarted;
import me.bytefox.hearthvalley.calendar.CalendarData;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.calendar.CalendarTable;
import me.bytefox.hearthvalley.calendar.ColonyCalendar;
import me.bytefox.hearthvalley.colony.GameDays;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The colony calendar: a day passes only on a game day when members spent a few minutes in the colony. */
class CalendarScenariosTest {
    private Stage stage;
    private final List<CalendarDayStarted> started = new ArrayList<>();

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        stage = new Stage("Darcy Abbott");
        stage.events.on(CalendarDayStarted.class, started::add);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    /** Members are seen in the colony this many times on the current game day, every twenty seconds as on the server. */
    private void stay(ColonyCalendar calendar, int checks) {
        for (int i = 0; i < checks; i++) {
            calendar.check(stage.onlinePlayers());
        }
    }

    private Optional<CalendarDate> date() {
        return stage.calendar.date(Stage.COLONY);
    }

    @Test
    void theFirstDayStartsOnceAMemberHasBeenInTheColonyAMinute() {
        assertTrue(date().isEmpty());
        stay(stage.calendar, 2);
        assertTrue(date().isEmpty(), "forty seconds are not enough");
        stay(stage.calendar, 1);
        assertEquals(0, date().orElseThrow().day());
        assertEquals(1, started.size());
        assertEquals(0, started.get(0).date().day());
    }

    @Test
    void aDayPassesOnceAGameDayHoweverLongTheyStay() {
        stay(stage.calendar, 90);
        assertEquals(0, date().orElseThrow().day());
        stage.nextDay();
        stay(stage.calendar, 3);
        assertEquals(1, date().orElseThrow().day());
        assertEquals(2, started.size());
    }

    @Test
    void minutesCountWithinOneGameDayOnly() {
        stay(stage.calendar, 3);
        stage.nextDay();
        stay(stage.calendar, 2);
        stage.nextDay();
        stay(stage.calendar, 2);
        assertEquals(0, date().orElseThrow().day(), "forty seconds on two days are not a day");
    }

    @Test
    void theCalendarStandsWhileNobodyIsThere() {
        stay(stage.calendar, 3);
        stage.offline = true;
        for (int day = 0; day < 10; day++) {
            stage.nextDay();
            stay(stage.calendar, 90);
        }
        assertEquals(0, date().orElseThrow().day(), "a server with nobody on");
        stage.offline = false;
        stage.playerAway(true);
        stage.nextDay();
        stay(stage.calendar, 90);
        assertEquals(0, date().orElseThrow().day(), "a member playing elsewhere");
    }

    @Test
    void aStrangerInTheColonyDoesNotMoveItsCalendar() {
        stage.rank(com.minecolonies.api.colony.permissions.IPermissions.NEUTRAL_RANK_ID);
        stay(stage.calendar, 90);
        assertTrue(date().isEmpty());
    }

    @Test
    void aRestartKeepsTheDateAndTheMinutesOfToday() {
        stay(stage.calendar, 3);
        stage.nextDay();
        stay(stage.calendar, 3);
        stage.nextDay();
        stay(stage.calendar, 2);
        CompoundTag saved = stage.calendarData.save(new CompoundTag(), (HolderLookup.Provider) null);
        CalendarData loaded = CalendarData.factory().deserializer().apply(saved, null);
        ColonyCalendar restarted = new ColonyCalendar(() -> CalendarTable.DEFAULT, stage::day, stage.events);
        restarted.attach(loaded);
        assertEquals(1, restarted.date(Stage.COLONY).orElseThrow().day());
        stay(restarted, 1);
        assertEquals(2, restarted.date(Stage.COLONY).orElseThrow().day(), "today's forty seconds were kept");
    }

    @Test
    void settingTheTimeBackDoesNotTurnTheCalendarBackNorGiveAnotherDay() {
        GameDays days = new GameDays();
        days.observe(100);
        ColonyCalendar calendar = new ColonyCalendar(() -> CalendarTable.DEFAULT, days::today, stage.events);
        calendar.attach(new CalendarData());
        stay(calendar, 3);
        days.observe(101);
        stay(calendar, 3);
        assertEquals(1, calendar.date(Stage.COLONY).orElseThrow().day());
        days.observe(98);
        stay(calendar, 90);
        assertEquals(1, calendar.date(Stage.COLONY).orElseThrow().day(), "/time set back is the same day for the mod");
        days.observe(99);
        stay(calendar, 3);
        assertEquals(2, calendar.date(Stage.COLONY).orElseThrow().day());
    }

    @Test
    void debugMovesTheCalendarOnOrToADate() {
        stage.calendar.next(stage.colony);
        assertEquals(0, date().orElseThrow().day());
        stage.calendar.next(stage.colony);
        assertEquals(1, date().orElseThrow().day());
        stage.calendar.set(stage.colony, 2, 10);
        CalendarDate date = date().orElseThrow();
        assertEquals(2, date.season());
        assertEquals(10, date.dayOfSeason());
        assertEquals(1, date.year());
        assertEquals(3, started.size(), "each move is a new day");
    }

    @Test
    void theBookShowsTheDate() {
        assertEquals(null, stage.book.contents(stage.player).villages().get(0).date(), "not before it starts");
        stage.calendar.set(stage.colony, 1, 4);
        var date = stage.book.contents(stage.player).villages().get(0).date();
        assertEquals(1, date.season());
        assertEquals(4, date.day());
        assertEquals(1, date.year());
    }

    @Test
    void aDeletedColonysCalendarGoes() {
        stay(stage.calendar, 3);
        stage.birthdays.learn(stage.citizens.get(0), stage.player.getUUID());
        assertTrue(date().isPresent());
        stage.calendar.forget(Stage.COLONY);
        assertTrue(date().isEmpty(), "a new colony with the same id starts its own calendar");
        assertFalse(stage.birthdays.knows(stage.citizens.get(0), stage.player.getUUID()));
    }
}
