package me.bytefox.hearthvalley.requests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import me.bytefox.hearthvalley.content.ContentLibrary;
import me.bytefox.hearthvalley.personality.Archetype;
import org.junit.jupiter.api.Test;

/** The numbers of requests are those agreed on, and a broken file doesn't stop them. */
class RequestTableTest {
    private static final String BUNDLED = ContentLibrary.bundled(RequestTable.FILE);
    private final RequestTable table = RequestTable.parse(BUNDLED);

    @Test
    void newRequestsGoByThePlayersAndNeverPassAThirdOfTheGrownUps() {
        assertEquals(5 / 7.0, table.perDay(1, 25), 1e-9);
        assertEquals(9 / 7.0, table.perDay(2, 25), 1e-9);
        assertEquals(17 / 7.0, table.perDay(4, 25), 1e-9);
        assertEquals(81 / 7.0, table.perDay(20, 150), 1e-9);
        assertEquals(1 / 3.0, table.perDay(1, 1), 1e-9);
        assertEquals(5 / 3.0, table.perDay(20, 5), 1e-9);
        assertEquals(0, table.perDay(1, 0), 1e-9);
        assertEquals(0, table.perDay(0, 25), 1e-9, "a day nobody played brings nothing");
    }

    @Test
    void theLimitsAreThoseAgreedOn() {
        assertEquals(2, table.freeAtOnce(1));
        assertEquals(5, table.freeAtOnce(4));
        assertFalse(table.gone(10, 11));
        assertTrue(table.gone(10, 12));
        assertTrue(table.mayTake(1));
        assertFalse(table.mayTake(2));
    }

    @Test
    void theDifficultiesOfAKindAreThoseAgreedOn() {
        assertEquals(EnumSet.allOf(RequestKind.class), table.kinds().keySet());
        assertEquals(Set.of(Difficulty.EASY), table.kinds().get(RequestKind.CHECK_ON).difficulties());
        assertEquals(Set.of(Difficulty.EASY, Difficulty.MEDIUM), table.kinds().get(RequestKind.DELIVER).difficulties());
        assertEquals(EnumSet.allOf(Difficulty.class), table.kinds().get(RequestKind.BRING).difficulties());
        assertEquals(Set.of(Difficulty.MEDIUM), table.kinds().get(RequestKind.RECONCILE).difficulties());
        assertEquals(Set.of(Difficulty.MEDIUM, Difficulty.HARD), table.kinds().get(RequestKind.HUNT).difficulties());
    }

    @Test
    void reconcilingWeighsTwiceAsMuchAsTheOtherKinds() {
        table.kinds().forEach((kind, settings) -> assertEquals(kind == RequestKind.RECONCILE ? 2 : 1, settings.weight(), kind.id()));
        assertEquals(2 * table.weight(RequestKind.HUNT, 5), table.weight(RequestKind.RECONCILE, 5), 1e-9);
    }

    @Test
    void timeFriendshipAndRewardAreThoseAgreedOn() {
        assertEquals(new RequestTable.Terms(6, 3, 5, -2, -1, 3, 6, new RequestTable.Thing(3, true, false)), table.difficulties().get(Difficulty.EASY));
        assertEquals(new RequestTable.Terms(3, 5, 8, -4, -2, 8, 14, new RequestTable.Thing(2, false, false)), table.difficulties().get(Difficulty.MEDIUM));
        assertEquals(new RequestTable.Terms(1, 10, 12, -6, -3, 20, 32, new RequestTable.Thing(1, false, true)), table.difficulties().get(Difficulty.HARD));
    }

    @Test
    void aKindJustAskedForWeighsAQuarterAndAfterTwoWeeksHalfAsMuchAgain() {
        assertEquals(0.25, table.weight(RequestKind.BRING, 0), 1e-9);
        assertEquals(0.875, table.weight(RequestKind.BRING, 7), 1e-9);
        assertEquals(1.5, table.weight(RequestKind.BRING, 14), 1e-9);
        assertEquals(1.5, table.weight(RequestKind.BRING, 100), 1e-9);
    }

    @Test
    void theFilesNumbersAreUsed() {
        RequestTable edited = RequestTable.parse(BUNDLED.replace("\"perPlayer\": 4", "\"perPlayer\": 13"));
        assertEquals(2, edited.perDay(1, 25), 1e-9);
    }

    @Test
    void aBrokenFileOrOneForOtherRulesGivesWayToTheModsOwn() {
        assertEquals(table, RequestTable.parse("{"));
        assertEquals(table, RequestTable.parse(BUNDLED.replace("\"format\": 1", "\"format\": 99").replace("\"perPlayer\": 4", "\"perPlayer\": 9")));
        assertEquals(table, RequestTable.parse(BUNDLED.replace("\"days\": 7", "\"days\": 0")), "nothing to divide by");
        assertEquals(table, RequestTable.parse(BUNDLED.replace("[3, 6]", "[6, 3]")));
        assertEquals(table, RequestTable.parse(BUNDLED.replace("\"hunt\"", "\"dance\"")));
        assertEquals(table, RequestTable.parse(BUNDLED.replaceAll("\"bag\": \\d", "\"bag\": 0")));
    }

    @Test
    void aCharacterTheFileDoesntNameIsTalkedRoundLikeItsFamily() {
        assertEquals(Approach.JOKE, table.approach(new Archetype("optimist", "cheerful", 1, 0, Map.of())));
        assertEquals(Approach.CALM, table.approach(new Archetype("dreamer", "cheerful", 1, 0, Map.of())));
        assertEquals(Approach.PLAIN, table.approach(new Archetype("pirate", "grumpy", 1, 0, Map.of())));
        assertEquals(Approach.CALM, table.approach(new Archetype("pirate", "salty", 1, 0, Map.of())));
    }
}
