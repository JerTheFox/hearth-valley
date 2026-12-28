package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.colonyEvents.descriptions.IBuildingEventDescription;
import com.minecolonies.api.colony.colonyEvents.IColonyRaidEvent;
import com.minecolonies.api.colony.colonyEvents.descriptions.ICitizenEventDescription;
import com.minecolonies.api.colony.colonyEvents.descriptions.IColonyEventDescription;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenAddedModEvent.CitizenAddedSource;
import me.bytefox.hearthvalley.api.FeedEntry;
import me.bytefox.hearthvalley.api.event.FeedEntryAdded;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.feed.Feed;
import me.bytefox.hearthvalley.feed.FeedData;
import me.bytefox.hearthvalley.mood.ColonyWatch;
import me.bytefox.hearthvalley.mood.Mood;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** What MineColonies tells of a colony goes into its news once: deaths one by one, the rest of a day in one line. */
class ColonyNewsScenariosTest {
    private static final String BAKERY = "com.minecolonies.building.bakery";
    private static final BlockPos HUT = new BlockPos(10, 64, 10);
    private static final BlockPos ROAD = new BlockPos(20, 64, 20);

    private Stage stage;
    private ColonyWatch watch;
    private final List<IColonyEventDescription> log = new ArrayList<>();
    private final List<FeedEntryAdded> added = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey", "Rylee Gray");
        watch = watch();
        stage.raid(false);
        when(stage.colony.getOverallHappiness()).thenReturn(7.0);
        when(stage.colony.getEventDescriptionManager().getEventDescriptions()).thenAnswer(invocation -> List.copyOf(log));
        when(stage.colony.getServerBuildingManager().getBuilding(any())).thenAnswer(invocation -> HUT.equals(invocation.getArgument(0))
                ? mock(com.minecolonies.api.colony.buildings.IBuilding.class) : null);
        stage.events.on(FeedEntryAdded.class, added::add);
        watch.check(stage.colony);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private ColonyWatch watch() {
        return new ColonyWatch(stage.moods, stage::now, stage.grief::mourners, stage.feed);
    }

    private static IColonyEventDescription citizen(String type, String name) {
        ICitizenEventDescription entry = mock(ICitizenEventDescription.class);
        when(entry.getEventTypeId()).thenReturn(ResourceLocation.fromNamespaceAndPath("minecolonies", type));
        when(entry.getCitizenName()).thenReturn(name);
        return entry;
    }

    /** No two entries about buildings are the same: MineColonies builds a level once. */
    private int levels;

    private IColonyEventDescription building(String type, BlockPos at) {
        IBuildingEventDescription entry = mock(IBuildingEventDescription.class);
        when(entry.getEventTypeId()).thenReturn(ResourceLocation.fromNamespaceAndPath("minecolonies", type));
        when(entry.getBuildingName()).thenReturn(BAKERY);
        when(entry.getEventPos()).thenReturn(at);
        int level = ++levels;
        when(entry.getLevel()).thenReturn(level);
        return entry;
    }

    private ICitizenData child(int id, String name) throws Exception {
        ICitizenData child = stage.newcomer(id, name);
        when(child.isChild()).thenReturn(true);
        return child;
    }

    private void happens(IColonyEventDescription entry) {
        log.add(entry);
        watch.check(stage.colony);
        watch.check(stage.colony);
    }

    private void raid(boolean on) {
        stage.raid(on);
        watch.check(stage.colony);
        watch.check(stage.colony);
    }

    /** Today's news as {@code kind names}, in the order they came. */
    private List<String> news() {
        return stage.feed.recent(Stage.COLONY, 1).stream().map(entry -> entry.kind() + " " + String.join(", ", entry.names())).toList();
    }

    @Test
    void everyDeathIsALineOfItsOwn() {
        happens(citizen("citizen_died", "Old Tom"));
        happens(citizen("citizen_died", "Old Ann"));
        assertEquals(List.of("death Old Tom", "death Old Ann"), news());
        assertEquals(2, added.size());
        assertEquals(List.of(), stage.feed.recent(Stage.COLONY, 1).getFirst().citizens(), "their number goes to a stranger");
    }

