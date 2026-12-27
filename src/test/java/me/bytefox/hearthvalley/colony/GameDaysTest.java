package me.bytefox.hearthvalley.colony;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The mod's own count of days only goes forward: setting the time back doesn't undo a week of gifts or a friendship. */
class GameDaysTest {
    private final GameDays days = new GameDays();

    @Test
    void itStartsWhereTheWorldIs() {
        assertFalse(days.observe(12));
        assertEquals(12, days.today());
    }

    @Test
    void daysGoByWithTheWorld() {
        days.observe(12);
        assertTrue(days.observe(13));
        assertEquals(13, days.today());
        assertTrue(days.observe(20));
        assertEquals(20, days.today());
    }

    @Test
    void timeSetBackDoesntTakeDaysAway() {
        days.observe(12);
        assertFalse(days.observe(3));
        assertEquals(12, days.today());
        assertTrue(days.observe(4));
        assertEquals(13, days.today(), "from the new time on, days count on from where the mod was");
    }

    @Test
    void theCountIsKeptWithTheWorld() {
        days.observe(12);
        days.observe(3);
        GameDays reloaded = new GameDays();
        reloaded.attach(days.data());
        assertFalse(reloaded.observe(3));
        assertEquals(12, reloaded.today());
    }

    /** The server stops within seconds of the dawn: friendships cool and the rest of the new day happens after the restart. */
    @Test
    void aDayTheServerStoppedAtStillBegins() {
        days.begin(12);
        assertEquals(12, days.today(), "a new world counts from its first moment");
        GameDays reloaded = new GameDays();
        reloaded.attach(days.data());
        reloaded.begin(13);
        assertTrue(reloaded.observe(13));
        assertEquals(13, reloaded.today());
    }
}
