package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.buildings.IBuilding;
import me.bytefox.hearthvalley.api.FeedEntry;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.ColonistBondTurned;
import me.bytefox.hearthvalley.bonds.BondsData;
import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.bonds.Drift;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Colonists get along or fall out by themselves, from working and living together. */
class ColonistBondsScenariosTest {
    private Stage stage;
    private ICitizenData darcy;
    private ICitizenData hunter;
    private ICitizenData rylee;
    private double chemistry = 0.8;
    private ColonistBonds bonds;
    private final List<ColonistBondTurned> turned = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey", "Rylee Gray");
        darcy = stage.citizens.get(0);
        hunter = stage.citizens.get(1);
        rylee = stage.citizens.get(2);
        for (ICitizenData citizen : stage.citizens) {
            stage.personalities.setArchetype(citizen, "optimist");
        }
        bonds = new ColonistBonds(stage.personalities, stage.feed, stage.events, stage.afterlife, pair -> chemistry, stage.research);
        bonds.attach(new BondsData());
        stage.events.on(ColonistBondTurned.class, turned::add);
        // Every day moves them: the chance of a quiet day is the drift's own business (DriftTest).
        stage.dice(0);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private void days(int count) {
        for (int i = 0; i < count; i++) {
            stage.passDays(1);
            bonds.newDay();
        }
    }

    private void workTogether(ICitizenData... citizens) {
        IBuilding hut = mock(IBuilding.class);
        for (ICitizenData citizen : citizens) {
            when(citizen.getWorkBuilding()).thenReturn(hut);
        }
    }

    /** The colonist lives in a house of their own, this far along the street. */
    private void livesAt(ICitizenData citizen, int x) {
        IBuilding house = mock(IBuilding.class);
        when(house.getPosition()).thenReturn(new BlockPos(x, 64, 0));
        when(citizen.getHomeBuilding()).thenReturn(house);
    }

    @Test
    void neighboursOnTheStreetGetAcquaintedSlowly() {
        livesAt(darcy, 0);
        livesAt(hunter, 12);
        livesAt(rylee, 200);
        days(10);
        int street = bonds.rapport(darcy, hunter);
        assertTrue(street > 0 && street <= 10, "a step a day at most, slower than under one roof: " + street);
        assertEquals(0, bonds.rapport(darcy, rylee), "a house far off isn't the street");
    }

    @Test
    void onlyTheTwoNearestHousesAreTheStreet() {
        ICitizenData mia = stage.newcomer(4, "Mia Kerr");
        stage.personalities.setArchetype(mia, "optimist");
        livesAt(darcy, 0);
        livesAt(hunter, 10);
        livesAt(rylee, 20);
        livesAt(mia, 25);
        days(5);
        assertTrue(bonds.rapport(darcy, rylee) > 0, "the second nearest");
        assertEquals(0, bonds.rapport(darcy, mia), "a third house on: the street stops, however dense the village");
    }

    @Test
    void coworkersWhoClickGrowCloserDayByDay() {
        workTogether(darcy, hunter);
        days(5);
        assertEquals(15, bonds.rapport(darcy, hunter), "a pair that clicks this well, three a day");
        assertEquals(bonds.rapport(darcy, hunter), bonds.rapport(hunter, darcy), "the same both ways");
        assertEquals(0, bonds.rapport(darcy, rylee), "someone they never meet stays a stranger");
    }

    @Test
    void colonistsDriftOnlyOnDaysAMayorPlays() {
        workTogether(darcy, hunter);
        bonds.newDay(colony -> false);
        assertEquals(0, bonds.rapport(darcy, hunter), "a colony nobody plays stands still");
    }

    @Test
    void getTogethersBringColonistsCloserFaster() {
        workTogether(darcy, hunter);
        stage.research.set(stage.colony, me.bytefox.hearthvalley.research.Research.GET_TOGETHERS, 1);
        days(5);
        assertEquals(20, bonds.rapport(darcy, hunter), "a step more now and then: here every day, the dice say so");
    }

    @Test
    void someCoworkersJustDontGetOn() {
        chemistry = -0.9;
        workTogether(darcy, hunter);
        days(5);
        assertEquals(-5, bonds.rapport(darcy, hunter));
    }

    @Test
    void becomingFriendsIsNewsOnce() {
        workTogether(darcy, hunter);
        days(Drift.FRIENDS + 5);
        assertEquals(1, turned.size());
        assertTrue(turned.get(0).friends());
        List<FeedEntry> feed = stage.feed.recent(Stage.COLONY, 1000);
        assertEquals(List.of("bond.friends"), feed.stream().map(FeedEntry::kind).toList());
        assertEquals(List.of("Darcy Abbott", "Hunter Casey"), feed.get(0).names());
    }

    @Test
    void fallingOutIsNewsToo() {
        chemistry = -0.9;
        workTogether(darcy, hunter);
        days(Drift.FRIENDS + 5);
        assertEquals(List.of("bond.odds"), stage.feed.recent(Stage.COLONY, 1000).stream().map(FeedEntry::kind).toList());
    }

    @Test
    void childrenDontDrift() {
        when(rylee.isChild()).thenReturn(true);
        workTogether(darcy, rylee);
        days(5);
        assertEquals(0, bonds.rapport(darcy, rylee));
    }

    @Test
    void aColonistBroughtBackKeepsTheirBonds() {
        bonds.nudge(darcy, hunter, 30);
        ICitizenData back = stage.newcomer(9, "Darcy Abbott");
        stage.events.post(new CitizenCameBack(Stage.COLONY + ":1", Stage.COLONY + ":9", back));
        assertEquals(30, bonds.rapport(back, hunter));
    }

    @Test
    void theirFriendsAndFoesByRapport() {
        bonds.nudge(darcy, hunter, 45);
        bonds.nudge(darcy, rylee, -50);
        assertEquals(java.util.Map.of(hunter.getId(), 45, rylee.getId(), -50), bonds.relationsOf(darcy));
    }
}
