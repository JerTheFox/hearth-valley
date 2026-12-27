package me.bytefox.hearthvalley.scenarios;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@link FestivalYearMayorsSimulation} for a colony of 150 and the attentive mayor, a file of its own so it runs beside the others. */
@Tag("slow")
class FestivalYearMayorsHundredAndFiftyAttentiveSimulation {
    @Test
    void year() throws Exception {
        FestivalYearMayorsSimulation.year(150, BalanceSimulation.ATTENTIVE);
    }
}
