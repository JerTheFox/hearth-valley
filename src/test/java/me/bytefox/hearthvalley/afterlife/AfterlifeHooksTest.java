package me.bytefox.hearthvalley.afterlife;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IVisitorData;
import org.junit.jupiter.api.Test;

class AfterlifeHooksTest {
    /** A guest at the tavern dies by the same event as a colonist. */
    @Test
    void aGuestIsNotOneOfTheColonysDead() {
        assertTrue(AfterlifeHooks.colonist(mock(ICitizenData.class)));
        assertFalse(AfterlifeHooks.colonist(mock(IVisitorData.class)));
        assertFalse(AfterlifeHooks.colonist(null));
    }
}
