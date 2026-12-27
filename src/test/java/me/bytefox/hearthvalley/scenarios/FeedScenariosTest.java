package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.api.FeedEntry;
import me.bytefox.hearthvalley.api.event.FeedEntryAdded;
import me.bytefox.hearthvalley.feed.Feed;
import me.bytefox.hearthvalley.feed.FeedData;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The colony's feed: what happened to its people, by day, newest first, kept for a couple of weeks. */
class FeedScenariosTest {
    private Stage stage;
    private ICitizenData darcy;
    private ICitizenData hunter;
    private final List<FeedEntryAdded> added = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey");
        darcy = stage.citizens.get(0);
        hunter = stage.citizens.get(1);
        stage.events.on(FeedEntryAdded.class, added::add);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private List<String> kinds(List<FeedEntry> entries) {
        return entries.stream().map(FeedEntry::kind).toList();
    }

    @Test
    void aFriendshipMilestoneGoesIntoTheFeed() {
        stage.friendship.change(darcy, stage.player.getUUID(), 25);
        List<FeedEntry> recent = stage.feed.recent(Stage.COLONY, 7);
        assertEquals(List.of("milestone.friend"), kinds(recent));
        assertEquals(List.of("Darcy Abbott", "Alex"), recent.get(0).names());
        assertEquals(1, added.size(), "other mods hear of it");
    }

    @Test
    void theMayorsMilestonesOfADayAreOneEntry() {
        stage.friendship.change(darcy, stage.player.getUUID(), 45);
        stage.friendship.change(hunter, stage.player.getUUID(), 45);
        assertEquals(List.of("milestone.good.many"), kinds(stage.feed.recent(Stage.COLONY, 1)), "both became good friends on one day");
        FeedEntry good = stage.feed.recent(Stage.COLONY, 1).get(0);
        assertEquals(List.of("Darcy Abbott", "Alex", "2"), good.names(), "the first of them, the mayor, how many");
        assertEquals(List.of(darcy.getId(), hunter.getId()), good.citizens());
    }

    @Test
    void newestFirstAndOnlyTheDaysAsked() {
        stage.feed.add(Stage.COLONY, "test.old", List.of(darcy), List.of());
        stage.passDays(3);
        stage.feed.add(Stage.COLONY, "test.new", List.of(hunter), List.of());
        assertEquals(List.of("test.new", "test.old"), kinds(stage.feed.recent(Stage.COLONY, 7)));
        assertEquals(List.of("test.new"), kinds(stage.feed.recent(Stage.COLONY, 1)), "today only");
    }

    @Test
    void oldEntriesGoAfterTwoWeeks() {
        stage.feed.add(Stage.COLONY, "test.old", List.of(darcy), List.of());
        stage.passDays(Feed.KEEP_DAYS + 1);
        stage.feed.newDay();
        assertTrue(stage.feed.recent(Stage.COLONY, 1000).isEmpty());
    }

    @Test
    void eachColonyHasItsOwn() {
        stage.feed.add(Stage.COLONY, "test.here", List.of(darcy), List.of());
        stage.feed.add(new me.bytefox.hearthvalley.colony.ColonyKey(Stage.COLONY_ID + 1, net.minecraft.world.level.Level.OVERWORLD), "test.there", List.of(), List.of("Someone"));
        assertEquals(List.of("test.here"), kinds(stage.feed.recent(Stage.COLONY, 7)));
    }

    @Test
    void theFeedIsKeptWithTheWorld() {
        stage.feed.add(Stage.COLONY, "test.kept", List.of(darcy, hunter), List.of("extra"));
        CompoundTag saved = stage.feedData.save(new CompoundTag(), (HolderLookup.Provider) null);
        FeedData loaded = FeedData.factory().deserializer().apply(saved, null);
        Feed again = new Feed(stage::day, stage.events);
        again.attach(loaded);
        FeedEntry entry = again.recent(Stage.COLONY, 7).get(0);
        assertEquals("test.kept", entry.kind());
        assertEquals(List.of("Darcy Abbott", "Hunter Casey", "extra"), entry.names());
        assertEquals(List.of(1, 2), entry.citizens());
    }

    /** Year's End is no more, and its news has no words. */
    @Test
    void newsOfAHolidayTheModNoLongerHasGoes() {
        stage.feed.add(Stage.COLONY, "holiday.year_end", List.of(), List.of());
        stage.feed.add(Stage.COLONY, "holiday.fair", List.of(), List.of());
        Feed again = new Feed(stage::day, stage.events);
        again.attach(FeedData.factory().deserializer().apply(stage.feedData.save(new CompoundTag(), (HolderLookup.Provider) null), null));
        assertEquals(List.of("holiday.fair"), kinds(again.recent(Stage.COLONY, 7)));
    }

    @Test
    void theLatestOfADayComesFirst() {
        stage.feed.add(Stage.COLONY, "test.old", List.of(), List.of());
        stage.passDays(1);
        stage.feed.add(Stage.COLONY, "test.first", List.of(), List.of());
        stage.feed.add(Stage.COLONY, "test.last", List.of(), List.of());
        assertEquals(List.of("test.last", "test.first", "test.old"), kinds(stage.feed.latest(Stage.COLONY, 7)));
    }
}
