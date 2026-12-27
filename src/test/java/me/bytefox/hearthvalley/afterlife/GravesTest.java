package me.bytefox.hearthvalley.afterlife;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

/** What we keep of dead colonists waits a few days in case the undertaker brings them back. */
class GravesTest {
    private static final ColonyKey HOME = new ColonyKey(1, Level.OVERWORLD);
    private static final long DAY = 24000;

    @Test
    void aDeadColonistIsKeptForAFewDaysThenLetGo() {
        Graves graves = new Graves();
        graves.died(HOME + ":5", "Darcy Abbott", 1000, Set.of());
        assertTrue(graves.keeps(HOME + ":5", 1000 + 4 * DAY));
        assertFalse(graves.keeps(HOME + ":5", 1000 + Graves.KEEP_TICKS));
        assertFalse(graves.keeps(HOME + ":6", 1000), "a colonist nobody saw die isn't kept");
        assertEquals(List.of(HOME + ":5"), graves.expire(1000 + Graves.KEEP_TICKS));
        assertFalse(graves.keeps(HOME + ":5", 1000), "an expired grave is gone");
    }

    @Test
    void someoneWithTheDeadColonistsNameInTheSameColonyCameBack() {
        Graves graves = new Graves();
        graves.died(HOME + ":5", "Darcy Abbott", 1000, Set.of());
        graves.died("2:5", "Hunter Casey", 1000, Set.of());
        assertEquals(Optional.of(HOME + ":5"), graves.cameBack(HOME, 12, "Darcy Abbott"), "resurrected with a new id");
        assertEquals(Optional.empty(), graves.cameBack(HOME, 12, "Hunter Casey"), "another colony's dead");
        assertEquals(Optional.of(HOME + ":5"), graves.cameBack(HOME, 5, "Darcy Abbott"), "resurrected with the first free id, their own");
        assertEquals(Optional.empty(), graves.cameBack(HOME, 5, "Rowan Hale"), "a stranger in their place");
        assertEquals(Optional.empty(), graves.cameBack(HOME, 13, "Rowan Hale"));
    }

    @Test
    void gravesAreSavedWithTheWorld() {
        Graves graves = new Graves();
        graves.died(HOME + ":5", "Darcy Abbott", 1000, Set.of());
        Graves loaded = Graves.load(graves.save());
        assertTrue(loaded.keeps(HOME + ":5", 2000));
        assertEquals(Optional.of(HOME + ":5"), loaded.cameBack(HOME, 9, "Darcy Abbott"));
        assertFalse(Graves.load(new CompoundTag()).keeps(HOME + ":5", 2000));
    }

    @Test
    void aNamesakeOfTheirsIsNotTheDeadColonist() {
        Graves graves = new Graves();
        graves.died(HOME + ":5", "Darcy Abbott", 1000, Set.of(8));
        graves = Graves.load(graves.save());
        assertEquals(Optional.empty(), graves.cameBack(HOME, 8, "Darcy Abbott"), "lived next door all along");
        assertEquals(Optional.of(HOME + ":5"), graves.cameBack(HOME, 12, "Darcy Abbott"));
        assertEquals(Optional.of(HOME + ":5"), graves.resurrected(HOME, 8, "Darcy Abbott"), "the game says it is them");
        graves.died(HOME + ":6", "Darcy Abbott", 2000, Set.of());
        assertEquals(Optional.of(HOME + ":6"), graves.resurrected(HOME, 12, "Darcy Abbott"), "the last to die");
    }
}
