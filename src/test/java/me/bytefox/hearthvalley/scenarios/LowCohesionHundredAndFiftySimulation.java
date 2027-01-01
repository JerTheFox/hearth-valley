package me.bytefox.hearthvalley.scenarios;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@link LowCohesionSimulation} for a colony of 150, on its own so it runs beside the others. */
@Tag("slow")
class LowCohesionHundredAndFiftySimulation {
    @Test
    void cohesion() throws Exception {
        LowCohesionSimulation.sizes(150, 3);
    }
}
