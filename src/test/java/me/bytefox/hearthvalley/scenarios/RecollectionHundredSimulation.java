package me.bytefox.hearthvalley.scenarios;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@link RecollectionSimulation} of a village of 100, in a process of its own: they run side by side. */
@Tag("slow")
class RecollectionHundredSimulation {
    @Test
    void village() throws Exception {
        RecollectionSimulation.village(100);
    }
}
