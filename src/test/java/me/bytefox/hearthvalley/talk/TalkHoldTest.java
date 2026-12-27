package me.bytefox.hearthvalley.talk;

import net.minecraft.world.level.Level;
import me.bytefox.hearthvalley.colony.ColonyKey;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.UUID;

import net.minecraft.world.entity.LivingEntity;
import org.junit.jupiter.api.Test;

/** A colonist stays with the player while the talk menu is open: until it closes, or for a good while at most. */
class TalkHoldTest {
    private static final ColonyKey HOME = new ColonyKey(1, Level.OVERWORLD);
    private final UUID alex = UUID.randomUUID();
    private final UUID sam = UUID.randomUUID();

    @Test
    void theColonistIsHeldUntilTheMenuCloses() {
        TalkHold holds = new TalkHold();
        holds.hold(alex, HOME, 7, 0);
        holds.hold(sam, HOME, 8, 0);
        assertEquals(new TalkHold.Hold(HOME, 7, TalkHold.MAX_TICKS), holds.active(100).get(alex));
        holds.release(alex, HOME, 8);
        assertEquals(2, holds.active(100).size(), "closing a menu with someone else lets go of nobody");
        holds.release(alex, HOME, 7);
        assertEquals(1, holds.active(100).size(), "only Sam's colonist is still held");
    }

    /** The answer comes a second after the choice, and by then the menu may be closed or open with another. */
    @Test
    void onlyTheColonistOfTheOpenMenuIsHeld() {
        TalkHold holds = new TalkHold();
        holds.hold(alex, HOME, 7, 0);
        assertTrue(holds.holding(alex, HOME, 7));
        assertFalse(holds.holding(alex, HOME, 8));
        assertFalse(holds.holding(sam, HOME, 7));
        holds.release(alex, HOME, 7);
        assertFalse(holds.holding(alex, HOME, 7));
    }

    @Test
    void aColonistJustHitIsLetGo() {
        LivingEntity body = mock(LivingEntity.class);
        LivingEntity zombie = mock(LivingEntity.class);
        assertFalse(TalkHold.hit(body));
        when(body.getLastHurtByMob()).thenReturn(zombie);
        assertFalse(TalkHold.hit(body), "a while ago");
        body.hurtTime = 10;
        assertTrue(TalkHold.hit(body));
        when(body.getLastHurtByMob()).thenReturn(null);
        assertFalse(TalkHold.hit(body), "a cactus is no reason to break off");
    }

    @Test
    void anOpenMenuLetsGoAfterAWhile() {
        TalkHold holds = new TalkHold();
        holds.hold(alex, HOME, 7, 0);
        holds.hold(alex, HOME, 7, 1000);
        assertEquals(1, holds.active(TalkHold.MAX_TICKS + 999).size(), "each choice holds them longer");
        assertTrue(holds.active(TalkHold.MAX_TICKS + 1001).isEmpty(), "left with the menu open, they go back to work");
    }

    /** The colonist went back to work, the player still has the menu open. */
    @Test
    void theTalkGoesOnWithoutHoldingThemUntilTheMenuCloses() {
        TalkHold holds = new TalkHold();
        holds.hold(alex, HOME, 7, 0);
        holds.letGo(alex);
        assertFalse(holds.holding(alex, HOME, 7));
        assertTrue(holds.talking(alex, HOME, 7));
        assertFalse(holds.talking(alex, new ColonyKey(1, Level.NETHER), 7), "a colony of the same number elsewhere");
        holds.release(alex, HOME, 7);
        assertFalse(holds.talking(alex, HOME, 7));
    }
}
