package me.bytefox.hearthvalley.scenarios;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@link FestivalYearMayorsSimulation} for a colony of 100 and the absent mayor, a file of its own so it runs beside the others. */
@Tag("slow")
class FestivalYearMayorsHundredAbsentSimulation {
    @Test
    void year() throws Exception {
        FestivalYearMayorsSimulation.year(100, BalanceSimulation.ABSENT);
    }
}
