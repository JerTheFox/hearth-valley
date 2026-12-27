package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColonyManager;
import me.bytefox.hearthvalley.Dice;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The stand itself: a colony with its colonists, a player in it, and ticks driven by the test. */
class StageTest {
    private Stage stage;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy", "Thomas");
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    @Test
    void thePlayerStandsInTheColonyWithItsColonists() {
        var colony = IColonyManager.getInstance().getColonyByPosFromWorld(stage.player.level(), stage.player.blockPosition());
        assertSame(stage.colony, colony);
        assertEquals(java.util.List.of("Darcy", "Thomas"),
                colony.getCitizenManager().getCitizens().stream().map(ICitizenData::getName).toList());
    }

    @Test
    void aPlayerAwayIsOutOfTheColony() {
        stage.playerAway(true);
        assertNull(IColonyManager.getInstance().getColonyByPosFromWorld(stage.player.level(), stage.player.blockPosition()));
    }

    @Test
    void ticksAndGameTimeGoOnlyWhenTheTestRunsThem() throws InterruptedException {
        long day = stage.level().getDayTime();
        stage.runTicks(20);
        assertEquals(20, stage.server().getTickCount());
        assertEquals(day + 20, stage.level().getDayTime());
    }

    @Test
    void zeroOnTheDiceMakesEveryChanceHappen() {
        stage.dice(0);
        assertTrue(Dice.random().nextDouble() < 0.01);
        assertEquals(0, Dice.random().nextInt(6));
    }

    @Test
    void aNewcomerJoinsTheColony() {
        stage.newcomer(3, "Nils");
        assertEquals(3, stage.colony.getCitizenManager().getCitizens().size());
        assertEquals("Nils", stage.colony.getCitizenManager().getCivilian(3).getName());
    }

    @Test
    void nothingWarnsOnAQuietStage() throws InterruptedException {
        stage.runTicks(5);
        assertTrue(stage.warnings.isEmpty(), stage.warnings.toString());
    }
}
