package me.bytefox.hearthvalley.scenarios;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@link LowCohesionSimulation} for a colony of 100, on its own so it runs beside the others. */
@Tag("slow")
class LowCohesionHundredSimulation {
    @Test
    void cohesion() throws Exception {
        LowCohesionSimulation.sizes(100, 3);
    }
}
