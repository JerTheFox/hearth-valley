package me.bytefox.hearthvalley.scenarios;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@link FestivalYearMayorsSimulation} for a colony of 150 and the absent mayor, a file of its own so it runs beside the others. */
@Tag("slow")
class FestivalYearMayorsHundredAndFiftyAbsentSimulation {
    @Test
    void year() throws Exception {
        FestivalYearMayorsSimulation.year(150, BalanceSimulation.ABSENT);
    }
}
