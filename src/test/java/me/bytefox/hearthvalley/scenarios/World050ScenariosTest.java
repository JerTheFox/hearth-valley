package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.afterlife.AfterlifeData;
import me.bytefox.hearthvalley.api.event.ColonyDeleted;
import me.bytefox.hearthvalley.bonds.BondsData;
import me.bytefox.hearthvalley.book.BookNewsData;
import me.bytefox.hearthvalley.book.Handover;
import me.bytefox.hearthvalley.book.HandoverData;
import me.bytefox.hearthvalley.calendar.CalendarData;
import me.bytefox.hearthvalley.care.Care;
import me.bytefox.hearthvalley.care.CareData;
import me.bytefox.hearthvalley.care.CareTable;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.colony.GameDaysData;
import me.bytefox.hearthvalley.feed.FeedData;
import me.bytefox.hearthvalley.friendship.FriendshipData;
import me.bytefox.hearthvalley.friendship.OccasionData;
import me.bytefox.hearthvalley.gifts.GiftData;
import me.bytefox.hearthvalley.grief.GriefData;
import me.bytefox.hearthvalley.growth.GrowthData;
import me.bytefox.hearthvalley.letters.LetterData;
import me.bytefox.hearthvalley.needs.NeedsData;
import me.bytefox.hearthvalley.personality.PersonalityData;
import me.bytefox.hearthvalley.requests.Answer;
import me.bytefox.hearthvalley.requests.Difficulty;
import me.bytefox.hearthvalley.requests.Ending;
import me.bytefox.hearthvalley.talk.TalkData;
import me.bytefox.hearthvalley.village.VillageData;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.SnbtPrinterTagVisitor;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A world saved by 0.5.0, every file of it: {@code world-0.5.0/} as its own code wrote it, and {@code world-0.5.0/after/}
 * as its own code saved it again after {@link #aWeekOfDeaths}. The mod must read the one and come to the other, key for key.
 * Colony 1 in the overworld with Tom, Ann, Kim, colony 2 in the Nether with Mia and Darcy.
 */
class World050ScenariosTest {
    private static final ColonyKey NETHER = new ColonyKey(2, Level.NETHER);
    private static final Map<String, SavedData.Factory<? extends SavedData>> FILES = new TreeMap<>(Map.ofEntries(
            Map.entry("afterlife", AfterlifeData.factory()), Map.entry("bonds", BondsData.factory()),
            Map.entry("book_news", BookNewsData.factory()), Map.entry("calendar", CalendarData.factory()),
            Map.entry("care", CareData.factory()), Map.entry("days", GameDaysData.factory()),
            Map.entry("feed", FeedData.factory()), Map.entry("friendship", FriendshipData.factory()),
            Map.entry("gifts", GiftData.factory()), Map.entry("grief", GriefData.factory()),
            Map.entry("growth", GrowthData.factory()), Map.entry("handover", HandoverData.factory()),
            Map.entry("letters", LetterData.factory()), Map.entry("needs", NeedsData.factory()),
            Map.entry("occasions", OccasionData.factory()), Map.entry("personalities", PersonalityData.factory()),
            Map.entry("talks", TalkData.factory()), Map.entry("village", VillageData.factory())));
    private Stage stage;
    private ICitizenData tom;
    private ICitizenData ann;
    private ICitizenData mia;
    private UUID alex;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Tom Abbott", "Ann Abbott", "Kim Lee");
        List<ICitizenData> people = new ArrayList<>();
        stage.another(2, Level.NETHER, people, "Mia Kerr", "Darcy Abbott");
        tom = stage.citizens.get(0);
        ann = stage.citizens.get(1);
        mia = people.get(0);
        alex = stage.player.getUUID();
        stage.job(tom, "fisherman");
        stage.dice(0);
        stage.skipTime(9 * 24000);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private static CompoundTag saved(String name) throws Exception {
        try (var in = World050ScenariosTest.class.getResourceAsStream("/world-0.5.0/" + name + ".snbt")) {
            return TagParser.parseTag(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    /** The file as today's mod saves it: the same but for the book's news, where each now has its age, 0 for what 0.5.0 left, and nobody has read of the chronicle. */
    private static CompoundTag today(String name) throws Exception {
        CompoundTag tag = saved(name);
        if (name.endsWith("book_news")) {
            CompoundTag unseen = tag.getCompound("unseen");
            for (String key : List.copyOf(unseen.getAllKeys())) {
                CompoundTag ages = new CompoundTag();
                unseen.getList(key, Tag.TAG_STRING).forEach(what -> ages.putInt(what.getAsString(), 0));
                unseen.put(key, ages);
            }
            tag.put("read", new CompoundTag());
            tag.putInt("formatVersion", 5);
        }
        return tag;
    }

    private static Map<String, SavedData> open() throws Exception {
        Map<String, SavedData> open = new LinkedHashMap<>();
        for (var file : FILES.entrySet()) {
            SavedData data = file.getValue().deserializer().apply(saved(file.getKey()), RegistryAccess.EMPTY);
            assertEquals(file.getKey().equals("book_news"), data.isDirty(), file.getKey() + ": only the book's news has a newer format");
            open.put(file.getKey(), data);
        }
        return open;
    }

    /** The file as text. Sets, and the colonies of a list, are saved in whatever order they come: here they are in order. */
    private static String text(Tag tag) {
        Tag copy = tag.copy();
        inOrder(copy);
        return new SnbtPrinterTagVisitor().visit(copy);
    }

    private static void inOrder(Tag tag) {
        if (tag instanceof CompoundTag compound) {
            compound.getAllKeys().forEach(key -> inOrder(compound.get(key)));
        } else if (tag instanceof ListTag list) {
            list.forEach(World050ScenariosTest::inOrder);
            if (list.getElementType() == Tag.TAG_STRING) {
                list.sort(Comparator.comparing(Tag::getAsString));
            } else if (list.getElementType() == Tag.TAG_COMPOUND) {
                list.sort(Comparator.comparing(one -> ((CompoundTag) one).getString("colony")));
            }
        }
    }

    private static String save(SavedData data) {
        return text(data.save(new CompoundTag(), RegistryAccess.EMPTY));
    }

    /** Each of the departed has an id of their own, a new one every time. */
    private static String anyId(String text) {
        return text.replaceAll("id: \\[I;[^]]*]", "id: any");
    }

    private void attach(Map<String, SavedData> world) {
        stage.afterlife.attach((AfterlifeData) world.get("afterlife"));
        stage.bonds.attach((BondsData) world.get("bonds"));
        stage.news.attach((BookNewsData) world.get("book_news"));
        stage.calendar.attach((CalendarData) world.get("calendar"));
        stage.feed.attach((FeedData) world.get("feed"));
        stage.friendship.attach((FriendshipData) world.get("friendship"));
        stage.gifts.attach((GiftData) world.get("gifts"));
        stage.grief.attach((GriefData) world.get("grief"));
        stage.growing.attach((GrowthData) world.get("growth"));
        stage.letters.attach((LetterData) world.get("letters"));
        stage.needs.attach((NeedsData) world.get("needs"));
        stage.occasions.attach((OccasionData) world.get("occasions"));
        stage.personalities.attach((PersonalityData) world.get("personalities"));
        stage.talk.attach((TalkData) world.get("talks"));
        stage.village.attach((VillageData) world.get("village"));
        stage.loneliness.attach((VillageData) world.get("village"));
        stage.mayorTalks.attach((VillageData) world.get("village"));
        Care care = new Care(() -> CareTable.DEFAULT, stage.friendship, stage.feed, stage.speech, stage.events, () -> false, stage::now,
                (colony, player) -> List.of(), null);
        care.attach((CareData) world.get("care"));
        care.follow(stage.afterlife);
        new Handover(stage.speech, (player, colony) -> { }, stage.events).attach((HandoverData) world.get("handover"));
    }

    /**
     * Everything that turns one key into another or drops it: Tom dies and a stranger gets his number, he comes back under
     * another, Ann is gone for good, the colony in the Nether is deleted.
     */
    private void aWeekOfDeaths() {
        stage.afterlife.died(tom, stage.now());
        stage.citizens.remove(tom);
        stage.newcomer(1, "Wren Hale");
        stage.sweep();
        stage.resurrected(12, "Tom Abbott");
        stage.afterlife.died(ann, stage.now());
        stage.citizens.remove(ann);
        stage.skipTime(6 * 24000);
        stage.sweep();
        stage.friendship.newDay();
        stage.events.post(new ColonyDeleted(NETHER));
    }

    @Test
    void everyFileIsReadAndSavedAsItWas() throws Exception {
        for (var file : open().entrySet()) {
            assertEquals(text(today(file.getKey())), save(file.getValue()), file.getKey());
        }
    }

    @Test
    void whatIsKeptForEachColonistIsFound() throws Exception {
        attach(open());
        assertTrue(stage.friendship.rapport(tom, alex) > 0 && stage.friendship.rapport(mia, alex) > 0);
        assertEquals(45, stage.bonds.rapport(tom, ann));
        assertTrue(stage.birthdays.knows(tom, alex) && stage.birthdays.knows(mia, alex));
        assertFalse(stage.gifts.known(tom, alex).isEmpty());
        assertFalse(stage.letters.of(alex).isEmpty());
        assertFalse(stage.occasions.all(tom, alex).isEmpty(), "what to thank Tom for");
    }

    /** 0.5.0 knew no requests, so there is no file of them: the colony starts with none, and what it had stays as it was. */
    @Test
    void requestsStartFromNothingAndTouchNothingElse() throws Exception {
        Map<String, SavedData> world = open();
        attach(world);
        assertEquals(List.of(), stage.requests.requests.in(Stage.COLONY));
        assertTrue(stage.requests.memory.of(tom, alex).isEmpty(), "nobody remembers any help yet");
        assertEquals(me.bytefox.hearthvalley.village.CohesionTable.Outcomes.NONE, stage.cohesion.score(stage.colony).requests());
        int before = stage.friendship.rapport(tom, alex);
        var request = stage.requests.requests.ask(tom, stage.requests.errands.get("practice"), Difficulty.EASY).orElseThrow();
        stage.requests.talk.answer(stage.player, request.id(), Answer.TAKE);
        stage.requests.requests.close(request, Ending.NEEDED_GONE);
        assertEquals(before, stage.friendship.rapport(tom, alex));
        for (var file : world.entrySet()) {
            assertEquals(text(today(file.getKey())), save(file.getValue()), file.getKey());
        }
    }

    @Test
    void deathsReturnsAndADeletedColonyEndAsIn050() throws Exception {
        Map<String, SavedData> world = open();
        attach(world);
        aWeekOfDeaths();
        for (var file : world.entrySet()) {
            String text = save(file.getValue());
            assertEquals(anyId(text(today("after/" + file.getKey()))), anyId(text), file.getKey());
            assertFalse(text.contains("2@minecraft/the_nether:"), file.getKey() + " keeps nobody of a deleted colony");
        }
    }
}
