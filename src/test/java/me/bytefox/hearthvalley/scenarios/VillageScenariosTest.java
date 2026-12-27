package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.List;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.api.FeedEntry;
import me.bytefox.hearthvalley.village.Cohesion;
import me.bytefox.hearthvalley.village.CohesionTable.Outcomes;
import me.bytefox.hearthvalley.village.Loneliness;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Who is lonely in the colony, and how close-knit it is: friendships, quarrels, lonely people, grudges against the mayor. */
class VillageScenariosTest {
    private Stage stage;
    private ICitizenData darcy;
    private ICitizenData hunter;
    private ICitizenData rylee;
    private ICitizenData mia;
    private Loneliness loneliness;
    private Cohesion cohesion;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey", "Rylee Gray", "Mia Kerr");
        darcy = stage.citizens.get(0);
        hunter = stage.citizens.get(1);
        rylee = stage.citizens.get(2);
        mia = stage.citizens.get(3);
        loneliness = stage.loneliness;
        cohesion = stage.cohesion;
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private void talkToAll() {
        stage.citizens.forEach(citizen -> stage.friendship.talked(citizen, stage.player.getUUID()));
    }

    @Test
    void someoneNobodyTalksToAndWithoutAFriendIsLonely() {
        assertTrue(!loneliness.isLonely(darcy), "a newcomer has a few days to settle in");
        stage.passDays(Loneliness.SETTLING_IN);
        assertTrue(loneliness.isLonely(darcy), "nobody has talked to them since they came");
        stage.friendship.talked(darcy, stage.player.getUUID());
        assertTrue(!loneliness.isLonely(darcy), "the mayor has just talked to them");
        stage.passDays(Loneliness.DAYS + 1);
        assertTrue(loneliness.isLonely(darcy), "the mayor hasn't been round for days");
        stage.bonds.nudge(darcy, hunter, 15);
        assertTrue(!loneliness.isLonely(darcy), "a neighbour they like is enough");
    }

    /** Another world in the same game: whoever is lonely there already isn't news on its first day. */
    @Test
    void whoIsLonelyInTheNextWorldIsNoNews() {
        loneliness.newDay();
        stage.passDays(Loneliness.SETTLING_IN);
        loneliness.clear();
        loneliness.newDay();
        assertTrue(stage.feed.recent(Stage.COLONY, 100).stream().noneMatch(entry -> entry.kind().equals("lonely")));
    }

    @Test
    void lonelinessIsNewsAtMostOnceInTwoWeeksForTheSameColonist() {
        loneliness.newDay();
        stage.passDays(Loneliness.SETTLING_IN);
        loneliness.newDay();
        assertEquals(1, stage.feed.recent(Stage.COLONY, 100).stream()
                .filter(entry -> entry.kind().equals("lonely") && entry.citizens().contains(darcy.getId())).count(), "lonely: news");
        stage.friendship.talked(darcy, stage.player.getUUID());
        loneliness.newDay();
        stage.passDays(Loneliness.DAYS + 1);
        loneliness.newDay();
        long darcys = stage.feed.recent(Stage.COLONY, 100).stream()
                .filter(entry -> entry.kind().equals("lonely") && entry.citizens().contains(darcy.getId())).count();
        assertEquals(1, darcys, "lonely again a week later is old news");
    }

    @Test
    void anOrdinaryColonyGetsAlong() {
        talkToAll();
        assertEquals("calm", cohesion.score(stage.colony).band(), "no friends yet, no quarrels: getting along");
    }

    @Test
    void aMayorTheColonyLikesHoldsItTogether() {
        talkToAll();
        int plain = cohesion.score(stage.colony).value();
        stage.citizens.forEach(citizen -> stage.friendship.change(citizen, stage.player.getUUID(), 90));
        assertTrue(cohesion.score(stage.colony).value() >= plain + 19, "best friends with all, 20 less what the first talk brought: " + cohesion.score(stage.colony));
    }

    @Test
    void aGrudgeCountsFromMinusTwenty() {
        stage.friendship.change(rylee, stage.player.getUUID(), -19);
        assertEquals(0, cohesion.score(stage.colony).grudges());
        stage.friendship.change(rylee, stage.player.getUUID(), -1);
        assertEquals(1, cohesion.score(stage.colony).grudges());
        assertEquals(30, cohesion.score(stage.colony).value(), "one in four: the whole weight");
    }