    @Test
    void aBirthNamesTheChildAndSeveralAreCounted() throws Exception {
        ICitizenData child = child(7, "Little Kim");
        happens(citizen("citizen_born", "Little Kim"));
        assertEquals(List.of("birth Little Kim"), news());
        assertEquals(List.of(child.getId()), stage.feed.recent(Stage.COLONY, 1).getFirst().citizens(), "the name leads to their page");
        happens(citizen("citizen_born", "Little Lee"));
        assertEquals(List.of("birth.many 2"), news());
        happens(citizen("citizen_born", "Little Ray"));
        assertEquals(List.of("birth.many 3"), news());
        assertEquals(1, added.size(), "the rest join it silently");
    }

    @Test
    void aNewDayBeginsANewLine() {
        happens(citizen("citizen_born", "Little Kim"));
        stage.nextDay();
        happens(citizen("citizen_born", "Little Lee"));
        assertEquals(List.of("birth Little Lee"), news());
    }

    @ParameterizedTest
    @ValueSource(strings = {"building_built", "building_upgraded"})
    void buildingsAreNamedByTheirKeyAndCounted(String type) {
        happens(building(type, HUT));
        assertEquals(List.of(type + " " + BAKERY), news(), "each player reads it in their own language");
        happens(building(type, HUT));
        assertEquals(List.of(type + ".many 2"), news());
    }

    /** MineColonies logs a decoration, a field and every node of a mine as built too. */
    @Test
    void aRoadIsntABuilding() {
        happens(building("building_built", ROAD));
        assertEquals(List.of(), news());
    }

    @ParameterizedTest
    @ValueSource(strings = {"building_built", "building_upgraded"})
    void onlyBuildingsMakeTheVillageProud(String type) {
        for (int i = 0; i < 4; i++) {
            happens(building(type, ROAD));
        }
        assertEquals(Mood.CALM, stage.moods.leading(stage.colony).mood(), "roads and decorations");
        for (int i = 0; i < 4; i++) {
            happens(building(type, HUT));
        }
        assertEquals(Mood.PRIDE, stage.moods.leading(stage.colony).mood());
    }

    @ParameterizedTest
    @EnumSource(value = CitizenAddedSource.class, names = {"INITIAL", "HIRED", "COMMANDS"})
    void whoeverComesToLiveHereIsNews(CitizenAddedSource source) {
        watch.arrived(stage.newcomer(7, "Kim Lee"), source);
        // MineColonies logs the settlers, not those hired at the tavern: the log mustn't tell of them twice.
        happens(citizen("citizen_spawn", "Kim Lee"));
        assertEquals(List.of("newcomer Kim Lee"), news());
        watch.arrived(stage.newcomer(8, "Ash Reed"), source);
        assertEquals(List.of("newcomer.many 2"), news());
    }

    @ParameterizedTest
    @EnumSource(value = CitizenAddedSource.class, names = {"BORN", "RESURRECTED"})
    void aChildAndSomeoneBroughtBackArentNewcomers(CitizenAddedSource source) {
        watch.arrived(stage.newcomer(7, "Kim Lee"), source);
        assertEquals(List.of(), news());
    }

    @Test
    void theFirstSettlersDontMakeTheVillageJoyfulButThoseHiredDo() {
        for (int id = 10; id < 14; id++) {
            watch.arrived(stage.newcomer(id, "Settler " + id), CitizenAddedSource.INITIAL);
        }
        assertEquals(Mood.CALM, stage.moods.leading(stage.colony).mood(), "four settlers on the first day");
        for (int id = 20; id < 22; id++) {
            watch.arrived(stage.newcomer(id, "Guest " + id), CitizenAddedSource.HIRED);
        }
        assertEquals(Mood.JOY, stage.moods.leading(stage.colony).mood());
    }

    @Test
    void aRaidIsToldWhenItBeginsAndWhenItIsOver() {
        raid(true);
        assertEquals(List.of("raid "), news());
        raid(false);
        assertEquals(List.of("raid ", "raid_over "), news());
    }

