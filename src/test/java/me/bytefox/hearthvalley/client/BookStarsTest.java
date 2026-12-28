package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import me.bytefox.hearthvalley.book.BookNews;
import me.bytefox.hearthvalley.network.BookSeen;
import org.junit.jupiter.api.Test;

/** One rule for the stars of what is new: a colonist's page opened, it is seen, and stays marked there until the player leaves. */
class BookStarsTest {
    private static final String CAKE = "minecraft:cake";
    private static final String BREAD = "minecraft:bread";
    private final List<BookSeen> sent = new ArrayList<>();
    private final BookStars stars = new BookStars(sent::add);
    private final BookStars.News ann = new BookStars.News(1, 7, Set.of(BookNews.LEVEL, CAKE));
    private final BookStars.News bob = new BookStars.News(1, 8, Set.of(BREAD));
    private final BookStars.News kim = new BookStars.News(1, 9, Set.of());

    @Test
    void theNameHasAStarUntilTheirPageIsOpened() {
        assertTrue(stars.fresh(ann));
        assertFalse(stars.fresh(kim));
        stars.open(ann);
        assertFalse(stars.fresh(ann));
        assertTrue(stars.fresh(bob), "nobody opened his");
        assertEquals(Set.of(new BookSeen(1, 7, BookNews.LEVEL), new BookSeen(1, 7, CAKE)), Set.copyOf(sent), "the server knows");
        assertEquals(2, sent.size());
    }

    @Test
    void onThePageItIsMarkedUntilThePlayerLeaves() {
        stars.open(ann);
        assertTrue(stars.marked(ann, CAKE) && stars.marked(ann, BookNews.LEVEL));
        assertFalse(stars.marked(ann, BREAD));
        assertFalse(stars.marked(bob, BREAD), "his page isn't open");
        stars.open(ann);
        assertTrue(stars.marked(ann, CAKE), "a click on the one already open");
        stars.open(bob);
        assertTrue(stars.marked(bob, BREAD));
        stars.open(ann);
        assertFalse(stars.marked(ann, CAKE), "back again it isn't new");
        assertEquals(3, sent.size(), "told once");
    }

    @Test
    void theListAgainIsLeavingToo() {
        stars.open(ann);
        stars.leave();
        assertFalse(stars.marked(ann, CAKE));
        stars.open(ann);
        assertFalse(stars.marked(ann, CAKE));
    }
}
