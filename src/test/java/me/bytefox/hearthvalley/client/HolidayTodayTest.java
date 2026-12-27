package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.HolidayActivities;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class HolidayTodayTest {
    private static final MayorBook.Past LAST_YEAR = new MayorBook.Past(1, "fair", "fair.won", List.of("Ann", "farmer", "kind", "Dev", "Bob, Cid"));
    private static final MayorBook.Past MINE = new MayorBook.Past(2, "fair", "fair.won", List.of("Bob", "baker", "kind", "Dev", "Ann, Cid"));
    private static final MayorBook.Past SAMS = new MayorBook.Past(2, "fair", "fair.alone", List.of("Cid", "smith", "kind", "Sam"));
    private static final MayorBook.Past PEACE = new MayorBook.Past(2, "flowers", "flowers.peace", List.of("Ann", "Bob", "Dev"));

    private static MayorBook.Calendar calendar(String holiday, String state, int people, MayorBook.Past... past) {
        MayorBook.Year none = new MayorBook.Year(0, 0, 0, 0, 0, 0);
        var festivity = state == null ? null : new MayorBook.Festivity(state, java.util.stream.IntStream.range(0, people)
                .mapToObj(i -> new MayorBook.Somebody(i, "Colonist " + i, "")).toList());
        return new MayorBook.Calendar("Bytefox", 1, new MayorBook.Date(1, 1, 2), true, holiday, 24, List.of(), List.of(), none, none, List.of(), festivity,
                List.of(past), List.of());
    }

    private static Component words(String key, Object... args) {
        return Component.translatable("hearthvalley." + key, args);
    }

    @Test
    void theTaskGivesWayToWhatThisMayorBroughtAbout() {
        assertEquals(words("book.village.fair.choose.3"), HolidayToday.task(calendar("fair", "choose", 3, LAST_YEAR, SAMS), "Dev"));
        assertEquals(words("book.village.fair.choose.2"), HolidayToday.task(calendar("fair", "choose", 2), "Dev"));
        assertEquals(words("book.village.fair.choose.1"), HolidayToday.task(calendar("fair", "choose", 1), "Dev"));
        // Held twice this year by a command: the last one counts.
        assertEquals(words("feed.holiday.fair.master", "Eve", "farmer"), HolidayToday.task(calendar("fair", "done", 1, MINE,
                new MayorBook.Past(2, "fair", "fair.master", List.of("Eve", "farmer"))), "Dev"));
        for (String reader : List.of("Dev", "Sam")) {
            // One for the whole colony, whoever of its mayors named them.
            assertEquals(words("feed.holiday.fair.won", "Bob", "Dev"), HolidayToday.task(calendar("fair", "done", 1, LAST_YEAR, MINE), reader));
        }
        assertEquals(words("feed.holiday.flowers.peace", "Ann", "Bob", "Dev"), HolidayToday.task(calendar("flowers", "done", 0, PEACE), "Dev"));
        assertEquals(words("holiday.flowers.guest"), HolidayToday.task(calendar("flowers", "guest", 0), "Dev"));
        assertNull(HolidayToday.task(calendar("harvest", null, 0), "Dev"));
        // Three of them: the count stays in the task, the treats themselves are told under it.
        MayorBook.Past treat = new MayorBook.Past(2, "harvest", "harvest.shared", List.of("Ann", "Bob", "Dev"));
        assertEquals(words("holiday.harvest.three"), HolidayToday.task(calendar("harvest", "three", 0, treat, treat, treat), "Dev"));
        assertEquals("hearthvalley.feed.holiday.harvest.shared", HolidayToday.remembered(treat).getString());
    }

    /** A mayor by the name of a number has no part in the year's numbers. */
    @Test
    void theYearInNumbersIsNobodysOwn() {
        MayorBook.Past pair = new MayorBook.Past(2, "founding", "founding.craft", List.of("Ann", "Bob", "Dev"));
        MayorBook.Past year = new MayorBook.Past(2, "founding", "founding.year", List.of("3", "1", "0"));
        assertEquals(words("feed.holiday.founding.craft", "Ann", "Bob", "Dev"), HolidayToday.task(calendar("founding", "done", 0, pair, year), "Dev"));
        assertFalse(HolidayActivities.words("founding").own(year, "0"));
    }

    @Test
    void whatCameOfItThisYearIsTodays() {
        assertEquals(List.of(SAMS, MINE), HolidayToday.results(calendar("fair", "done", 1, LAST_YEAR, SAMS, MINE, PEACE)));
        assertEquals(List.of(), HolidayToday.results(calendar("", null, 0, SAMS)));
    }

    @Test
    void aMayorTheChronicleDoesNotKnowReadsOfTheDay() {
        assertEquals(words("feed.holiday.fair"), HolidayToday.task(calendar("fair", "done", 1, LAST_YEAR), "Dev"));
    }

    /** Another mayor's bouquet is their own, unlike the fair's title. */
    @Test
    void whatAnotherMayorBroughtAboutIsNotMine() {
        assertEquals(words("feed.holiday.flowers"), HolidayToday.task(calendar("flowers", "done", 0, PEACE), "Sam"));
    }

    @Test
    void theFairAndFoundingDaySayWhatTheyWorkAs() {
        assertTrue(HolidayActivities.words("fair").trade());
        assertFalse(HolidayActivities.words("flowers").trade());
        assertFalse(HolidayActivities.words("harvest").trade());
        assertTrue(HolidayActivities.words("founding").trade());
    }

    /** The day after the Gift Exchange its page still has something to do. */
    @Test
    void thePageOfYesterdaysHolidaySaysSo() {
        assertEquals("hearthvalley.holiday.now", HolidayPage.now(calendar("gift_exchange", "choose", 0)));
        assertEquals("hearthvalley.book.village.yesterday", HolidayPage.now(calendar("", "opens", 1)));
    }

    @Test
    void aHolidayAheadSaysWhatThereWillBeToDo() {
        assertEquals(words("holiday.fair.todo"), HolidayPage.todo("fair"));
        assertEquals(words("holiday.flowers.todo"), HolidayPage.todo("flowers"));
        assertEquals(words("holiday.harvest.todo"), HolidayPage.todo("harvest"));
        assertEquals(words("holiday.remembrance.todo"), HolidayPage.todo("remembrance"));
        assertEquals(words("holiday.founding.todo"), HolidayPage.todo("founding"));
        assertEquals(words("holiday.gift_exchange.todo"), HolidayPage.todo("gift_exchange"));
        assertNull(HolidayPage.todo("year_end"), "nothing to do on it");
    }
}
