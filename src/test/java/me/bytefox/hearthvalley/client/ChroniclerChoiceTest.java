package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import me.bytefox.hearthvalley.book.Chroniclers;
import me.bytefox.hearthvalley.book.Chroniclers.Writer;
import me.bytefox.hearthvalley.chronicle.VillageChronicle.Handed;
import me.bytefox.hearthvalley.client.ChroniclerChoice.End;
import me.bytefox.hearthvalley.network.ChroniclerAnswer;
import org.junit.jupiter.api.Test;

/** Whom the player looks at in the choice of a chronicler, and what they can do about them. */
class ChroniclerChoiceTest {
    private final List<String> sent = new ArrayList<>();
    private final List<Integer> writes = new ArrayList<>();
    private final ChroniclerChoice choice = new ChroniclerChoice(7, asked -> sent.add(asked.colonyId() + " " + asked.number()), writes::add);

    private static Writer writer(int number, String name) {
        return new Writer(number, name, "com.minecolonies.job.farmer", "grumbler", 1, null);
    }

    private static Chroniclers.Page page(int chronicler, boolean may, int... numbers) {
        return new Chroniclers.Page(chronicler, may, IntStream.of(numbers).mapToObj(one -> writer(one, "Colonist " + one)).toList());
    }

    private void arrives(int number, Handed handed, Chroniclers.Page page) {
        choice.arrived(new ChroniclerAnswer(7, number, handed, page));
    }

    private void opens(Chroniclers.Page page) {
        choice.open();
        arrives(0, null, page);
    }

    @Test
    void itOpensOnWhoWritesNow() {
        choice.open();
        assertNull(choice.page());
        assertFalse(choice.missing(), "on its way");
        arrives(0, null, page(2, true, 1, 2, 3));
        assertEquals(2, choice.picked().number());
        assertEquals(End.NOW, choice.end());
        assertEquals(List.of("7 0"), sent);
        assertEquals(List.of(2), writes, "the page behind it hears who writes");
    }

    @Test
    void itIsHandedOverOnceAndTheChoiceIsDone() {
        opens(page(1, true, 1, 2));
        choice.pick(writer(2, "Colonist 2"));
        assertEquals(End.HAND, choice.end());
        choice.hand();
        choice.hand();
        assertTrue(choice.waiting());
        assertEquals(List.of("7 0", "7 2"), sent, "a second click waits for the first one's answer");
        assertFalse(choice.done());
        arrives(2, Handed.DONE, page(2, true, 1, 2));
        assertTrue(choice.done());
        assertFalse(choice.done(), "said once");
        assertEquals(List.of(1, 2), writes);
    }

    @Test
    void whoDiedMeanwhileIsStillThereToReadOf() {
        opens(page(1, true, 1, 2, 3));
        choice.pick(writer(2, "Colonist 2"));
        choice.hand();
        arrives(2, Handed.NOT_HERE, page(1, true, 1, 3));
        assertFalse(choice.done());
        assertEquals("Colonist 2", choice.picked().name());
        assertEquals(End.GONE, choice.end());
        choice.hand();
        assertEquals(2, sent.size(), "nobody to hand it to");
        choice.pick(writer(3, "Colonist 3"));
        assertEquals(End.HAND, choice.end());
    }

    /** Another officer was first. */
    @Test
    void whoWritesByNowIsNotHandedItAgain() {
        opens(page(1, true, 1, 2));
        choice.pick(writer(2, "Colonist 2"));
        choice.hand();
        arrives(2, Handed.ALREADY, page(2, true, 1, 2));
        assertFalse(choice.done());
        assertEquals(End.NOW, choice.end());
        assertEquals(List.of(1, 2), writes);
    }

    @Test
    void whoMayNotOnlyReads() {
        opens(page(1, false, 1, 2));
        choice.pick(writer(2, "Colonist 2"));
        assertEquals(End.RIGHTS, choice.end());
        choice.hand();
        assertEquals(List.of("7 0"), sent);
    }

    @Test
    void aRightLostMeanwhileAndAChildAreSaid() {
        opens(page(1, true, 1, 2));
        choice.pick(writer(2, "Colonist 2"));
        choice.hand();
        arrives(2, Handed.NOT_ALLOWED, page(1, false, 1, 2));
        assertEquals(End.RIGHTS, choice.end());
        opens(page(1, true, 1, 2));
        choice.pick(writer(2, "Colonist 2"));
        choice.hand();
        arrives(2, Handed.CHILD, page(1, true, 1));
        assertEquals(End.CHILD, choice.end());
    }

    @Test
    void theColonyIsGoneOrTheBookIsOfAnother() {
        opens(page(1, true, 1, 2));
        choice.arrived(new ChroniclerAnswer(8, 0, null, page(5, true, 5)));
        assertEquals(1, choice.page().chronicler());
        arrives(0, null, null);
        assertTrue(choice.missing());
        assertNull(choice.page());
    }

    /** Closed and opened anew before the answer came: it doesn't close what the player looks at now. */
    @Test
    void aLateAnswerClosesNothing() {
        opens(page(1, true, 1, 2));
        choice.pick(writer(2, "Colonist 2"));
        choice.hand();
        choice.open();
        arrives(2, Handed.DONE, page(2, true, 1, 2));
        assertFalse(choice.done());
        assertEquals(End.NOW, choice.end());
    }

    @Test
    void theyAreFoundByNameJobAndCharacterInTheirOrder() {
        // No language is loaded here: jobs and characters are found by their keys.
        List<Writer> all = List.of(new Writer(1, "R\u00e9nald", "", "worrier", 1, null), writer(2, "Ann Miller"), new Writer(3, "Olaf", "com.minecolonies.job.builder", "worrier", 0, null));
        assertEquals(all, ChroniclerChoice.found(all, " "));
        assertEquals(all.subList(0, 1), ChroniclerChoice.found(all, "renald"));
        assertEquals(all.subList(1, 2), ChroniclerChoice.found(all, "FARMER"));
        assertEquals(List.of(all.get(0), all.get(2)), ChroniclerChoice.found(all, "worrier"));
        assertEquals(List.of(), ChroniclerChoice.found(all, "nobody"));
    }
}
