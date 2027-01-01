package me.bytefox.hearthvalley.bonus;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * What cohesion does to the whole colony: below 40 it works slower, from 40 it plays as MineColonies does, from 65 better,
 * from 90 better still, which takes the "Strong community" research.
 */
class ColonyEffectsTest {
    private static void step(double walk, double xp, double guards, int cohesion, int research) {
        Effect effect = ColonyEffects.of(cohesion, research, 1);
        String at = " at " + cohesion + " with research " + research;
        assertEquals(walk, effect.walk(), 1e-9, "walking" + at);
        assertEquals(xp, effect.xp(), 1e-9, "experience" + at);
        assertEquals(guards, effect.guardHealth(), 1e-9, "guards" + at);
    }

    @Test
    void below65AColonyPlaysAsMineColoniesDoes() {
        for (int cohesion : new int[] {40, 44, 45, 64}) {
            step(0, 0, 0, cohesion, 2);
        }
    }

    @Test
    void below40AColonyWorksSlowerAndItsGuardsAreAsHealthy() {
        for (int cohesion : new int[] {0, 20, 39}) {
            for (int research = 0; research <= 2; research++) {
                step(-0.03, -0.05, 0, cohesion, research);
            }
        }
    }

    @Test
    void from65AColonyWorksBetterWhateverItResearched() {
        for (int research = 0; research <= 2; research++) {
            step(0.05, 0.10, 0.05, 65, research);
            step(0.05, 0.10, 0.05, 89, research);
        }
    }

    @Test
    void theTopStepTakesTheResearch() {
        step(0.05, 0.10, 0.05, 90, 0);
        step(0.07, 0.15, 0.10, 90, 1);
        step(0.08, 0.20, 0.10, 90, 2);
        step(0.08, 0.20, 0.10, 100, 2);
    }

    @Test
    void theServerCanMakeItWeakerOrStronger() {
        assertEquals(0.035, ColonyEffects.of(95, 1, 0.5).walk(), 1e-9);
        assertEquals(Effect.NONE, ColonyEffects.of(95, 1, 0));
        assertEquals(-0.06, ColonyEffects.of(39, 0, 2).walk(), 1e-9);
        assertEquals(-0.025, ColonyEffects.of(39, 0, 0.5).xp(), 1e-9);
        assertEquals(Effect.NONE, ColonyEffects.of(39, 0, 0));
        // The book tells it from the first step alone.
        for (double strength : new double[] {0, 0.5, 1, 2}) {
            assertEquals(ColonyEffects.of(39, 0, strength).walk(), ColonyEffects.low(ColonyEffects.of(65, 0, strength)).walk(), 1e-9);
        }
    }
}
