package me.bytefox.hearthvalley.scenarios;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@link FestivalYearSimulation} for a colony of 150, on its own so it runs beside the others. */
@Tag("slow")
class FestivalYearHundredAndFiftySimulation {
    @Test
    void aYear() throws Exception {
        FestivalYearSimulation.year(150);
    }

    @Test
    void aFoundingDay() throws Exception {
        FestivalYearSimulation.founding(150);
    }
}
