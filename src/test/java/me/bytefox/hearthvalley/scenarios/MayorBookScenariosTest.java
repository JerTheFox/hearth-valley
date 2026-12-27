package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.api.FeedEntry;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.book.MayorBook.Contents;
import me.bytefox.hearthvalley.gifts.Taste;
import me.bytefox.hearthvalley.gifts.GiftSet;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The mayor's book: who the player is friends with and how much, and what they have learned of each colonist's tastes. */
class MayorBookScenariosTest {
    private Stage stage;
    private ICitizenData darcy;
    private ICitizenData hunter;
    private UUID alex;
    private MayorBook book;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey", "Rylee Gray");
        darcy = stage.citizens.get(0);
        hunter = stage.citizens.get(1);
        alex = stage.player.getUUID();
        book = stage.book;
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private Contents contents() {
        return book.contents(stage.player);
    }

    /** The colonists have been in the colony for the days a newcomer has to settle in. */
    private void settledIn() {
        stage.loneliness.newDay();
        stage.passDays(me.bytefox.hearthvalley.village.Loneliness.SETTLING_IN);
    }

    private MayorBook.Village village() {
        return contents().villages().get(0);
    }

    @Test
    void theVillageSummaryCountsItsPeople() {
        settledIn();
        stage.friendship.talked(darcy, alex);
        stage.friendship.talked(hunter, alex);
        stage.bonds.nudge(darcy, hunter, -45);
        MayorBook.Village village = village();
        assertEquals("Blackwood", village.colony());
        assertEquals(3, village.grownUps());
        assertEquals(1, village.quarrelCount());
        assertEquals(1, village.lonelyCount());
        assertEquals(List.of(3), village.lonely(), "nobody has talked to Rylee");
        assertEquals(List.of(List.of(1, 2)), village.quarrels());
    }

    @Test
    void theTrendIsTheWayCohesionWentSinceTheDayBegan() {
        stage.friendship.talked(darcy, alex);
        stage.friendship.talked(hunter, alex);
        assertEquals(0, village().trend(), "nothing to compare with yet");
        stage.village.newDay();
        assertEquals(0, village().trend());
        stage.friendship.change(darcy, alex, -60);
        assertEquals(-1, village().trend(), "a grudge");
    }

    /** The kinds of the page's needs with whom each is about, as the page has them. */
    private List<String> needed() {
        return village().needed().stream().filter(need -> !need.hidden()).map(MayorBook.Needed::id).toList();
    }

    @Test
    void whoNeedsTheMayorMostPressingFirst() {
        ICitizenData rylee = stage.citizens.get(2);
        stage.newcomer(4, "Mia Kerr");
        settledIn();
        stage.friendship.talked(darcy, alex);
        stage.friendship.talked(hunter, alex);
        stage.friendship.talked(rylee, alex);
        stage.bonds.nudge(darcy, hunter, -45);
        when(rylee.getHomeBuilding()).thenReturn(null);
        when(darcy.getCitizenDiseaseHandler().isSick()).thenReturn(true);
        assertEquals(List.of("sick_no_healer|citizen:1", "homeless|citizen:3", "neighbor_quarrel|pair:1,2", "neighbor_lonely|citizen:4"), needed());
        assertTrue(contents().friends().stream().filter(friend -> friend.citizenId() == 1).findFirst().orElseThrow().sick());
    }

    @Test
    void everyNeedCarriesItsWordsAndWhoSaysThem() {
        when(hunter.getHomeBuilding()).thenReturn(null);
        stage.bonds.nudge(darcy, hunter, -45);
        List<MayorBook.Needed> needed = village().needed();
        assertEquals(2, needed.get(0).speaker(), "the homeless speak for themselves");
        assertTrue(needed.get(0).line().startsWith("alert.homeless."), needed.get(0).line());
        assertEquals(3, needed.get(1).speaker(), "Rylee speaks of the two at odds");
        assertTrue(needed.get(1).line().startsWith("alert.neighbor_quarrel."), needed.get(1).line());
    }