    /** The colonists have lived in the colony past a newcomer's days. */
    private void settledIn() {
        loneliness.newDay();
        stage.passDays(Loneliness.SETTLING_IN);
    }

    @Test
    void aColonyNoMayorVisitsStaysWhereItIs() {
        int before = cohesion.score(stage.colony).value();
        for (int day = 0; day < 90; day++) {
            stage.passDays(1);
            loneliness.newDay();
        }
        assertEquals(before, cohesion.score(stage.colony).value(), "nobody is punished for not coming round");
        assertEquals(4, cohesion.score(stage.colony).lonely(), "they are lonely all the same");
    }

    @Test
    void whatIsDoneForThemCountsAndLettingThemDownDoesToo() {
        int before = cohesion.score(stage.colony).value();
        cohesion.requests(colony -> new Outcomes(2, 0, 0, 2));
        assertEquals(before + 6, cohesion.score(stage.colony).value());
        cohesion.requests(colony -> new Outcomes(2, 0, 3, 5));
        assertEquals(before + 1, cohesion.score(stage.colony).value());
    }

    @Test
    void theClosestTwentyMakeTheWarmthWhateverTheSize() {
        for (int id = 5; id <= 60; id++) {
            stage.newcomer(id, "Newcomer " + id);
        }
        stage.citizens.stream().limit(20).forEach(citizen -> stage.friendship.change(citizen, stage.player.getUUID(), 60));
        assertEquals(60, cohesion.score(stage.colony).fondness());
        assertEquals(65, cohesion.score(stage.colony).value());
    }

    @Test
    void theMayorsTalksCountTogetherAndAGuestsDont() {
        java.util.UUID officer = java.util.UUID.randomUUID();
        java.util.UUID guest = java.util.UUID.randomUUID();
        stage.member(officer, com.minecolonies.api.colony.permissions.IPermissions.OFFICER_RANK_ID);
        stage.member(guest, com.minecolonies.api.colony.permissions.IPermissions.FRIEND_RANK_ID);
        stage.friendship.talked(darcy, guest);
        assertEquals(0, cohesion.score(stage.colony).talks());
        stage.friendship.talked(darcy, officer);
        stage.friendship.talked(darcy, stage.player.getUUID());
        stage.friendship.talked(hunter, stage.player.getUUID());
        assertEquals(2, cohesion.score(stage.colony).talks(), "two people, whoever talked with them");
    }

    @Test
    void oneMayorsGrudgeIsWeighedWithTheOthersFriendship() {
        settledIn();
        java.util.UUID officer = java.util.UUID.randomUUID();
        stage.member(officer, com.minecolonies.api.colony.permissions.IPermissions.OFFICER_RANK_ID);
        stage.presence.seen(officer);
        stage.citizens.forEach(citizen -> {
            stage.friendship.change(citizen, stage.player.getUUID(), 60);
            stage.friendship.change(citizen, officer, -40);
        });
        assertEquals(0, cohesion.score(stage.colony).grudges(), "the owner's friendship outweighs the officer's quarrel");
        assertEquals(0.045, stage.life.colonist(darcy, me.bytefox.hearthvalley.bonus.Effect.NONE).walk(), 1e-9,
                "the owner's friendship counts; the officer's quarrel alone doesn't take it away");
    }

    @Test
    void aMayorLongGoneIsntCounted() {
        settledIn();
        java.util.UUID officer = java.util.UUID.randomUUID();
        stage.member(officer, com.minecolonies.api.colony.permissions.IPermissions.OFFICER_RANK_ID);
        stage.presence.seen(officer);
        stage.citizens.forEach(citizen -> stage.friendship.change(citizen, officer, -60));
        stage.passDays(1);
        assertEquals(4, cohesion.score(stage.colony).grudges(), "an officer still playing");
        stage.passDays(Cohesion.ACTIVE_DAYS);
        assertEquals(0, cohesion.score(stage.colony).grudges(), "gone for two weeks: their grudge no longer weighs");
        stage.citizens.forEach(citizen -> stage.friendship.change(citizen, stage.player.getUUID(), 85));
        assertEquals(0.06, stage.life.colonist(darcy, me.bytefox.hearthvalley.bonus.Effect.NONE).walk(), 1e-9, "the owner's alone");
    }

