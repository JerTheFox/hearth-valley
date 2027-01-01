package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import me.bytefox.hearthvalley.book.ChroniclePages;
import me.bytefox.hearthvalley.book.ChroniclePages.Ask;
import me.bytefox.hearthvalley.book.ChroniclePages.Departed;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.chronicle.VillageChronicle.Numbers;
import me.bytefox.hearthvalley.network.ChronicleAnswer;
import me.bytefox.hearthvalley.network.ChronicleRequest;
import org.junit.jupiter.api.Test;

/** The chronicle's pages in an open book: each asked for once, and the star until the season's end is read. */
class ChronicleShelfTest {
    private final List<String> sent = new ArrayList<>();

    private ChronicleShelf shelf(int unread) {
        return new ChronicleShelf(new MayorBook.Chronicle(7, unread), asked -> sent.add(asked.colonyId() + " " + asked.what() + " " + asked.number()));
    }

    private static ChronicleAnswer answer(int colony, Ask what, int number, ChroniclePages.Page page) {
        return new ChronicleAnswer(new ChronicleRequest(colony, what, number), page);
    }

    private static ChroniclePages.Year year(int year) {
        return new ChroniclePages.Year(year, 1, year, new MayorBook.Date(1, 3, year), null, null, List.of());
    }

    @Test
    void aPageIsAskedForOnceAndKept() {
        ChronicleShelf shelf = shelf(-1);
        assertNull(shelf.year(0));
        assertNull(shelf.year(0));
        assertFalse(shelf.missing(Ask.YEAR, 0), "on its way");
        ChroniclePages.Year now = year(12);
        shelf.arrived(answer(7, Ask.YEAR, 0, now));
        assertSame(now, shelf.year(0));
        assertSame(now, shelf.year(12), "the same by its number");
        shelf.year(11);
        assertEquals(List.of("7 YEAR 0", "7 YEAR 11"), sent);
    }

    @Test
    void onePageDoesNotStandForAnother() {
        ChronicleShelf shelf = shelf(-1);
        shelf.past(3);
        shelf.past(4);
        shelf.arrived(answer(7, Ask.PAST, 4, new ChroniclePages.Past(4, "Ann", false, "", null, null, List.of())));
        assertNull(shelf.past(3), "turned further since, this one is still to come");
        assertEquals("Ann", shelf.past(4).name());
    }

    /** The colony was deleted while the book was open. */
    @Test
    void whatIsNotThereIsNotWaitedFor() {
        ChronicleShelf shelf = shelf(-1);
        shelf.former();
        shelf.arrived(answer(7, Ask.FORMER, 0, null));
        assertNull(shelf.former());
        assertTrue(shelf.missing(Ask.FORMER, 0));
        assertEquals(1, sent.size(), "nor asked for again");
    }

    /** The chronicle was handed over: what is there stays before the player until the new page comes. */
    @Test
    void withAnotherChroniclerThePagesAreAskedForAnew() {
        ChronicleShelf shelf = shelf(-1);
        ChroniclePages.Year before = new ChroniclePages.Year(2, 1, 2, new MayorBook.Date(1, 3, 2), null, new ChroniclePages.Name(4, "Ann"), List.of());
        shelf.chronicler(4);
        shelf.year(0);
        shelf.arrived(answer(7, Ask.YEAR, 0, before));
        shelf.chronicler(4);
        assertSame(before, shelf.year(0));
        assertEquals(1, sent.size(), "nothing has changed");
        shelf.chronicler(5);
        assertSame(before, shelf.year(0));
        assertSame(before, shelf.year(0));
        assertEquals(List.of("7 YEAR 0", "7 YEAR 0"), sent);
        ChroniclePages.Year after = year(2);
        shelf.arrived(answer(7, Ask.YEAR, 0, after));
        assertSame(after, shelf.year(0));
        assertSame(after, shelf.year(2));
        assertEquals(2, sent.size());
    }