    @Test
    void whatThePlayerHidesIsNotInTheBookForADay() {
        when(hunter.getHomeBuilding()).thenReturn(null);
        List<String> ids = needed();
        assertEquals(1, ids.size());
        assertEquals(1, stage.needs.aside(stage.player, stage.colony, ids));
        assertEquals(List.of(), needed());
        stage.passDays(1);
        assertEquals(ids, needed());
    }

    /** A colonist in the world at this place, and the ones that aren't. */
    private void at(ICitizenData citizen, double x, double z) {
        var body = mock(com.minecolonies.api.entity.citizen.AbstractEntityCitizen.class);
        var world = stage.player.level();
        when(body.isAlive()).thenReturn(true);
        when(body.getX()).thenReturn(x);
        when(body.getZ()).thenReturn(z);
        when(body.blockPosition()).thenReturn(net.minecraft.core.BlockPos.containing(x, 64, z));
        when(body.level()).thenReturn(world);
        when(citizen.getEntity()).thenReturn(java.util.Optional.of(body));
    }

    private MayorBook.Friend friend(ICitizenData citizen) {
        return contents().friends().stream().filter(friend -> friend.citizenId() == citizen.getId()).findFirst().orElseThrow();
    }

    private com.minecolonies.api.colony.buildings.IBuilding building(String key, int from, int to, boolean loaded) {
        var building = mock(com.minecolonies.api.colony.buildings.IBuilding.class, org.mockito.Mockito.RETURNS_DEEP_STUBS);
        var pos = new net.minecraft.core.BlockPos(from, 64, from);
        when(building.isBuilt()).thenReturn(true);
        when(building.getPosition()).thenReturn(pos);
        when(building.getCorners()).thenReturn(new net.minecraft.util.Tuple<>(pos, new net.minecraft.core.BlockPos(to, 70, to)));
        when(building.isInBuilding(org.mockito.ArgumentMatchers.any())).thenAnswer(call -> {
            net.minecraft.core.BlockPos at = call.getArgument(0);
            return at.getX() >= from && at.getX() <= to && at.getZ() >= from && at.getZ() <= to;
        });
        when(building.getBuildingType().getTranslationKey()).thenReturn("com.minecolonies.building." + key);
        when(stage.colony.getWorld().isLoaded(pos)).thenReturn(loaded);
        return building;
    }

    @Test
    void whereSomeoneIsNamesTheSmallestBuildingHowFarAndWhichWay() {
        var yard = building("townhall", 20, 60, true);
        var stall = building("cook", 30, 40, true);
        var faraway = building("farmer", 200, 240, false);
        var buildings = java.util.Map.of(yard.getPosition(), yard, stall.getPosition(), stall, faraway.getPosition(), faraway);
        when(stage.colony.getServerBuildingManager().getBuildings()).thenReturn(buildings);
        at(darcy, 30, 40);
        at(hunter, 0, -12);
        assertEquals(new MayorBook.Place("com.minecolonies.building.cook", 50, 3), friend(darcy).place());
        assertEquals(new MayorBook.Place("", 12, 0), friend(hunter).place(), "outdoors, to the north");
        assertEquals(null, friend(stage.citizens.get(2)).place(), "not in the world now");
        org.mockito.Mockito.verify(faraway, org.mockito.Mockito.never()).getCorners();
    }

    @Test
    void aColonistsPageSaysWhetherPraiseAndGiftsCountNow() {
        assertEquals("", page("Darcy Abbott").praise());
        stage.occasions.happened(darcy, me.bytefox.hearthvalley.friendship.Occasions.LEVEL);
        assertEquals("level", page("Darcy Abbott").praise());
        assertEquals(0, page("Darcy Abbott").praiseIn());
        stage.friendship.thanked(darcy, alex);
        assertEquals(7, page("Darcy Abbott").praiseIn());
        assertEquals(0, page("Darcy Abbott").giftIn());
        stage.gifts.gave(darcy, alex, Map.of(one(darcy, Taste.LOVE), 1));
        assertEquals(1, page("Darcy Abbott").giftIn(), "one a day");
    }

