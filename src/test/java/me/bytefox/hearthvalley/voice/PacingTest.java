package me.bytefox.hearthvalley.voice;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Colonists "type" before a line shows, at Living Colonists' pace, so the player notices them and reads in time. */
class PacingTest {
    @Test
    void typingTakesAboutTwentyNineCharactersASecondBetweenTwoAndTenAndAHalfSeconds() {
        assertEquals(40, Pacing.typingTicks(3));
        assertEquals(42, Pacing.typingTicks(60));
        assertEquals(210, Pacing.typingTicks(1000));
    }

    @Test
    void aLineWaitsItsTurnAndGoesOutOnce() {
        long[] now = {100};
        Pacer pacer = new Pacer(() -> now[0]);
        List<String> out = new ArrayList<>();
        pacer.after(40, () -> out.add("hello"));
        pacer.after(10, () -> out.add("hi"));
        now[0] = 115;
        pacer.tick();
        assertEquals(List.of("hi"), out);
        now[0] = 140;
        pacer.tick();
        pacer.tick();
        assertEquals(List.of("hi", "hello"), out);
    }
}
