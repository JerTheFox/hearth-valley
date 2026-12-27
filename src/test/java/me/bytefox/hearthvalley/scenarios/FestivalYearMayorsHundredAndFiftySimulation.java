package me.bytefox.hearthvalley.scenarios;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@link FestivalYearMayorsSimulation} for a colony of 150 and the usual mayor, a file of its own so it runs beside the others. */
@Tag("slow")
class FestivalYearMayorsHundredAndFiftySimulation {
    @Test
    void year() throws Exception {
        FestivalYearMayorsSimulation.year(150, BalanceSimulation.USUAL);
    }
}