    @Test
    void aCloseKnitColonyWorksBetterAndTheTopStepTakesTheResearch() {
        // Close to everyone, friends among themselves, a month of talks.
        stage.citizens.forEach(citizen -> stage.friendship.change(citizen, alex, 95));
        stage.bonds.nudge(darcy, hunter, 45);
        stage.bonds.nudge(hunter, stage.citizens.get(2), 45);
        for (int day = 0; day < 28; day++) {
            stage.citizens.forEach(citizen -> stage.friendship.talked(citizen, alex));
            stage.passDays(1);
        }
        stage.cohesion.requests(colony -> new me.bytefox.hearthvalley.village.CohesionTable.Outcomes(5, 0, 0, 5));
        MayorBook.Village close = village();
        assertEquals(0.05, close.effect().walk(), 1e-9, "close-knit: " + close.cohesion());
        assertEquals(close.effect(), close.steps().good());
        assertEquals(false, close.steps().open(), "the top step waits for the research");
        stage.research.set(stage.colony, me.bytefox.hearthvalley.research.Research.STRONG_COMMUNITY, 1);
        MayorBook.Village strong = village();
        assertEquals(0.07, strong.effect().walk(), 1e-9, "the top step: " + strong.cohesion());
        assertEquals(true, strong.steps().open());
        assertEquals(strong.effect(), strong.steps().top());
    }

    @Test
    void aUsualColonyWorksAsUsual() {
        settledIn();
        stage.citizens.forEach(citizen -> stage.friendship.talked(citizen, alex));
        assertTrue(village().effect().none());
    }

    @Test
    void todaysImportantNewsIsOnTopAndYesterdaysKeepsTheImportant() {
        ICitizenData rylee = stage.citizens.get(2);
        stage.feed.add(Stage.COLONY, "bond.friends", List.of(darcy, hunter), List.of());
        stage.passDays(1);
        stage.feed.add(Stage.COLONY, "bond.friends", List.of(darcy, rylee), List.of());
        stage.feed.add(Stage.COLONY, "bond.odds", List.of(hunter, rylee), List.of());
        stage.feed.add(Stage.COLONY, "milestone.friend", List.of(hunter), List.of("Alex"));
        MayorBook.Village village = village();
        assertEquals(List.of("bond.friends"), village.yesterday().stream().map(FeedEntry::kind).toList());
        assertEquals(List.of("bond.odds", "bond.friends", "milestone.friend"), village.today().stream().map(FeedEntry::kind).toList(),
                "a quarrel is important and goes on top; the rest as it came");
    }

    @Test
    void friendsComeClosestFirstWithTheirHearts() {
        stage.friendship.change(hunter, alex, 45);
        stage.friendship.change(darcy, alex, 12);
        List<MayorBook.Friend> friends = contents().friends();
        assertEquals(List.of("Hunter Casey", "Darcy Abbott", "Rylee Gray"), friends.stream().map(MayorBook.Friend::name).toList());
        assertEquals(4, friends.get(0).halfHearts());
        assertEquals("Blackwood", friends.get(0).colony());
    }

