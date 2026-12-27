package me.bytefox.hearthvalley.care;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** What a player came through lately: a wound, a fight with monsters, the last blow. */
class TroubleTest {
    private static final long REMEMBERED = 3600;
    private static final long CALM = 200;
    /** Three hearts. */
    private static final float ENOUGH = 6;

    private final Trouble trouble = new Trouble();

    @Test
    void aWoundIsRememberedForAWhile() {
        assertFalse(trouble.wounded(0, REMEMBERED));
        trouble.wound(1000);
        assertTrue(trouble.wounded(1000 + REMEMBERED - 1, REMEMBERED));
        assertFalse(trouble.wounded(1000 + REMEMBERED, REMEMBERED));
        assertTrue(trouble.over(1000 + REMEMBERED, REMEMBERED));
    }

    @Test
    void theBlowsOfOneFightAddUp() {
        trouble.monster(3, 1000, REMEMBERED);
        assertFalse(trouble.fought(1000, REMEMBERED, ENOUGH), "a scratch");
        trouble.monster(3, 2000, REMEMBERED);
        assertTrue(trouble.fought(2000, REMEMBERED, ENOUGH));
        assertTrue(trouble.fought(2000 + REMEMBERED - 1, REMEMBERED, ENOUGH), "three minutes from the last blow");
        assertFalse(trouble.fought(2000 + REMEMBERED, REMEMBERED, ENOUGH));
    }

    @Test
    void scratchesFarApartDont() {
        trouble.monster(3, 1000, REMEMBERED);
        trouble.monster(3, 1000 + REMEMBERED, REMEMBERED);
        assertFalse(trouble.fought(1000 + REMEMBERED, REMEMBERED, ENOUGH));
    }

    @Test
    void afterABlowItTakesAWhileToCalmDown() {
        assertTrue(trouble.calm(0, CALM), "never hit");
        trouble.blow(1000);
        assertFalse(trouble.calm(1000 + CALM - 1, CALM));
        assertTrue(trouble.calm(1000 + CALM, CALM));
    }

    @Test
    void aRaidHoldsWhatIsStillRemembered() {
        trouble.wound(1000);
        trouble.monster(6, 1000, REMEMBERED);
        trouble.hold(2000, REMEMBERED);
        assertTrue(trouble.wounded(2000 + REMEMBERED - 1, REMEMBERED));
        assertTrue(trouble.fought(2000 + REMEMBERED - 1, REMEMBERED, ENOUGH));
        trouble.hold(2000 + REMEMBERED, REMEMBERED);
        assertFalse(trouble.wounded(2000 + REMEMBERED, REMEMBERED), "what was forgotten isn't brought back");
        assertFalse(trouble.fought(2000 + REMEMBERED, REMEMBERED, ENOUGH));
    }

    @Test
    void onceHelpedItIsClosed() {
        trouble.wound(1000);
        trouble.monster(6, 1000, REMEMBERED);
        trouble.close();
        assertFalse(trouble.wounded(1000, REMEMBERED));
        trouble.monster(3, 1100, REMEMBERED);
        assertFalse(trouble.fought(1100, REMEMBERED, ENOUGH), "the next fight counts from nothing");
    }
}
