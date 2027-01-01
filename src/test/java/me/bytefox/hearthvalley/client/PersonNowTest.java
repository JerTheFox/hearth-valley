package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import me.bytefox.hearthvalley.book.MayorBook;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

/** What the frame on top of a colonist's page says: the trouble, the place, praise and gifts. */
class PersonNowTest {
    private static final MayorBook.Place SCHOOL = new MayorBook.Place("com.minecolonies.building.school", 30, 2);

    private static MayorBook.Friend friend(String status, boolean sick, boolean birthday, MayorBook.Place place) {
        return new MayorBook.Friend("Bytefox", 1, 7, "Luana", "", 0, 0, status, false, birthday, sick, false, place);
    }

    private static MayorBook.Known known(int gifts, int giftIn, String praise, int praiseIn, List<Integer> odds) {
        return new MayorBook.Known(1, 7, "Luana", List.of(), gifts, giftIn, praise, praiseIn, List.of(), odds, List.of(), null, "", 0);
    }

    private static MayorBook.Needed need(String kind, Integer... who) {
        return new MayorBook.Needed(kind, List.of(who), 3, -1, "", false);
    }

    private static PersonNow calm(MayorBook.Known known) {
        return PersonNow.of(friend("", false, false, SCHOOL), known, List.of());
    }

    private static List<String> icons(PersonNow now) {
        return now.lines().stream().map(PersonNow.Line::icon).toList();
    }

    private static String key(Component words) {
        return ((TranslatableContents) words.getContents()).getKey().replace("hearthvalley.", "");
    }

    private static PersonNow.Line line(PersonNow now, String icon) {
        return now.lines().stream().filter(line -> line.icon().equals(icon)).findFirst().orElseThrow();
    }

    @Test
    void onAQuietDayThePlaceThePraiseAndTheGifts() {
        PersonNow now = calm(known(0, 0, "level", 0, List.of()));
        assertEquals(List.of("place", "praise", "gift"), icons(now));
        assertFalse(now.urgent());
        assertEquals("book.page.now", key(line(now, "place").words()));
        assertEquals("book.page.praise", key(line(now, "praise").words()));
        assertEquals("book.page.gifts.left", key(line(now, "gift").words()));
        assertEquals(2, ((TranslatableContents) line(now, "gift").words().getContents()).getArgs()[0]);
    }

    @Test
    void theTroubleComesFirstAndOnlyTheirOwn() {
        PersonNow now = PersonNow.of(friend("", true, false, SCHOOL), known(0, 0, "", 0, List.of()),
                List.of(need("sick_no_healer", 7), need("hungry", 8), need("homeless", 7)));
        assertEquals(List.of("sick_no_healer", "homeless", "place", "praise", "gift"), icons(now));
        assertTrue(now.urgent());
        assertTrue(line(now, "sick_no_healer").urgent());
        assertFalse(line(now, "homeless").urgent());
        // The trouble is named already: the place goes without "Now at".
        assertEquals("com.minecolonies.building.school", ((TranslatableContents) line(now, "place").words().getContents()).getKey());
    }

    @Test
    void theIllWithAHealerAreNotUrgent() {
        PersonNow now = PersonNow.of(friend("", true, false, SCHOOL), known(0, 0, "", 0, List.of()), List.of());
        assertEquals("book.page.sick", key(now.lines().get(0).words()));
        assertFalse(now.urgent());
    }

    @Test
    void aStateIsNotSaidTwice() {
        assertEquals(List.of("neighbor_grief", "place", "praise", "gift"), icons(PersonNow.of(friend("grief", false, false, SCHOOL),
                known(0, 0, "", 0, List.of()), List.of(need("neighbor_grief", 7)))));
        assertEquals(List.of("neighbor_lonely", "place", "praise", "gift"), icons(PersonNow.of(friend("lonely", false, false, SCHOOL),
                known(0, 0, "", 0, List.of()), List.of())));
        // Those they are at odds with are named on the page.
        assertEquals(List.of("place", "praise", "gift"), icons(PersonNow.of(friend("odds", false, false, SCHOOL),
                known(0, 0, "", 0, List.of(8)), List.of(need("neighbor_quarrel", 7, 8)))));
    }

    @Test
    void anUnknownPlaceIsLeftOutAndOutdoorsSaysHowFar() {
        assertEquals(List.of("praise", "gift"), icons(PersonNow.of(friend("", false, false, null), known(0, 0, "", 0, List.of()), List.of())));
        PersonNow outdoors = PersonNow.of(friend("", false, false, new MayorBook.Place("", 30, 2)), known(0, 0, "", 0, List.of()), List.of());
        assertEquals("book.place.away.2", key(outdoors.lines().get(0).words()));
    }

    @Test
    void whatHasToWaitSaysHowLong() {
        assertEquals("book.page.praise.none", key(line(calm(known(0, 0, "", 0, List.of())), "praise").words()));
        assertEquals("book.page.praise.wait", key(line(calm(known(0, 0, "level", 4, List.of())), "praise").words()));
        assertEquals("book.page.praise.tomorrow", key(line(calm(known(0, 0, "level", 1, List.of())), "praise").words()));
        assertEquals("book.page.gifts.tomorrow", key(line(calm(known(1, 1, "", 0, List.of())), "gift").words()));
        assertEquals("book.page.gifts.next", key(line(calm(known(2, 5, "", 0, List.of())), "gift").words()));
        assertFalse(line(calm(known(2, 5, "", 0, List.of())), "gift").now());
        assertTrue(line(calm(known(1, 0, "", 0, List.of())), "gift").now());
    }

    @Test
    void aBirthdayGiftCountsPastTheWeeksTwo() {
        PersonNow now = PersonNow.of(friend("", false, true, SCHOOL), known(2, 0, "", 0, List.of()), List.of());
        assertEquals("gift.birthday", key(line(now, "gift").words()));
        assertTrue(line(now, "gift").now());
    }
}
