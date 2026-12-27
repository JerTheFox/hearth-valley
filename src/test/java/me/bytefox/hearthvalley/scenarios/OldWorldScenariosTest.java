package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.afterlife.AfterlifeData;
import me.bytefox.hearthvalley.bonds.BondsData;
import me.bytefox.hearthvalley.book.BookNewsData;
import me.bytefox.hearthvalley.book.HandoverData;
import me.bytefox.hearthvalley.calendar.CalendarData;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.data.DataVersions;
import me.bytefox.hearthvalley.data.OldKeys;
import me.bytefox.hearthvalley.feed.FeedData;
import me.bytefox.hearthvalley.friendship.FriendshipData;
import me.bytefox.hearthvalley.gifts.GiftData;
import me.bytefox.hearthvalley.gifts.Taste;
import me.bytefox.hearthvalley.grief.GriefData;
import me.bytefox.hearthvalley.growth.GrowthData;
import me.bytefox.hearthvalley.letters.LetterData;
import me.bytefox.hearthvalley.personality.PersonalityData;
import me.bytefox.hearthvalley.village.VillageData;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.TagParser;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.neoforged.neoforge.common.IOUtilities;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A world saved by 0.4.0 ({@code world-0.4.0/}, written by its own code): colony 1 in the overworld with Tom, Ann, Kim
 * who grew up and Rowan who died, colony 2 in the Nether with Mia and Darcy. Its keys have no dimension.
 */