    /** One of the colonist's set of this taste, as a gift. */
    private ItemStack one(ICitizenData citizen, Taste taste) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(stage.gifts.set(citizen).of(taste).get(0))));
    }

    private MayorBook.Known page(String name) {
        return contents().album().stream().filter(known -> known.name().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void theAlbumHasAPageForEachColonistWithTheirWholeSet() {
        List<MayorBook.Known> album = contents().album();
        assertEquals(List.of("Darcy Abbott", "Hunter Casey", "Rylee Gray"), album.stream().map(MayorBook.Known::name).toList());
        assertEquals(24, album.get(0).size());
        assertEquals(0, album.get(0).known(), "nothing known yet: all question marks");
        assertEquals(List.of(3, 5, 9, 5, 2), album.get(0).tastes().stream().map(List::size).toList(), "by taste");
    }

    @Test
    void whatThePlayerLearnsShowsUnderItsTaste() {
        ItemStack loved = one(darcy, Taste.LOVE);
        stage.gifts.gave(darcy, alex, Map.of(loved, 1));
        stage.gifts.tellLike(hunter, alex);
        String id = BuiltInRegistries.ITEM.getKey(loved.getItem()).toString();
        assertTrue(page("Darcy Abbott").tastes().get(Taste.LOVE.ordinal()).contains(id));
        assertEquals(1, page("Darcy Abbott").known());
        assertEquals(1, page("Hunter Casey").known());
    }

    @Test
    void aMissIsNotInTheAlbum() {
        stage.gifts.gave(darcy, alex, Map.of(new ItemStack(Items.COMMAND_BLOCK), 1));
        assertEquals(0, page("Darcy Abbott").known());
    }

    @Test
    void theAlbumShowsHowMuchThereIsStillToLearn() {
        int before = contents().albumPercent();
        stage.gifts.tellLike(hunter, alex);
        int after = contents().albumPercent();
        assertEquals(0, before);
        assertTrue(after > 0 && after < 100, "album " + after + "%");
    }

    @Test
    void afterAJobChangeTheirOwnHalfStaysKnown() {
        stage.job(darcy, "miner");
        GiftSet before = stage.gifts.set(darcy);
        before.all().forEach(id -> stage.gifts.gave(darcy, alex,
                Map.of(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id))), 1)));
        assertEquals(24, page("Darcy Abbott").known());
        stage.job(darcy, "farmer");
        int known = page("Darcy Abbott").known();
        assertTrue(known >= 12 && known < 24, "their own half stays, the job's half is new: " + known);
        assertTrue(contents().albumPercent() <= 100);
    }

    @Test
    void aFriendSaysWhenYouLastTalkedAndWhatNeedsYou() {
        stage.talk.answer(stage.player, darcy, "how");
        stage.passDays(3);
        MayorBook.Friend friend = contents().friends().stream().filter(f -> f.name().equals("Darcy Abbott")).findFirst().orElseThrow();
        assertEquals(3, friend.days());
        MayorBook.Friend hunterNow = contents().friends().stream().filter(f -> f.name().equals("Hunter Casey")).findFirst().orElseThrow();
        assertEquals(-1, hunterNow.days(), "never talked");
        stage.bonds.nudge(darcy, hunter, -45);
        assertEquals("odds", contents().friends().stream().filter(f -> f.name().equals("Darcy Abbott")).findFirst().orElseThrow().status());
    }

    @Test
    void aFriendshipGrownALevelStandsOutUntilSeen() {
        stage.friendship.change(darcy, alex, 25);
        assertTrue(contents().friends().stream().filter(f -> f.name().equals("Darcy Abbott")).findFirst().orElseThrow().newLevel());
        stage.news.seen(darcy, alex, me.bytefox.hearthvalley.book.BookNews.LEVEL);
        assertFalse(contents().friends().stream().filter(f -> f.name().equals("Darcy Abbott")).findFirst().orElseThrow().newLevel());
    }

    @Test
    void aColonistsPageHasTheirFriendsTheWeeksGiftsAndWhatsNew() {
        stage.bonds.nudge(darcy, hunter, 45);
        stage.bonds.nudge(hunter, stage.citizens.get(2), 45);
        ItemStack loved = one(darcy, Taste.LOVE);
        stage.gifts.gave(darcy, alex, Map.of(loved, 1));
        MayorBook.Known known = page("Darcy Abbott");
        assertEquals(List.of(2), known.friends());
        assertEquals(1, known.giftsThisWeek());
        assertEquals(List.of(BuiltInRegistries.ITEM.getKey(loved.getItem()).toString()), known.newTastes());
    }

    @Test
    void aColonyThePlayerHasNoPlaceInIsNotInTheBook() {
        stage.rank(99);
        assertTrue(contents().friends().isEmpty());
    }
}
