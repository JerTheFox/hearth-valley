package me.bytefox.hearthvalley.bonds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;

import org.junit.jupiter.api.Test;

/** Colonists sharing a workplace or a home drift closer or apart by their chemistry and characters. */
class DriftTest {
    /** A day on which the pair's drift happens: the roll is under {@link Drift#CHANCE}. */
    private static final double MOVES = 0;

    @Test
    void sharedLifeMovesAPairTheWayTheirChemistryGoes() {
        assertTrue(Drift.daily(true, false, true, 0.5, 0, MOVES) > 0, "they hit it off");
        assertTrue(Drift.daily(true, true, true, 0.5, 0, MOVES) > Drift.daily(true, false, true, 0.5, 0, MOVES), "more together, faster");
        assertTrue(Drift.daily(true, false, true, -0.9, 0, MOVES) < 0, "some pairs just don't get on, even easy-going ones");
        assertEquals(0, Drift.daily(true, false, true, -0.5, 0, MOVES), "a cool pair of easy-going ones just stays apart");
        assertTrue(Drift.daily(false, true, false, -0.7, 0, MOVES) < 0, "two contrary characters under one roof grate on each other");
        assertEquals(0, Drift.daily(false, true, false, 0.1, 0, MOVES), "unless they click at all");
        assertEquals(0, Drift.daily(false, false, true, 0.9, 0, MOVES), "nothing in common, nothing changes");
    }

    @Test
    void theBetterTheyClickTheFasterTheyGrowClose() {
        int warm = Drift.daily(true, false, true, 0.2, 0, MOVES);
        int strong = Drift.daily(true, false, true, 0.9, 0, MOVES);
        assertEquals(1, warm);
        assertEquals(3, strong, "the best pairs get there in a fortnight or so");
        assertTrue(Drift.daily(true, true, true, 0.9, 0, MOVES) <= 3, "never more than three a day");
    }

    @Test
    void notEveryDayMovesThem() {
        assertEquals(0, Drift.daily(true, true, true, 0.9, 0, Drift.CHANCE), "some days nothing happens between them");
    }

    @Test
    void driftAloneGoesNoFurtherThanTheCap() {
        assertEquals(0, Drift.daily(true, true, true, 0.9, Drift.CAP, MOVES));
        assertEquals(0, Drift.daily(true, true, false, -0.9, -Drift.CAP, MOVES));
        assertTrue(Drift.daily(true, true, true, -0.9, Drift.CAP, MOVES) < 0, "a friendship can still wear thin");
    }

    @Test
    void chemistryIsTheSameForAPairEveryTimeAndSpreadOut() {
        assertEquals(Drift.chemistry("1:2:3"), Drift.chemistry("1:2:3"));
        long up = java.util.stream.IntStream.range(0, 400).filter(i -> Drift.chemistry("1:" + i + ":" + (i + 1)) > 0).count();
        assertTrue(up > 150 && up < 250, "about half the pairs: " + up);
        assertTrue(java.util.stream.IntStream.range(0, 400).mapToDouble(i -> Drift.chemistry("7:" + i + ":9"))
                .allMatch(c -> c >= -1 && c <= 1));
    }

    @Test
    void crossingAThresholdIsNewsOnceEachWay() {
        assertEquals(Optional.of(Drift.Turn.FRIENDS), Drift.crossed(Drift.FRIENDS - 1, Drift.FRIENDS));
        assertEquals(Optional.empty(), Drift.crossed(Drift.FRIENDS, Drift.FRIENDS + 2));
        assertEquals(Optional.of(Drift.Turn.AT_ODDS), Drift.crossed(-Drift.FRIENDS + 1, -Drift.FRIENDS));
        assertEquals(Optional.empty(), Drift.crossed(10, 12));
    }
}
