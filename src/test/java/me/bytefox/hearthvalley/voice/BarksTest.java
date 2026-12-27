package me.bytefox.hearthvalley.voice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** What a colonist says in passing: their own trouble first, then how they feel about the player, then the day. */
class BarksTest {
    private static final long NOON = 6000;

    private static String occasion(boolean sick, boolean hungry, boolean homeless, int rapport, boolean rain, long time) {
        return Barks.occasion(sick, hungry, homeless, rapport, rain, time);
    }

    @Test
    void troubleComesFirst() {
        assertEquals("bark.sick", occasion(true, true, true, 50, true, NOON));
        assertEquals("bark.hungry", occasion(false, true, true, 50, true, NOON));
        assertEquals("bark.homeless", occasion(false, false, true, 50, true, NOON));
    }

    @Test
    void thenAFriendIsGreetedAndAQuarrelShows() {
        assertEquals("bark.friend", occasion(false, false, false, 20, true, NOON));
        assertEquals("bark.cold", occasion(false, false, false, -20, true, NOON));
    }

    @Test
    void otherwiseTheWeatherAndTheTimeOfDay() {
        assertEquals("bark.rain", occasion(false, false, false, 0, true, NOON));
        assertEquals("bark.morning", occasion(false, false, false, 0, false, 1000));
        assertEquals("bark.day", occasion(false, false, false, 0, false, NOON));
        assertEquals("bark.evening", occasion(false, false, false, 0, false, 12500));
        assertEquals("bark.night", occasion(false, false, false, 0, false, 18000));
        assertEquals("bark.morning", occasion(false, false, false, 0, false, 24000 * 3 + 500));
    }

    @Test
    void remarksComeByChanceAboutOnceAMinuteAndAColonistKeepsQuietFiveToFifteenMinutes() {
        assertEquals(0.035, Barks.Frequency.NORMAL.chance(), 1e-9);
        assertEquals(10 * 20, Barks.Frequency.NORMAL.playerGap());
        java.util.Random random = new java.util.Random(7);
        for (int i = 0; i < 100; i++) {
            long gap = Barks.Frequency.NORMAL.colonistGap(random);
            assertTrue(gap >= 5 * 60 * 20 && gap <= 15 * 60 * 20, "gap " + gap);
        }
    }

    @Test
    void theServerMakesThemRarerOrMoreOften() {
        assertEquals(0.0175, Barks.Frequency.RARE.chance(), 1e-9);
        assertEquals(0.07, Barks.Frequency.OFTEN.chance(), 1e-9);
        assertEquals(0, Barks.Frequency.OFF.chance());
        assertEquals(20 * 20, Barks.Frequency.RARE.playerGap());
    }
}
