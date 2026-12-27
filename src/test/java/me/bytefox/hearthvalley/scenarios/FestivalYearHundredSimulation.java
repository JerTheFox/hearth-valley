package me.bytefox.hearthvalley.scenarios;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@link FestivalYearSimulation} for a colony of 100, on its own so it runs beside the others. */
@Tag("slow")
class FestivalYearHundredSimulation {
    @Test
    void aYear() throws Exception {
        FestivalYearSimulation.year(100);
    }

    @Test
    void aFoundingDay() throws Exception {
        FestivalYearSimulation.founding(100);
    }
}