    /** The number says how many there were, the order whether the last one goes on. */
    @Test
    void theRaidsOfADayAreCounted() {
        raid(true);
        raid(false);
        raid(true);
        assertEquals(List.of("raid_over ", "raid.many 2"), news(), "it is on again");
        raid(false);
        assertEquals(List.of("raid.many 2", "raid_over "), news());
        raid(true);
        assertEquals(List.of("raid_over ", "raid.many 3"), news());
        assertEquals(List.of("raid", "raid_over", "raid.many", "raid_over", "raid.many"), added.stream().map(one -> one.entry().kind()).toList());
        assertTrue(me.bytefox.hearthvalley.feed.FeedKinds.tellable(stage.feed.recent(Stage.COLONY, 1).getLast()), "the mod has words for it");
        stage.nextDay();
        raid(false);
        raid(true);
        assertEquals(List.of("raid_over ", "raid "), news(), "a new day counts anew");
    }

    /** MineColonies calls a colony raided while raiders on their way to a neighbor cross it. */
    @Test
    void aRaidOnItsWayToANeighborIsNotOurs() {
        when(stage.colony.getRaiderManager().isRaided()).thenReturn(true);
        watch.check(stage.colony);
        assertEquals(List.of(), news());
        assertEquals(Mood.CALM, stage.moods.leading(stage.colony).mood());
        when(stage.colony.getRaiderManager().isRaided()).thenReturn(false);
        watch.check(stage.colony);
        assertEquals(List.of(), news());
        assertEquals(Mood.CALM, stage.moods.leading(stage.colony).mood(), "nothing to be relieved of");
    }

    @Test
    void aBirthDoesntLeadToAGrownUpOfTheSameName() throws Exception {
        ICitizenData child = child(7, "Darcy Abbott");
        happens(citizen("citizen_born", "Darcy Abbott"));
        assertEquals(List.of(child.getId()), stage.feed.recent(Stage.COLONY, 1).getFirst().citizens());
    }

    @Test
    void aBirthLeadsNowhereWhenTwoChildrenHaveTheName() throws Exception {
        child(7, "Little Kim");
        child(8, "Little Kim");
        happens(citizen("citizen_born", "Little Kim"));
        assertEquals(List.of("birth Little Kim"), news());
        assertEquals(List.of(), stage.feed.recent(Stage.COLONY, 1).getFirst().citizens());
    }

    @Test
    void growingUpIsToldByTheOneWhoWatchesTheChildren() {
        happens(citizen("citizen_grown_up", "Darcy Abbott"));
        assertEquals(List.of(), news());
    }

    @Test
    void afterARestartNothingIsToldAgain() {
        happens(citizen("citizen_died", "Old Tom"));
        raid(true);
        ColonyWatch restarted = watch();
        List<IColonyEventDescription> read = List.of(citizen("citizen_died", "Old Tom"));
        log.clear();
        log.addAll(read);
        restarted.check(stage.colony);
        restarted.check(stage.colony);
        assertEquals(List.of("death Old Tom", "raid "), news());
        stage.raid(false);
        restarted.check(stage.colony);
        assertEquals(List.of("death Old Tom", "raid ", "raid_over "), news(), "the raid it began in");
    }

    /** The first look comes seconds after the start: what happens before it is news, what was there already isn't. */
    @Test
    void theFirstSecondsAfterTheStartAreTold() {
        log.add(citizen("citizen_died", "Old Tom"));
        ColonyWatch started = watch();
        started.begin();
        log.add(citizen("citizen_died", "Old Ann"));
        stage.raid(true);
        started.look();
        started.look();
        assertEquals(List.of("raid ", "death Old Ann"), news());
    }

    @Test
    void aRaidThatWentOnAtTheStartIsNotToldAgainButItsEndIs() {
        stage.raid(true);
        ColonyWatch started = watch();
        started.begin();
        started.look();
        assertEquals(List.of(), news());
        stage.raid(false);
        started.look();
        assertEquals(List.of("raid_over "), news());
    }

    /** After a restart a ship's raid counts as none until its raiders are loaded: they come seconds later. */
    @Test
    void aRaidWhoseRaidersLoadAfterTheStartIsStillTheSameOne() {
        raid(true);
        stage.raid(false);
        ColonyWatch started = watch();
        started.begin();
        started.look();
        stage.raid(true);
        started.look();
        assertEquals(List.of("raid "), news());
        stage.raid(false);
        started.look();
        assertEquals(List.of("raid ", "raid_over "), news());
        stage.raid(true);
        started.look();
        assertEquals(List.of("raid_over ", "raid.many 2"), news(), "the next one is another");
    }

