package me.bytefox.hearthvalley.scenarios;

import com.minecolonies.api.colony.permissions.IPermissions;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.api.FeedEntry;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.grief.Grief;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A death hits the dead colonist's family and friends hardest: they grieve for days, longer the closer they were. The
 * mayor can comfort a mourner once a day: the friendship grows and the grief eases sooner.
 */
class GriefScenariosTest {
    private Stage stage;
    private ICitizenData tom;
    private ICitizenData widow;
    private ICitizenData friend;
    private ICitizenData stranger;
    private UUID alex;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Tom Abbott", "Ann Abbott", "Hunter Casey", "Rylee Gray");
        tom = stage.citizens.get(0);
        widow = stage.citizens.get(1);
        friend = stage.citizens.get(2);
        stranger = stage.citizens.get(3);
        alex = stage.player.getUUID();
        when(tom.getPartner()).thenReturn(widow);
        when(widow.getPartner()).thenReturn(tom);
        stage.bonds.nudge(tom, friend, 45);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private void tomDies() {
        stage.afterlife.died(tom, stage.now());
    }

    @Test
    void theFamilyGrievesLongestFriendsForAWhileOthersNot() {
        tomDies();
        assertTrue(stage.grief.grieving(widow));
        assertTrue(stage.grief.grieving(friend));
        assertFalse(stage.grief.grieving(stranger), "the village mourns, but not as their own loss");
        stage.passDays(Grief.FRIEND_DAYS);
        assertFalse(stage.grief.grieving(friend), "a friend's grief eases in a few days");
        assertTrue(stage.grief.grieving(widow));
        stage.passDays(Grief.FAMILY_DAYS - Grief.FRIEND_DAYS);
        assertFalse(stage.grief.grieving(widow));
    }

    @Test
    void onlyTheClosestFriendsGrieveForSomeoneEveryoneLiked() throws Exception {
        stage.close();
        stage = new Stage("Tom Abbott", "Ann Abbott", "F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8");
        tom = stage.citizens.get(0);
        widow = stage.citizens.get(1);
        when(tom.getPartner()).thenReturn(widow);
        when(widow.getPartner()).thenReturn(tom);
        for (int i = 2; i < 10; i++) {
            stage.bonds.nudge(tom, stage.citizens.get(i), 30 + i * 5);
        }
        tomDies();
        assertTrue(stage.grief.grieving(widow), "the family, whatever the count");
        List<String> mourners = stage.citizens.stream().skip(2).filter(stage.grief::grieving).map(ICitizenData::getName).toList();
        assertEquals(List.of("F4", "F5", "F6", "F7", "F8"), mourners, "the " + Grief.CLOSEST_FRIENDS + " closest friends");
    }

    @Test
    void aMournerSpeaksOfTheirLoss() {
        tomDies();
        assertEquals("how.mourning", stage.talk.answer(stage.player, widow, "how").occasion());
        assertEquals(List.of("Tom Abbott"), List.of(stage.talk.answer(stage.player, widow, "how").args()));
    }

    @Test
    void theMayorCanComfortAMournerOnceADay() {
        tomDies();
        assertTrue(stage.talk.options(widow, alex).contains("comfort"));
        assertFalse(stage.talk.options(stranger, alex).contains("comfort"), "only someone who grieves");
        int before = stage.friendship.rapport(widow, alex);
        var comforted = stage.talk.answer(stage.player, widow, "comfort");
        assertEquals("comfort", comforted.occasion());
        assertEquals(List.of("Tom Abbott"), List.of(comforted.args()), "their lines may name the one they lost");
        assertTrue(stage.friendship.rapport(widow, alex) > before + 2, "the friendship grows");
        assertEquals("comfort.again", stage.talk.answer(stage.player, widow, "comfort").occasion(), "once a day");
        assertEquals("", stage.talk.answer(stage.player, stranger, "comfort").occasion(), "nothing to comfort");
        List<FeedEntry> feed = stage.feed.recent(Stage.COLONY, 1);
        assertTrue(feed.stream().anyMatch(entry -> entry.kind().equals("comfort") && entry.citizens().contains(widow.getId())));
    }

    @Test
    void comfortEasesTheGriefSooner() {
        tomDies();
        for (int day = 0; day < 3; day++) {
            stage.talk.answer(stage.player, widow, "comfort");
            stage.passDays(1);
        }
        assertFalse(stage.grief.grieving(widow), "three days of comfort halve six days of grief");
    }

    @Test
    void oneBroughtBackIsNoLongerMourned() {
        tomDies();
        ICitizenData back = stage.newcomer(9, "Tom Abbott");
        stage.events.post(new CitizenCameBack(Stage.COLONY + ":1", Stage.COLONY + ":9", back));
        assertFalse(stage.grief.grieving(widow));
        assertFalse(stage.grief.grieving(friend));
    }

    @Test
    void aStrangerInTheDeadOnesPlaceDoesNotGrieveForThem() {
        stage.grief.mourn(widow, tom, 3);
        stage.afterlife.died(widow, stage.now());
        stage.citizens.remove(widow);
        ICitizenData newcomer = stage.newcomer(widow.getId(), "Rowan Hale");
        stage.sweep();
        assertFalse(stage.grief.grieving(newcomer));
    }

    /** The day's one comfort isn't for a passer-by to spend. */
    @Test
    void onlyTheColonysOwnComfortThem() {
        tomDies();
        for (int rank : List.of(IPermissions.NEUTRAL_RANK_ID, 99)) {
            stage.rank(rank);
            assertFalse(stage.talk.options(widow, alex).contains("comfort"));
            assertEquals("", stage.talk.answer(stage.player, widow, "comfort").occasion());
        }
        stage.rank(IPermissions.FRIEND_RANK_ID);
        assertTrue(stage.talk.options(widow, alex).contains("comfort"));
        stage.rank(99, true, false);
        assertEquals("comfort", stage.talk.answer(stage.player, widow, "comfort").occasion());
    }
}
