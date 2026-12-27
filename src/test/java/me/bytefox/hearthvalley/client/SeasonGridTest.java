package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class SeasonGridTest {
    @Test
    void theDaysTakeAllTheHeight() {
        assertEquals(100, SeasonGrid.cellHeight(398, 24));
        assertEquals(50, SeasonGrid.cellHeight(200, 24));
        // A season of another length ends with a row that isn't full.
        assertEquals(40, SeasonGrid.cellHeight(198, 26));
    }

    @Test
    void aNameIsWrittenOnlyWhole() {
        assertTrue(SeasonGrid.fits(List.of(40, 38), 2, 1, 64, 50));
        // A word wider than the day would be broken in two.
        assertFalse(SeasonGrid.fits(List.of(60, 38), 3, 1, 64, 50));
        assertFalse(SeasonGrid.fits(List.of(40, 38), 2, 1, 64, 40));
        assertFalse(SeasonGrid.fits(List.of(), 0, 0, 64, 50));
    }

    @Test
    void namesOnOneDayStandApart() {
        assertTrue(SeasonGrid.fits(List.of(40, 38), 2, 1, 64, 41));
        assertFalse(SeasonGrid.fits(List.of(40, 38), 2, 2, 64, 41));
        assertTrue(SeasonGrid.fits(List.of(40, 38), 2, 2, 64, 41 + SeasonGrid.APART));
    }

    @Test
    void asManyEventsAsThereIsRoomForButNeverTooFew() {
        assertEquals(3, shown(List.of(10, 20, 10, 10), 50, 1));
        assertEquals(4, shown(List.of(10, 20, 10, 10), 62, 1));
        assertEquals(4, shown(List.of(10, 20, 10, 10, 10), 0, 4));
        assertEquals(2, shown(List.of(10, 10), 0, 4));
    }

    private static int shown(List<Integer> heights, int room, int least) {
        return SeasonGrid.shown(heights.size(), heights::get, 4, room, least);
    }

    @Test
    void onlyWhatMayShowIsMeasured() {
        int[] measured = {0};
        assertEquals(3, SeasonGrid.shown(150, i -> {
            measured[0]++;
            return 10;
        }, 4, 50, 1));
        assertEquals(4, measured[0]);
    }
}