    @Test
    void whenNoMayorPlaysTheColonyWaitsAsItWas() {
        settledIn();
        talkToAll();
        stage.citizens.forEach(citizen -> stage.friendship.change(citizen, stage.player.getUUID(), 85));
        int before = cohesion.score(stage.colony).value();
        stage.offline = true;
        stage.passDays(30);
        assertEquals(before, cohesion.score(stage.colony).value(), "the only mayor is on holiday");
    }

    @Test
    void aColonyTheModMeetsAlreadyGrownGetsAWeekToBeVisited() {
        loneliness.newDay();
        stage.passDays(Loneliness.DAYS + 1);
        assertTrue(!loneliness.isLonely(darcy), "those who were there before the mod came get two weeks");
        ICitizenData newcomer = stage.newcomer(9, "Zoe Abbott");
        loneliness.newDay();
        stage.passDays(Loneliness.DAYS);
        assertTrue(loneliness.isLonely(newcomer), "a newcomer since then has the usual week");
        stage.passDays(Loneliness.SETTLING_IN - Loneliness.DAYS);
        assertTrue(loneliness.isLonely(darcy), "two weeks on, nobody has dropped in");
    }

    @Test
    void childrenArentCounted() {
        when(rylee.isChild()).thenReturn(true);
        assertTrue(!loneliness.isLonely(rylee));
    }

    @Test
    void becomingLonelyIsNewsOnce() {
        talkToAll();
        loneliness.newDay();
        stage.passDays(Loneliness.SETTLING_IN + 1);
        loneliness.newDay();
        loneliness.newDay();
        List<FeedEntry> feed = stage.feed.recent(Stage.COLONY, 100);
        assertEquals(Loneliness.NEWS_A_DAY, feed.stream().filter(entry -> entry.kind().equals("lonely")).count(), "of the four, once");
        for (int day = 0; day < 5; day++) {
            stage.passDays(1);
            loneliness.newDay();
        }
        assertEquals(Loneliness.NEWS_A_DAY, stage.feed.recent(Stage.COLONY, 100).stream()
                .filter(entry -> entry.kind().equals("lonely")).count(), "the fourth isn't put off till tomorrow");
    }

    @Test
    void theNewsIsOfThoseAloneTheLongest() {
        ICitizenData zoe = stage.newcomer(9, "Zoe Abbott");
        loneliness.newDay();
        talkToAll();
        // Zoe was visited last: of the five who become lonely one after another's visit, she is the least alone.
        stage.passDays(1);
        stage.friendship.talked(zoe, stage.player.getUUID());
        stage.friendship.talked(mia, stage.player.getUUID());
        stage.passDays(Loneliness.SETTLING_IN + 2);
        loneliness.newDay();
        List<Integer> told = stage.feed.recent(Stage.COLONY, 100).stream().filter(entry -> entry.kind().equals("lonely"))
                .flatMap(entry -> entry.citizens().stream()).sorted().toList();
        assertEquals(List.of(darcy.getId(), hunter.getId(), rylee.getId()), told);
    }

    @Test
    void aColonyOfFriendsHoldsTogether() {
        talkToAll();
        int alone = cohesion.score(stage.colony).value();
        stage.bonds.nudge(darcy, hunter, 45);
        stage.bonds.nudge(rylee, mia, 45);
        assertTrue(cohesion.score(stage.colony).value() > alone, "friendships pull it up");
    }

    @Test
    void quarrelsAndLonelinessAreStoriesNotPenalties() {
        settledIn();
        int calm = cohesion.score(stage.colony).value();
        stage.bonds.nudge(darcy, hunter, -45);
        Cohesion.Score score = cohesion.score(stage.colony);
        assertEquals(1, score.quarrels());
        assertEquals(4, score.lonely());
        assertEquals(calm, score.value());
    }

    @Test
    void anAbsentMayorsVisitGrowsOldWhileAnotherPlays() {
        settledIn();
        java.util.UUID officer = java.util.UUID.randomUUID();
        stage.member(officer, com.minecolonies.api.colony.permissions.IPermissions.OFFICER_RANK_ID);
        stage.presence.seen(officer);
        stage.citizens.forEach(citizen -> stage.friendship.change(citizen, officer, 50));
        long visited = stage.day();
        // The officer leaves; the owner plays on and visits nobody.
        stage.passDays(21);
        assertTrue(loneliness.isLonely(darcy), "nobody has been round for three weeks");
        assertEquals(visited, stage.friendship.lastContact(darcy), "the day of the visit stays what it was");
        assertEquals(50, stage.friendship.rapport(darcy, officer), "their friendship waits for the officer all the same");
    }
}
