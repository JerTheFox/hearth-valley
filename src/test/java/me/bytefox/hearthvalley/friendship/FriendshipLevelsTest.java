package me.bytefox.hearthvalley.friendship;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import me.bytefox.hearthvalley.content.ContentLibrary;
import org.junit.jupiter.api.Test;

/** Friendship levels with players: one scale for the notebook and milestones, and how it cools. */
class FriendshipLevelsTest {
    private final FriendshipLevels levels = FriendshipLevels.parse(ContentLibrary.bundled(FriendshipLevels.FILE));

    @Test
    void levelsByRapport() {
        assertEquals("neutral", levels.level(0).id());
        assertEquals("likes", levels.level(5).id());
        assertEquals("friend", levels.level(20).id());
        assertEquals("good", levels.level(59).id());
        assertEquals("best", levels.level(100).id());
        assertEquals("odds", levels.level(-20).id());
        assertEquals("enemy", levels.level(-100).id());
        assertTrue(levels.level(80).rank() > levels.level(60).rank());
    }

    @Test
    void milestonesForTheWarmLevelsOnly() {
        assertTrue(levels.milestone(levels.level(20)));
        assertTrue(levels.milestone(levels.level(80)));
        assertFalse(levels.milestone(levels.level(5)), "liking someone is no occasion");
        assertFalse(levels.milestone(levels.level(-30)));
    }

    @Test
    void aFriendshipCoolsAfterAWeekWithoutContactButKeepsItsLevel() {
        assertEquals(75, levels.cooled(75, 7), "cooled within the week");
        assertEquals(74, levels.cooled(75, 8));
        for (int start : new int[] {5, 20, 40, 60, 80}) {
            assertEquals(start, levels.cooled(start, 100), "a level is lost by deeds only");
            assertEquals(start, levels.cooled(start + 1, 100));
        }
        assertEquals(0, levels.cooled(1, 100));
        assertEquals(0, levels.cooled(0, 100), "never below nothing");
    }

    @Test
    void aGrudgeFadesToNothing() {
        assertEquals(-50, levels.forgiven(-50, 1), "it happened yesterday");
        assertEquals(-49, levels.forgiven(-50, 2));
        assertEquals(0, levels.forgiven(-1, 2));
        assertEquals(0, levels.forgiven(0, 30));
        assertEquals(30, levels.forgiven(30, 30), "only a grudge fades");
        assertEquals(-50, levels.cooled(-50, 100), "and not by the friendship's rule");
    }

    @Test
    void talkWarmsUpToAGoodFriend() {
        assertEquals(2, levels.talk(0));
        assertEquals(2, levels.talk(-30), "talk mends a grudge too");
        assertEquals(1, levels.talk(39));
        assertEquals(0, levels.talk(40));
        assertEquals(0, levels.talk(100));
    }

    @Test
    void aFileOfTheOldRulesDoesntBendTheNewOnes() {
        FriendshipLevels old = FriendshipLevels.parse("""
                {"levels": [{"id": "neutral", "from": -100}], "milestones": [],
                "cooling": {"graceDays": 3, "perDay": 1, "warmFloor": 20, "coldFloor": -20},
                "talk": {"firstTalkOfTheDay": 9, "praise": 9}}""");
        assertEquals("best", old.level(90).id());
        assertEquals(2, old.talk(0));
        assertEquals(75, old.cooled(75, 7));
    }

    @Test
    void aBrokenFileLeavesOneNeutralLevel() {
        FriendshipLevels broken = FriendshipLevels.parse("not json");
        assertEquals("neutral", broken.level(90).id());
        assertEquals(90, broken.cooled(90, 100), "nothing cools without the table");
    }

    /** A 0.4.0 file its owner edited: read by the new rules it would leave friendship without cooling and talks. */
    @Test
    void aFileOfOlderRulesIsReadAsTheModsOwn() {
        String own = me.bytefox.hearthvalley.content.ContentLibrary.bundled(FriendshipLevels.FILE);
        FriendshipLevels old = FriendshipLevels.parse("""
                {"levels": [{"id": "stranger", "from": -100}], "milestones": [], "cooling": {"graceDays": 1, "perDay": 9}}""");
        FriendshipLevels now = FriendshipLevels.parse(own);
        assertEquals(now.level(85), old.level(85));
        assertEquals(now.occasionDays(), old.occasionDays());
        assertEquals(now.workDays(), old.workDays());
        assertEquals(now.thanksEvery(), old.thanksEvery());
    }

    @Test
    void aFileWithoutLevelsIsABrokenOne() {
        String none = me.bytefox.hearthvalley.content.ContentLibrary.bundled(FriendshipLevels.FILE).replaceFirst("(?s)\"levels\": \\[.*?\\]", "\"levels\": []");
        assertEquals("neutral", FriendshipLevels.parse(none).level(90).id());
    }
}
