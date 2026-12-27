package me.bytefox.hearthvalley.book;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class HandoverDataTest {
    private static final ColonyKey FIRST = new ColonyKey(1, Level.OVERWORLD);
    private static final ColonyKey SECOND = new ColonyKey(2, Level.OVERWORLD);
    private final UUID alex = UUID.randomUUID();

    @Test
    void aBookIsHandedOverOncePerColony() {
        HandoverData data = new HandoverData();
        assertFalse(data.given(alex, FIRST));
        data.give(alex, FIRST, "Ann");
        assertTrue(data.given(alex, FIRST));
        assertFalse(data.given(alex, SECOND), "another colony hands over its own");
        data.forget(alex);
        assertFalse(data.given(alex, FIRST), "forgotten, as if new");
    }

    @Test
    void aDeletedColonysBookIsHandedOverAgainByTheColonyThatGetsItsId() {
        HandoverData data = new HandoverData();
        data.give(alex, FIRST, "Ann");
        data.give(alex, SECOND, "Ann");
        data.forgetColony(FIRST);
        assertFalse(data.given(alex, FIRST));
        assertTrue(data.given(alex, SECOND));
        assertEquals(List.of(SECOND), data.untold(alex), "nor is anyone told of a book of a colony that is gone");
    }
}
