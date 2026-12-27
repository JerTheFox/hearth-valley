package me.bytefox.hearthvalley.requests;

import static org.junit.jupiter.api.Assertions.assertEquals;

import me.bytefox.hearthvalley.village.CohesionTable.Outcomes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

/** How the colony's requests ended over the last four weeks that were played. */
class RequestHistoryTest {
    private final RequestHistory history = new RequestHistory();

    @Test
    void eachEndIsCountedOnce() {
        history.add(RequestHistory.End.DONE);
        history.add(RequestHistory.End.DONE);
        history.newDay();
        history.add(RequestHistory.End.FAILED);
        history.add(RequestHistory.End.IGNORED);
        history.add(RequestHistory.End.ANSWERED);
        assertEquals(new Outcomes(2, 1, 1, 5), history.lately());
    }

    @Test
    void anEndIsForgottenAfter28Days() {
        history.add(RequestHistory.End.DONE);
        for (int day = 1; day < 28; day++) {
            history.newDay();
            assertEquals(1, history.lately().done(), "day " + day);
        }
        history.newDay();
        assertEquals(Outcomes.NONE, history.lately());
    }

    @Test
    void itIsSavedWithItsDays() {
        history.add(RequestHistory.End.DONE);
        history.newDay();
        history.add(RequestHistory.End.FAILED);
        CompoundTag world = new CompoundTag();
        world.put("history", history.save());
        RequestHistory read = RequestHistory.load(world.getList("history", Tag.TAG_INT_ARRAY));
        assertEquals(history.lately(), read.lately());
        for (int day = 0; day < 27; day++) {
            read.newDay();
        }
        assertEquals(new Outcomes(0, 0, 1, 1), read.lately(), "the older one goes first");
    }

    @Test
    void nothingSavedIsAnEmptyHistory() {
        RequestHistory read = RequestHistory.load(new ListTag());
        assertEquals(Outcomes.NONE, read.lately());
        read.add(RequestHistory.End.DONE);
        assertEquals(1, read.lately().done());
    }
}
