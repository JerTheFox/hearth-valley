package me.bytefox.hearthvalley.bonus;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** A colonist's own friendship with the mayors adds to the colony's effect, up to a cap for each kind. */
class BonusesTest {
    private static void friend(double walk, double xp, int rapport) {
        Effect alone = Bonuses.colonist(Effect.NONE, Bonuses.friendship(rapport), 1);
        assertEquals(walk, alone.walk(), 1e-9, "walking at " + rapport);
        assertEquals(xp, alone.xp(), 1e-9, "experience at " + rapport);
    }

    @Test
    void friendshipWithTheMayorsCountsByLevel() {
        friend(0, 0, 19);
        friend(0.015, 0.05, 20);
        friend(0.03, 0.10, 40);
        friend(0.045, 0.15, 60);
        friend(0.06, 0.20, 80);
    }

    @Test
    void aGrudgeTakesNothingAway() {
        friend(0, 0, -100);
    }

    @Test
    void theBestFriendInTheBestColonyStaysWithinTheCaps() {
        Effect best = Bonuses.colonist(ColonyEffects.of(100, 2, 1), Bonuses.friendship(100), 1);
        assertEquals(0.14, best.walk(), 1e-9);
        assertEquals(0.40, best.xp(), 1e-9);
        assertEquals(0.10, best.guardHealth(), 1e-9, "friendship doesn't touch it");
    }

    @Test
    void sourcesAddUpToACap() {
        Effect total = Bonuses.colonist(new Effect(0.14, 0.35, 0.10), 1, 1);
        assertEquals(0.15, total.walk(), 1e-9);
        assertEquals(0.40, total.xp(), 1e-9);
    }
}
