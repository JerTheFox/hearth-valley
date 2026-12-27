package me.bytefox.hearthvalley.voice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/** One line at a time from each colonist, and not too many remarks in passing at any one player. */
class AirtimeTest {
    private final UUID alex = UUID.randomUUID();
    private final UUID sam = UUID.randomUUID();

    @Test
    void aColonistIsBusyWhileTypingAndWhileTheLineShowsThenPauses() {
        Airtime airtime = new Airtime();
        assertTrue(airtime.free("1:7", 0));
        int token = airtime.start("1:7", 0, 40, 100, false);
        assertTrue(airtime.typing("1:7", 39));
        assertFalse(airtime.typing("1:7", 40), "shown now");
        assertFalse(airtime.free("1:7", 40 + 100 + Airtime.PAUSE - 1));
        assertTrue(airtime.free("1:7", 40 + 100 + Airtime.PAUSE));
        assertTrue(airtime.current("1:7", token));
        assertTrue(airtime.free("1:8", 10), "another colonist can speak at the same time");
    }

    @Test
    void aLineStillBeingTypedCanBeCalledOff() {
        Airtime airtime = new Airtime();
        int token = airtime.start("1:7", 0, 40, 100, false);
        airtime.callOff("1:7");
        assertFalse(airtime.current("1:7", token), "the dots go, the line never shows");
        assertTrue(airtime.free("1:7", 1));
    }

    @Test
    void onlyARemarkGivesWay() {
        Airtime airtime = new Airtime();
        airtime.start("1:7", 0, 40, 100, false);
        assertTrue(airtime.mayCallOff("1:7", 39));
        assertFalse(airtime.mayCallOff("1:7", 40), "shown now");
        airtime.start("1:7", 500, 40, 100, true);
        assertFalse(airtime.mayCallOff("1:7", 510), "said to the player");
    }

    @Test
    void aPlayerHearsOnlySoManyRemarksAMinute() {
        Airtime airtime = new Airtime();
        for (int i = 0; i < Airtime.REMARKS; i++) {
            assertEquals(List.of(alex), airtime.listeners(List.of(alex), i * 100));
            airtime.heard(List.of(alex), i * 100);
        }
        assertEquals(List.of(sam), airtime.listeners(List.of(alex, sam), 500), "Alex has heard enough for now");
        assertEquals(List.of(alex), airtime.listeners(List.of(alex), Airtime.WINDOW + 1), "a minute later");
    }
}