    @Test
    void theFirstSecondsOfANewColonyAreTold() {
        IColony founded = stage.another(2, Level.OVERWORLD, new ArrayList<>(), "Mia Kerr");
        List<IColonyEventDescription> its = new ArrayList<>();
        when(founded.getEventDescriptionManager().getEventDescriptions()).thenAnswer(invocation -> List.copyOf(its));
        when(founded.getRaiderManager().isRaided()).thenReturn(false);
        watch.remember(founded);
        its.add(citizen("citizen_died", "Mia Kerr"));
        watch.look();
        watch.look();
        assertEquals(List.of("death"), stage.feed.recent(ColonyKey.of(founded), 1).stream().map(FeedEntry::kind).toList());
    }

    /** One entry of the log that breaks the mod takes nothing else with it. */
    @Test
    void whatFailsDoesntHideTheRest() {
        log.add(citizen("citizen_died", "Old Tom"));
        ICitizenEventDescription broken = mock(ICitizenEventDescription.class);
        when(broken.getEventTypeId()).thenThrow(new IllegalStateException("broken"));
        log.add(broken);
        log.add(citizen("citizen_died", "Old Ann"));
        when(stage.colony.getEventManager().getEvents()).thenThrow(new IllegalStateException("no raids"));
        watch.look();
        watch.look();
        assertEquals(List.of("death Old Tom", "death Old Ann"), news());
    }

    /** An operator reads the colony from a backup while the server runs: the log is the same, its entries are other objects. */
    @Test
    void aColonyReadFromABackupTellsNothingAgain() {
        happens(citizen("citizen_died", "Old Tom"));
        log.clear();
        log.add(citizen("citizen_died", "Old Tom"));
        watch.check(stage.colony);
        assertEquals(List.of("death Old Tom"), news());
        happens(citizen("citizen_died", "Old Ann"));
        assertEquals(List.of("death Old Tom", "death Old Ann"), news());
    }

    /** Reading a backup into a colony that is there adds the saved log to the one it has. */
    @Test
    void aBackupReadIntoALivingColonyTellsNothingAgain() {
        happens(citizen("citizen_died", "Old Tom"));
        happens(citizen("citizen_died", "Old Ann"));
        log.add(citizen("citizen_died", "Old Tom"));
        log.add(citizen("citizen_died", "Old Ann"));
        log.add(citizen("citizen_died", "Old Joe"));
        watch.check(stage.colony);
        assertEquals(List.of("death Old Tom", "death Old Ann", "death Old Joe"), news(), "Joe died after it was read");
        for (String name : List.of("Old Tom", "Old Ann", "Old Joe")) {
            log.add(citizen("citizen_died", name));
        }
        watch.check(stage.colony);
        assertEquals(3, news().size(), "and the next backup: " + news());
    }

    /** The saved log may begin with what the colony's own has dropped since. */
    @Test
    void aBackupOlderThanTheLogTellsNothingAgain() {
        for (int i = 0; i < 100; i++) {
            log.add(citizen("citizen_grown_up", "Child " + i));
        }
        watch.check(stage.colony);
        log.add(citizen("citizen_died", "Long Gone"));
        for (int i = 0; i < 99; i++) {
            log.add(citizen("citizen_grown_up", "Child " + i));
        }
        log.add(citizen("citizen_died", "Old Tom"));
        log.removeFirst();
        watch.check(stage.colony);
        assertEquals(List.of("death Old Tom"), news(), "Tom died after it was read");
        for (int i = 0; i < 20; i++) {
            log.add(citizen("citizen_died", "Longer Gone " + i));
        }
        watch.check(stage.colony);
        assertEquals(List.of("death Old Tom"), news(), "nothing in this one is known, but a log never grows past its limit by itself");
        log.removeFirst();
        happens(citizen("citizen_died", "Old Ann"));
        assertEquals(List.of("death Old Tom", "death Old Ann"), news());
    }

