package me.bytefox.hearthvalley.friendship;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class PresenceTest {
    @Test
    void anotherWorldKnowsNobodyYet() {
        UUID alex = UUID.randomUUID();
        Presence presence = new Presence();
        presence.seen(alex);
        presence.newDay(5);
        presence.seen(alex);
        assertTrue(presence.active(alex, 6, 7));
        presence.clear();
        assertFalse(presence.present(alex));
        assertFalse(presence.active(alex, 6, 7), "seen in the world before");
    }
}