class OldWorldScenariosTest {
    private static final ColonyKey NETHER = new ColonyKey(2, Level.NETHER);
    private Stage stage;
    private IColony nether;
    private ICitizenData tom;
    private ICitizenData ann;
    private ICitizenData kim;
    private ICitizenData mia;
    private ICitizenData darcy;
    private UUID alex;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Tom Abbott", "Ann Abbott", "Kim Lee");
        List<ICitizenData> people = new ArrayList<>();
        nether = stage.another(2, Level.NETHER, people, "Mia Kerr", "Darcy Abbott");
        tom = stage.citizens.get(0);
        ann = stage.citizens.get(1);
        kim = stage.citizens.get(2);
        mia = people.get(0);
        darcy = people.get(1);
        alex = stage.player.getUUID();
        stage.job(tom, "fisherman");
        stage.dice(0);
        // The world was saved on its third day.
        stage.skipTime(2 * 24000);
    }

    @AfterEach
    void tearDown() {
        OldKeys.end();
        stage.close();
    }

    private static CompoundTag saved(String name) throws Exception {
        try (var in = OldWorldScenariosTest.class.getResourceAsStream("/world-0.4.0/" + name + ".snbt")) {
            return TagParser.parseTag(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static <T extends SavedData> T load(SavedData.Factory<T> factory, String name) throws Exception {
        T data = factory.deserializer().apply(saved(name), RegistryAccess.EMPTY);
        assertTrue(data.isDirty(), name + " is saved again in today's format");
        CompoundTag again = data.save(new CompoundTag(), RegistryAccess.EMPTY);
        assertFalse(again.toString().matches("(?s).*[{,\"]\"?[12]:[0-9].*"), name + " still has a key without a dimension: " + again);
        T read = factory.deserializer().apply(again, RegistryAccess.EMPTY);
        assertFalse(read.isDirty(), name + " is brought up to date once");
        return read;
    }

    @Test
    void friendshipsBondsAndCharactersStay() throws Exception {
        stage.friendship.attach(load(FriendshipData.factory(), "friendship"));
        stage.bonds.attach(load(BondsData.factory(), "bonds"));
        stage.personalities.attach(load(PersonalityData.factory(), "personalities"));
        assertEquals(96, stage.friendship.rapport(tom, alex));
        assertEquals(30, stage.friendship.rapport(kim, alex));
        assertEquals(47, stage.friendship.rapport(mia, alex), "in the Nether");
        assertEquals(0, stage.friendship.lastContact(tom), "the day of the last visit");
        assertEquals(45, stage.bonds.rapport(tom, ann));
        assertEquals(-45, stage.bonds.rapport(mia, darcy));
        assertEquals("optimist", stage.personalities.archetype(tom).id());
        assertEquals("optimist", stage.personalities.archetype(darcy).id());
    }

    @Test
    void giftsAndTheBooksNewsStay() throws Exception {
        stage.personalities.attach(load(PersonalityData.factory(), "personalities"));
        GiftData gifts = load(GiftData.factory(), "gifts");
        stage.gifts.attach(gifts);
        stage.news.attach(load(BookNewsData.factory(), "book_news"));
        assertEquals(Set.of("minecraft:cake", "minecraft:sunflower"), stage.gifts.known(tom, alex).keySet());
        assertEquals(1, stage.gifts.countedThisWeek(mia, alex));
        assertTrue(stage.gifts.missed(mia, alex).contains("minecraft:command_block"));
        assertTrue(stage.news.newLevel(mia, alex));
        assertTrue(stage.news.newTastes(tom, alex).contains("minecraft:cake"));
    }

    @Test
    void aColonistsTastesStay() throws Exception {
        stage.personalities.attach(load(PersonalityData.factory(), "personalities"));
        stage.gifts.attach(load(GiftData.factory(), "gifts"));
        var kept = stage.gifts.set(tom);
        assertEquals(List.of("minecraft:prismarine_shard", "minecraft:cooked_salmon"), kept.of(Taste.LOVE), "as 0.4.0 kept it");
        assertEquals("minecraft:prismarine_shard", BuiltInRegistries.ITEM.getKey(stage.gifts.oddLove(tom).getItem()).toString());
    }

    @Test
    void anOldColonistKeepsTheirSetAndLivesByTheNewRules() throws Exception {
        stage.personalities.attach(load(PersonalityData.factory(), "personalities"));
        stage.gifts.attach(load(GiftData.factory(), "gifts"));
        var kept = stage.gifts.set(tom);
        assertEquals(List.of(2, 5, 10, 5, 2), java.util.Arrays.stream(Taste.values()).map(taste -> kept.of(taste).size()).toList(), "not dealt anew");
        assertEquals(java.util.Optional.of(Taste.LIKE), kept.taste("minecraft:cake"));
        var likes = stage.gifts.likes(tom).stream().map(told -> BuiltInRegistries.ITEM.getKey(told.item().getItem()).toString()).toList();
        assertEquals("minecraft:cake", likes.get(likes.size() - 2), "the cake next to last: " + likes);
        assertEquals("minecraft:prismarine_shard", likes.get(likes.size() - 1));
        // A fisherman's thing of the new lists, in nobody's old set.
        assertTrue(kept.taste("minecraft:lily_pad").isEmpty());
        assertEquals(1, stage.gifts.gave(tom, alex, java.util.Map.of(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LILY_PAD), 1)).size());
        assertEquals(0, stage.gifts.nextDislikeIn(tom, alex), "0.4.0 kept no such day");
        assertEquals(Taste.HATE, stage.gifts.tellDislike(tom, alex).orElseThrow().taste());
        assertEquals(3, stage.gifts.nextDislikeIn(tom, alex));
    }

    @Test
    void calendarsAndBirthdaysStay() throws Exception {
        stage.calendar.attach(load(CalendarData.factory(), "calendar"));
        assertEquals(2, stage.calendar.date(Stage.COLONY).orElseThrow().day());
        assertEquals(0, stage.calendar.date(NETHER).orElseThrow().day());
        assertEquals(List.of("Rowan Hale"), stage.calendar.departed(Stage.COLONY));
        assertEquals(2, stage.birthdays.birthday(tom).orElseThrow());
        assertEquals(1, stage.birthdays.birthday(darcy).orElseThrow());
        assertTrue(stage.birthdays.knows(tom, alex) && stage.birthdays.knows(mia, alex));
        assertFalse(stage.birthdays.knows(ann, alex));
        assertEquals(1, stage.book.contents(stage.player, stage.colony).calendars().get(0).year().wished(), "Tom was wished well");
    }

    @Test
    void newsAndTheVillageStay() throws Exception {
        stage.feed.attach(load(FeedData.factory(), "feed"));
        VillageData village = load(VillageData.factory(), "village");
        stage.loneliness.attach(village);
        assertTrue(stage.feed.recent(Stage.COLONY, 14).stream().anyMatch(entry -> entry.kind().equals("bond.friends")));
        assertTrue(stage.feed.recent(NETHER, 14).stream().anyMatch(entry -> entry.kind().equals("bond.odds")));
        assertTrue(stage.feed.recent(NETHER, 14).stream().noneMatch(entry -> entry.kind().equals("bond.friends")));
        assertEquals(1, stage.loneliness.since(tom), "Tom's first day");
        assertEquals(1, stage.loneliness.since(mia));
    }

    @Test
    void lettersStayAndCountTowardsTheWeek() throws Exception {
        LetterData letters = load(LetterData.factory(), "letters");
        stage.letters.attach(letters);
        stage.calendar.attach(load(CalendarData.factory(), "calendar"));
        var box = stage.letters.of(alex);
        assertEquals(List.of(NETHER, Stage.COLONY), box.stream().map(LetterData.Letter::colony).toList());
        stage.friendship.change(tom, alex, 96);
        // Tom's letter with the special present came on the third day: one more fits in the week, and it isn't special.
        for (int day = 0; day < 6; day++) {
            stage.calendar.next(stage.colony);
        }
        var fromHome = stage.letters.of(alex).stream().filter(letter -> letter.colony().equals(Stage.COLONY)).toList();
        assertEquals(2, fromHome.size());
        assertFalse(fromHome.get(0).key().matches(".*gift_(special|rare).*"), fromHome.get(0).key());
        // The Nether's best friend has sent none yet: that day was Tom's.
        stage.job(mia, "fisherman");
        stage.friendship.change(mia, alex, 96);
        stage.calendar.next(nether);
        assertTrue(stage.letters.of(alex).get(0).key().contains("gift_special"), stage.letters.of(alex).get(0).key());
    }

    @Test
    void griefGravesAndGrowingUpStay() throws Exception {
        stage.friendship.attach(load(FriendshipData.factory(), "friendship"));
        stage.grief.attach(load(GriefData.factory(), "grief"));
        stage.growing.attach(load(GrowthData.factory(), "growth"));
        stage.afterlife.attach(load(AfterlifeData.factory(), "afterlife"));
        assertTrue(stage.grief.grieving(ann), "Ann mourns Rowan");
        assertFalse(stage.growing.remembers(kim, alex), "Kim has greeted Alex already");
        ICitizenData back = stage.newcomer(9, "Rowan Hale");
        stage.sweep();
        assertFalse(stage.grief.grieving(ann), "Rowan is back from the dead: " + back.getName());
    }

    @Test
    void whoHasTheBookStays() throws Exception {
        CompoundTag again = load(HandoverData.factory(), "handover").save(new CompoundTag(), RegistryAccess.EMPTY);
        String given = again.getList("given", net.minecraft.nbt.Tag.TAG_STRING).toString();
        assertTrue(given.contains(alex + ":1@minecraft/overworld") && given.contains(alex + ":2@minecraft/the_nether"), given);
        assertTrue(given.contains("\"00000000-0000-0000-0000-000000000002\""), "a book from before books had a colony: " + given);
    }

    @Test
    void aColonyOutsideTheOverworldKeepsItsDataInEveryFile() throws Exception {
        for (String text : everyFile().values()) {
            assertFalse(text.contains("2@minecraft/overworld"), text);
        }
        assertEquals(List.of(), stage.warnings, "nothing to tell about");
    }

    @Test
    void ofTwoColoniesWithOneNumberTheOverworldsGetsAllInEveryFile() throws Exception {
        when(nether.getID()).thenReturn(1);
        // Whatever order MineColonies lists them in.
        stage.colonies.clear();
        stage.colonies.addAll(List.of(nether, stage.colony));
        for (String text : everyFile().values()) {
            assertFalse(text.contains("1@minecraft/the_nether"), text);
        }
        assertEquals(1, stage.warnings.size(), "one line for all files: " + stage.warnings);
        String line = stage.warnings.get(0);
        assertTrue(line.contains("the number 1,") && line.contains("1@minecraft/overworld gets it all")
                && line.contains("1@minecraft/the_nether starts afresh"), line);
        stage.friendship.attach(load(FriendshipData.factory(), "friendship"));
        assertEquals(96, stage.friendship.rapport(tom, alex));
        assertEquals(0, stage.friendship.rapport(mia, alex));
    }

    @Test
    void theDataOfAColonyThatIsNoMoreStaysWithTheOverworld() throws Exception {
        stage.colonies.remove(nether);
        for (String text : everyFile().values()) {
            assertFalse(text.contains("the_nether"), text);
        }
        assertEquals(47, load(FriendshipData.factory(), "friendship").bond("2@minecraft/overworld:1:" + alex).rapport());
        assertEquals(List.of(), stage.warnings);
    }

    @Test
    void onDiskAWorldIsBroughtUpToDateOnce(@TempDir Path folder) throws Exception {
        write(folder, "friendship");
        MinecraftServer first = server(folder);
        OldKeys.begin();
        assertEquals(47, DataVersions.open(first, FriendshipData.factory(), FriendshipData.NAME).bond(NETHER + ":1:" + alex).rapport());
        first.overworld().getDataStorage().save();
        IOUtilities.waitUntilIOWorkerComplete();
        // The next start, the colony gone meanwhile: the keys have their dimension already and stay.
        stage.colonies.remove(nether);
        OldKeys.begin();
        FriendshipData again = DataVersions.open(server(folder), FriendshipData.factory(), FriendshipData.NAME);
        assertFalse(again.isDirty(), "nothing to bring up to date");
        assertEquals(47, again.bond(NETHER + ":1:" + alex).rapport());
    }

    @Test
    void withoutAnAnswerFromMineColoniesTheFilesWait(@TempDir Path folder) throws Exception {
        write(folder, "friendship");
        byte[] before = Files.readAllBytes(folder.resolve(FriendshipData.NAME + ".dat"));
        doThrow(new NoSuchMethodError("IColony.getID()")).when(nether).getID();
        MinecraftServer broken = server(folder);
        OldKeys.begin();
        FriendshipData unsaved = DataVersions.open(broken, FriendshipData.factory(), FriendshipData.NAME);
        unsaved.setDirty();
        broken.overworld().getDataStorage().save();
        IOUtilities.waitUntilIOWorkerComplete();
        assertArrayEquals(before, Files.readAllBytes(folder.resolve(FriendshipData.NAME + ".dat")), "left as it was");
        assertEquals(1, stage.warnings.size(), "one line: " + stage.warnings);
        // The next start, MineColonies answers.
        doReturn(2).when(nether).getID();
        OldKeys.begin();
        assertEquals(47, DataVersions.open(server(folder), FriendshipData.factory(), FriendshipData.NAME)
                .bond(NETHER + ":1:" + alex).rapport());
    }

    /** All the files brought up to date in one start, as they would be saved. */
    private static Map<String, String> everyFile() throws Exception {
        OldKeys.begin();
        Map<String, SavedData.Factory<? extends SavedData>> all = Map.ofEntries(
                Map.entry("afterlife", AfterlifeData.factory()), Map.entry("bonds", BondsData.factory()),
                Map.entry("book_news", BookNewsData.factory()), Map.entry("calendar", CalendarData.factory()),
                Map.entry("feed", FeedData.factory()), Map.entry("friendship", FriendshipData.factory()),
                Map.entry("gifts", GiftData.factory()), Map.entry("grief", GriefData.factory()),
                Map.entry("growth", GrowthData.factory()), Map.entry("handover", HandoverData.factory()),
                Map.entry("letters", LetterData.factory()), Map.entry("personalities", PersonalityData.factory()),
                Map.entry("village", VillageData.factory()));
        Map<String, String> texts = new TreeMap<>();
        for (var file : all.entrySet()) {
            String text = load(file.getValue(), file.getKey()).save(new CompoundTag(), RegistryAccess.EMPTY).toString();
            assertTrue(text.contains("@minecraft/"), file.getKey() + " has colonies in it: " + text);
            texts.put(file.getKey(), text);
        }
        return texts;
    }

    private static void write(Path folder, String name) throws Exception {
        CompoundTag file = new CompoundTag();
        file.put("data", saved(name));
        NbtIo.writeCompressed(file, folder.resolve("hearthvalley_" + name + ".dat"));
    }

    private static MinecraftServer server(Path folder) {
        DimensionDataStorage storage = new DimensionDataStorage(folder.toFile(), DataFixers.getDataFixer(), RegistryAccess.EMPTY);
        ServerLevel overworld = mock(ServerLevel.class);
        when(overworld.getDataStorage()).thenReturn(storage);
        MinecraftServer server = mock(MinecraftServer.class);
        when(server.overworld()).thenReturn(overworld);
        when(server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)).thenReturn(folder);
        return server;
    }
}
