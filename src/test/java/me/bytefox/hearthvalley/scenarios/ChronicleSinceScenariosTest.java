package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.chronicle.Entry;
import me.bytefox.hearthvalley.chronicle.Kind;
import me.bytefox.hearthvalley.colony.ColonyKey;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What has happened in a village lately, as anybody may know it. */
class ChronicleSinceScenariosTest {
    private Stage stage;
    private int anna;
    private int bert;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Anna Reed", "Bert Cole");
        stage.raid(false);
        days(5);
        anna = stage.chronicle.person(stage.citizens.get(0)).number();
        bert = stage.chronicle.person(stage.citizens.get(1)).number();
    }

    @AfterEach
    void tearDown() {
        assertEquals(List.of(), stage.warnings);
        stage.close();
    }

    private void days(int days) {
        IntStream.range(0, days).forEach(day -> {
            stage.skipTime(24000);
            stage.calendar.next(stage.colony);
        });
    }

    private int today() {
        return stage.calendar.date(Stage.COLONY).orElseThrow().day();
    }

    private void wrote(Kind kind, int... people) {
        assertTrue(stage.chronicle.write(stage.colony, kind, IntStream.of(people).boxed().toList(), stage.player.getUUID(), 0));
    }

    private List<Kind> since(int day) {
        return stage.chronicle.since(Stage.COLONY, day).stream().map(Entry::kind).toList();
    }

    @Test
    void fromThatDayOn() {
        int first = today();
        wrote(Kind.QUARREL, anna, bert);
        days(1);
        wrote(Kind.RECONCILED, anna, bert);
        assertEquals(List.of(Kind.QUARREL, Kind.RECONCILED), since(first));
        assertEquals(List.of(Kind.RECONCILED), since(first + 1));
        assertEquals(List.of(), since(first + 2));
        assertThrows(UnsupportedOperationException.class, () -> stage.chronicle.since(Stage.COLONY, first).clear());
    }

    @Test
    void nothingPrivateAndNoEndOfASeason() {
        wrote(Kind.BEST_FRIEND, anna);
        wrote(Kind.DEFENDED, anna);
        wrote(Kind.HARD_REQUEST, bert);
        days(24);
        assertTrue(stage.chronicle.season(Stage.COLONY, 1, 0).end() != null, "the season is over");
        wrote(Kind.FAIR, anna);
        assertEquals(List.of(Kind.OLD_VILLAGE, Kind.FAIR), since(0));
    }

    /** Set back by a command, the calendar writes an earlier day after a later one. */
    @Test
    void whateverTheOrder() {
        stage.calendar.set(stage.colony, 2, 1);
        wrote(Kind.FAIR, anna);
        int later = today();
        stage.calendar.set(stage.colony, 1, 1);
        wrote(Kind.TOURNAMENT, bert);
        assertTrue(today() < later);
        assertEquals(List.of(Kind.FAIR), since(later));
        assertEquals(List.of(Kind.FAIR, Kind.TOURNAMENT), since(today()));
    }

    @Test
    void ofThatColonyAlone() {
        IColony other = mock(IColony.class, org.mockito.Mockito.RETURNS_DEEP_STUBS);
        when(other.getID()).thenReturn(2);
        when(other.getDimension()).thenReturn(Stage.COLONY.dimension());
        when(other.getCitizenManager().getCitizens()).thenReturn(List.of());
        ColonyKey key = ColonyKey.of(other);
        assertEquals(List.of(), stage.chronicle.since(key, 0), "it has no chronicle");
        assertTrue(stage.chronicle.begins(key).isEmpty(), "and asking begins none");
        wrote(Kind.FAIR, anna);
        assertTrue(stage.chronicle.write(other, Kind.PEOPLE, List.of(), null, 25));
        assertEquals(List.of(Kind.OLD_VILLAGE, Kind.FAIR), since(0));
        assertEquals(List.of(Kind.OLD_VILLAGE, Kind.PEOPLE), stage.chronicle.since(key, 0).stream().map(Entry::kind).toList());
    }

    @Test
    void nothingYet() {
        assertEquals(List.of(Kind.OLD_VILLAGE), since(0), "begun, and nothing has happened");
        assertEquals(List.of(), since(today() + 1));
    }
}