    @Test
    void anotherBooksPageIsLetGo() {
        ChronicleShelf shelf = shelf(-1);
        shelf.year(0);
        shelf.arrived(answer(8, Ask.YEAR, 0, year(2)));
        assertNull(shelf.year(0));
    }

    @Test
    void theStarShowsTheWayAndGoesOnceTheSeasonIsBeforeThePlayer() {
        // The winter of year 3.
        ChronicleShelf shelf = shelf(11);
        assertTrue(shelf.fresh());
        assertTrue(shelf.fresh(3, 3));
        assertFalse(shelf.fresh(4, 3));
        assertTrue(shelf.freshBefore(4));
        assertFalse(shelf.freshBefore(3));
        assertTrue(shelf.freshAfter(2));
        assertFalse(shelf.freshAfter(3));
        shelf.read(4, 0);
        assertTrue(shelf.fresh(), "another season");
        shelf.read(3, 3);
        shelf.read(3, 3);
        assertFalse(shelf.fresh() || shelf.fresh(3, 3) || shelf.freshBefore(4) || shelf.freshAfter(2));
        assertEquals(List.of("7 SEEN 11"), sent, "the server is told once");
    }

    @Test
    void withNothingUnreadThereIsNoStarAnywhere() {
        ChronicleShelf shelf = shelf(-1);
        assertFalse(shelf.fresh() || shelf.fresh(1, 0) || shelf.freshBefore(1) || shelf.freshAfter(1));
        shelf.read(1, 0);
        assertEquals(List.of(), sent);
    }

    @Test
    void theDeadAreFoundByNameAndJob() {
        List<Departed> all = List.of(new Departed(1, "Rénald", "", null), new Departed(2, "Ann Miller", "com.minecolonies.job.farmer", null));
        assertEquals(all, ChronicleTab.found(all, " "));
        assertEquals(all.subList(0, 1), ChronicleTab.found(all, "renald"));
        assertEquals(all.subList(1, 2), ChronicleTab.found(all, "FARMER"));
        assertEquals(List.of(), ChronicleTab.found(all, "nobody"));
    }

    @Test
    void aSeasonsNumbersAreNeverTornFromTheirWords() {
        // No language is loaded here: a line is as wide as its keys and signs are long.
        var lines = SeasonNumbers.lines(season(new Numbers(12, 0, 2, 11, 1), 5), 70, line -> line.getString().length());
        assertEquals(List.of("hearthvalley.book.chronicle.arrived,", "hearthvalley.book.chronicle.grown_up,", "hearthvalley.book.chronicle.died,",
                "hearthvalley.book.chronicle.returned"), lines.stream().map(line -> line.getString().replaceFirst("^H", "h")).toList());
        assertEquals(1, SeasonNumbers.lines(season(new Numbers(1, 1, 0, 0, 0), 5), 200, line -> line.getString().length()).size());
        assertEquals(1, SeasonNumbers.lines(season(new Numbers(0, 0, 0, 0, 0), 5), 200, line -> 0).size());
        assertEquals(1, SeasonNumbers.whole(season(new Numbers(1, 0, 0, 0, 0), 5), 200, line -> 0).size());
        assertEquals(2, SeasonNumbers.whole(season(new Numbers(1, 0, 0, 0, 0), 5), 200, line -> 300).size(), "how many lived there goes below");
    }

    /** Neither "no changes" nor a count that may not be the whole of it. */
    @Test
    void aSeasonOlderThanTheChronicleHasNoNumbers() {
        for (Numbers numbers : List.of(new Numbers(0, 0, 0, 0, 0), new Numbers(1, 0, 0, 2, 0))) {
            assertEquals(List.of(), SeasonNumbers.lines(season(numbers, -1), 200, line -> 0));
            assertEquals(List.of(), SeasonNumbers.whole(season(numbers, -1), 200, line -> 0));
        }
    }

    private static ChroniclePages.Season season(Numbers numbers, int residents) {
        return new ChroniclePages.Season(ChroniclePages.State.OVER, numbers, residents, List.of(), 0, List.of());
    }
}