    /** As many at once as the log holds: all it had before is gone from it, and yet no backup was read. */
    @ParameterizedTest
    @ValueSource(ints = {99, 100, 130})
    void aLogFilledAnewIsToldWhole(int died) {
        log.add(citizen("citizen_grown_up", "Darcy Abbott"));
        watch.check(stage.colony);
        for (int i = 0; i < died; i++) {
            if (log.size() >= 100) {
                log.removeFirst();
            }
            log.add(citizen("citizen_died", "Lost " + i));
        }
        watch.check(stage.colony);
        watch.check(stage.colony);
        assertEquals(Math.min(died, 100), told(stage.feed.recent(Stage.COLONY, 1), "death"));
    }

    /** The same thing may happen twice, a hut repaired again: that is no backup. */
    @Test
    void whatRepeatsTheFirstEntryHidesNothingElse() {
        log.add(citizen("citizen_died", "Old Tom"));
        watch.remember(stage.colony);
        for (int i = 0; i < 99; i++) {
            log.add(citizen("citizen_died", "Lost " + i));
        }
        log.removeFirst();
        log.add(citizen("citizen_died", "Old Tom"));
        watch.check(stage.colony);
        assertEquals(100, told(stage.feed.recent(Stage.COLONY, 1), "death"));
    }

    @Test
    void whatHappensAfterABackupWithNothingKnownInItIsTold() {
        for (int i = 0; i < 100; i++) {
            log.add(citizen("citizen_grown_up", "Child " + i));
        }
        watch.remember(stage.colony);
        log.add(citizen("citizen_died", "Long Gone"));
        log.removeFirst();
        log.add(citizen("citizen_died", "Old Tom"));
        watch.check(stage.colony);
        assertEquals(List.of("death Old Tom"), news());
    }

    @Test
    void anEntryThatCantBeReadHidesNothingAfterTheFirstLookEither() {
        log.add(citizen("citizen_died", "Old Tom"));
        watch.remember(stage.colony);
        ICitizenEventDescription broken = mock(ICitizenEventDescription.class);
        when(broken.getEventTypeId()).thenThrow(new IllegalStateException("broken"));
        log.add(broken);
        log.add(citizen("citizen_died", "Old Ann"));
        watch.look();
        watch.look();
        assertEquals(List.of("death Old Ann"), news());
    }

    /** One raid ends and the next begins between two looks. */
    @Test
    void aRaidRightAfterAnotherIsTheNextOne() {
        raid(true);
        IColonyRaidEvent next = mock(IColonyRaidEvent.class);
        when(next.isRaidActive()).thenReturn(true);
        when(stage.colony.getEventManager().getEvents()).thenReturn(java.util.Map.of(2, next));
        watch.check(stage.colony);
        assertEquals(List.of("raid_over ", "raid.many 2"), news());
        assertEquals(Mood.PANIC, stage.moods.leading(stage.colony).mood());
        raid(false);
        assertEquals(List.of("raid.many 2", "raid_over "), news());
    }

    @Test
    void aFullLogStillTellsWhatIsNew() {
        for (int i = 0; i < 100; i++) {
            log.add(citizen("citizen_grown_up", "Child " + i));
        }
        watch.check(stage.colony);
        log.removeFirst();
        happens(citizen("citizen_died", "Old Tom"));
        assertEquals(List.of("death Old Tom"), news());
    }

    @Test
    void theLastSecondsBeforeTheServerStopsAreTold() {
        log.add(citizen("citizen_died", "Old Tom"));
        watch.look();
        assertEquals(List.of("death Old Tom"), news());
    }

    @Test
    void theCountGoesOnAfterARestart() {
        happens(building("building_built", HUT));
        happens(building("building_built", HUT));
        FeedData read = FeedData.factory().deserializer().apply(stage.feedData.save(new CompoundTag(), (HolderLookup.Provider) null), null);
        stage.feed.attach(read);
        happens(building("building_built", HUT));
        assertEquals(List.of("building_built.many 3"), news());
    }

    @Test
    void deathsAndTheRaidComeBeforeFriendships() {
        stage.feed.add(Stage.COLONY, "milestone.best", List.of(stage.citizens.getFirst()), List.of("Alex"));
        happens(building("building_built", HUT));
        raid(true);
        happens(citizen("citizen_died", "Old Tom"));
        assertEquals(List.of("death", "raid", "milestone.best", "building_built"),
                stage.village.report(stage.colony, stage.player.getUUID()).today().stream().map(FeedEntry::kind).toList());
    }

