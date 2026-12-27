package me.bytefox.hearthvalley.scenarios;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@link BalanceSimulation} for a colony of 100, on its own so it runs beside the others. */
@Tag("slow")
class BalanceHundredSimulation {
    @Test
    void cohesion() throws Exception {
        BalanceSimulation.sizes(100);
    }
}
