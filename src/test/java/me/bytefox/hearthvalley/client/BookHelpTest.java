package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** The question mark in the mayor's book: which section it opens, how it closes, and how long it glows. */
class BookHelpTest {
    private int saved;

    private BookHelp help(boolean seen) {
        return new BookHelp(seen, () -> saved++);
    }

    @Test
    void theFirstTimeItOpensAtTheStart() {
        BookHelp help = help(false);
        help.press("people");
        assertEquals("start", help.section().id());
        help.press("people");
        help.press("people");
        assertEquals("people", help.section().id());
    }

    @Test
    void itOpensAtTheSectionOfTheTab() {
        for (String tab : new String[] {"village", "people", "calendar", "letters", "requests"}) {
            BookHelp help = help(true);
            help.press(tab);
            assertEquals(tab, help.section().id());
        }
    }

    @Test
    void aTabWithNoSectionYetOpensAtTheStart() {
        BookHelp help = help(true);
        help.press("souvenirs");
        assertEquals("start", help.section().id());
    }

    @Test
    void theMarkAndEscapeCloseIt() {
        BookHelp help = help(true);
        assertFalse(help.close(), "Escape is the book's while there is no help");
        help.press("village");
        assertTrue(help.open());
        help.press("village");
        assertFalse(help.open());
        help.press("village");
        help.turnTo(HelpSections.ALL.getLast());
        assertTrue(help.close());
        assertFalse(help.open());
    }

    @Test
    void anotherSectionBeginsAtItsTop() {
        BookHelp help = help(true);
        help.press("village");
        help.scroll().within(500, 100);
        help.scroll().by(60);
        help.turnTo(HelpSections.ALL.getFirst());
        assertEquals("start", help.section().id());
        assertEquals(0, help.scroll().offset());
    }

    @Test
    void itGlowsUntilFirstOpenedAndSavesThatOnce() {
        BookHelp help = help(false);
        assertTrue(help.glows());
        assertEquals(0, saved);
        help.press("village");
        assertFalse(help.glows());
        help.press("village");
        help.press("village");
        assertFalse(help.glows());
        assertEquals(1, saved);
        // The book opened again, or the game started again.
        assertFalse(help(true).glows());
    }
}