    @Test
    void noDeathOfYesterdayIsLeftOut() {
        for (int i = 0; i < 9; i++) {
            happens(citizen("citizen_died", "Old " + i));
        }
        raid(true);
        happens(building("building_built", HUT));
        stage.nextDay();
        List<String> yesterday = stage.village.report(stage.colony, stage.player.getUUID()).yesterday().stream().map(FeedEntry::kind).toList();
        assertEquals(9, yesterday.stream().filter("death"::equals).count());
        assertTrue(yesterday.containsAll(List.of("raid", "building_built")), yesterday.toString());
    }

    @Test
    void manyDeathsLeaveRoomForTheRestAndTheOnesLeftOutAreCounted() {
        for (int i = 0; i < 30; i++) {
            log.add(citizen("citizen_died", "Old " + i));
        }
        raid(true);
        happens(building("building_built", HUT));
        MayorBook.Village page = stage.village.report(stage.colony, stage.player.getUUID());
        assertEquals(List.of(24, 1, 1, 6), List.of(told(page.today(), "death"), told(page.today(), "raid"), told(page.today(), "building_built"), page.todayMore()));
        stage.nextDay();
        page = stage.village.report(stage.colony, stage.player.getUUID());
        assertEquals(List.of(24, 1, 1, 6),
                List.of(told(page.yesterday(), "death"), told(page.yesterday(), "raid"), told(page.yesterday(), "building_built"), page.yesterdayMore()));
        assertEquals(0, page.todayMore());
    }

    @Test
    void otherNewsLeftOutIsCountedToo() {
        for (int i = 0; i < 40; i++) {
            stage.feed.add(Stage.COLONY, "care", List.of(stage.citizens.getFirst()), List.of("Alex"));
        }
        MayorBook.Village page = stage.village.report(stage.colony, stage.player.getUUID());
        assertEquals(List.of(24, 16), List.of(page.today().size(), page.todayMore()));
        stage.nextDay();
        page = stage.village.report(stage.colony, stage.player.getUUID());
        assertEquals(List.of(6, 34), List.of(told(page.yesterday(), "care"), page.yesterdayMore()));
    }

    private static int told(List<FeedEntry> news, String kind) {
        return (int) news.stream().filter(entry -> entry.kind().equals(kind)).count();
    }

    /** Written by a newer mod, or with a name lost: it stays in the feed, and nobody is shown a raw key or a gap. */
    @Test
    void whatTheModCantTellIsKeptButNotTold() {
        stage.feed.add(Stage.COLONY, "future_event", List.of(), List.of("Leaf"));
        stage.feed.add(Stage.COLONY, "holiday.future.won", List.of(), List.of("Leaf"));
        stage.feed.add(Stage.COLONY, "comfort", List.of(), List.of("Leaf"));
        assertEquals("news.none", stage.talk.answer(stage.player, stage.citizens.getFirst(), "news").occasion());
        MayorBook.Village page = stage.village.report(stage.colony, stage.player.getUUID());
        assertEquals(List.of(), page.today());
        assertEquals(0, page.todayMore());
        assertEquals(3, FeedData.factory().deserializer().apply(stage.feedData.save(new CompoundTag(), (HolderLookup.Provider) null), null)
                .save(new CompoundTag(), (HolderLookup.Provider) null).getList("entries", net.minecraft.nbt.Tag.TAG_COMPOUND).size());
    }

    /** There are no lines for them: colonists speak of a raid or a death as the village's mood. */
    @Test
    void colonistsDontTellThemAsNews() {
        happens(building("building_built", HUT));
        happens(building("building_built", HUT));
        watch.arrived(stage.newcomer(7, "Kim Lee"), CitizenAddedSource.INITIAL);
        for (String kind : List.of("birth", "raid", "raid_over")) {
            stage.feed.add(Stage.COLONY, kind, List.of(), List.of("Little Kim"));
        }
        for (int i = 0; i < 30; i++) {
            assertEquals("news.mood.pride", stage.talk.answer(stage.player, stage.citizens.getFirst(), "news").occasion());
        }
    }

    @Test
    void theBookSaysWhyTheVillageFeelsAsItDoes() {
        assertEquals("", stage.village.report(stage.colony, stage.player.getUUID()).why());
        raid(true);
        assertEquals("raid", stage.village.report(stage.colony, stage.player.getUUID()).why());
    }
}
