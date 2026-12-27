package me.bytefox.hearthvalley.book;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class WhereaboutsTest {
    @Test
    void theEightWaysGoClockwiseFromNorth() {
        double[][] ways = {{0, -10}, {10, -10}, {10, 0}, {10, 10}, {0, 10}, {-10, 10}, {-10, 0}, {-10, -10}};
        for (int i = 0; i < ways.length; i++) {
            assertEquals(i, Whereabouts.direction(ways[i][0], ways[i][1]));
        }
        assertEquals(0, Whereabouts.direction(-1, -10), "a little off north is north");
    }
}
