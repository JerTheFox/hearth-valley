package me.bytefox.hearthvalley.bubbles;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SpeechBubblesTest {
    /** Minecraft puts the name tag half a block over the entity; MineColonies scales that together with the body. */
    private static final double NAME_TAG = 0.5;

    @Test
    void usualHeightKeepsThePlace() {
        assertEquals(1.8 + 0.75, SpeechBubbles.anchorHeight(1.8, 1), 1e-6);
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.85, 1.15})
    void bubbleFollowsTheNameTagOfShortAndTall(double scale) {
        double gap = SpeechBubbles.anchorHeight(1.8, scale) - (1.8 + NAME_TAG) * scale;

        // The tag's text is scaled too, so the gap over it grows and shrinks with it.
        assertEquals((0.75 - NAME_TAG) * scale, gap, 1e-6);
    }
}
