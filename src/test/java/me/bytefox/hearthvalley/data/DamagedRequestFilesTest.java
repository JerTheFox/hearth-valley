package me.bytefox.hearthvalley.data;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

import me.bytefox.hearthvalley.memory.HelpMemoryData;
import me.bytefox.hearthvalley.requests.RequestData;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** A part of the requests' files is broken: the rest is read, and the file as it was is kept before the game writes over it. */
class DamagedRequestFilesTest {
    private static final String COLONY = "1@minecraft/overworld";
    private static final UUID ALEX = new UUID(0, 1);
    @TempDir
    private Path folder;

    private static CompoundTag request(int id, int citizen, String kind, CompoundTag data) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", new UUID(1, id));
        tag.putString("citizen", COLONY + ":" + citizen);
        tag.putString("author", "Anna");
        tag.putString("kind", kind);
        tag.putString("difficulty", "easy");
        tag.putString("state", "taken");
        tag.putLong("askedOn", 3);
        tag.putUUID("taker", ALEX);
        tag.putString("takerName", "Alex");
        tag.putInt("days", 0);
        tag.putLong("endedOn", 0);
        tag.putString("ending", "");
        tag.putBoolean("told", false);
        tag.put("data", data);
        tag.put("reward", new CompoundTag());
        return tag;
    }

    private static CompoundTag bread(int count) {
        CompoundTag tag = new CompoundTag();
        tag.putString("item", "minecraft:bread");
        tag.putInt("count", count);
        return tag;
    }

    private static CompoundTag person(int citizen) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("citizen", citizen);
        tag.putString("name", "Bert");
        return tag;
    }

    private static CompoundTag with(CompoundTag tag, String key, CompoundTag... all) {
        ListTag list = new ListTag();
        list.addAll(List.of(all));
        tag.put(key, list);
        return tag;
    }

    private static CompoundTag kills(int count) {
        CompoundTag tag = new CompoundTag();
        tag.putString("target", "minecraft:zombie");
        tag.putInt("count", count);
        return tag;
    }

    /** One request of each kind, and one colony's days. */
    private static CompoundTag whole() {
        CompoundTag file = new RequestData().save(new CompoundTag(), RegistryAccess.EMPTY);
        with(file, "requests", request(0, 1, "bring", bread(6)), request(1, 2, "deliver", with(bread(1), "to", person(5))),
                request(2, 3, "check_on", person(5)), request(3, 4, "reconcile", with(new CompoundTag(), "sides", person(4), person(5))),
                request(4, 5, "hunt", kills(3)), request(5, 6, "hunt", bread(3)), request(6, 7, "a_kind_of_tomorrow", new CompoundTag()));
        CompoundTag schedule = new CompoundTag();
        schedule.putInt(DataVersions.KEY, 1);
        schedule.putDouble("due", 0.5);
        schedule.put("bag", new ListTag());
        schedule.put("kinds", new CompoundTag());
        CompoundTag asked = new CompoundTag();
        asked.putLong("5", 3);
        schedule.put("asked", asked);
        CompoundTag wary = new CompoundTag();
        wary.putLong("5:" + ALEX, 9);
        schedule.put("wary", wary);
        CompoundTag near = new CompoundTag();
        near.putInt(ALEX.toString(), 100);
        CompoundTag resting = new CompoundTag();
        resting.putLong("minecraft:bread", 9);
        CompoundTag colony = new CompoundTag();
        colony.put("schedule", schedule);
        colony.put("near", near);
        ListTag due = new ListTag();
        due.add(NbtUtils.createUUID(ALEX));
        colony.put("due", due);
        ListTag history = new ListTag();
        history.add(new net.minecraft.nbt.IntArrayTag(new int[] {1, 2, 3, 4}));
        colony.put("history", history);
        colony.put("resting", resting);
        CompoundTag colonies = new CompoundTag();
        colonies.put(COLONY, colony);
        file.put("colonies", colonies);
        return file;
    }

    private void write(String name, CompoundTag data) throws Exception {
        CompoundTag root = NbtUtils.addCurrentDataVersion(new CompoundTag());
        root.put("data", data);
        NbtIo.writeCompressed(root, folder.resolve(name + ".dat"));
    }

    private <T extends SavedData> CompoundTag open(SavedData.Factory<T> factory, String name) {
        var storage = new DimensionDataStorage(folder.toFile(), net.minecraft.util.datafix.DataFixers.getDataFixer(), RegistryAccess.EMPTY);
        return DataVersions.open(storage, folder, factory, name).save(new CompoundTag(), RegistryAccess.EMPTY);
    }

    private CompoundTag requests(CompoundTag file) throws Exception {
        write(RequestData.NAME, file);
        return open(RequestData.factory(), RequestData.NAME);
    }

    private static Set<Integer> read(CompoundTag file) {
        Set<Integer> ids = new TreeSet<>();
        file.getList("requests", Tag.TAG_COMPOUND).forEach(one -> ids.add((int) ((CompoundTag) one).getUUID("id").getLeastSignificantBits()));
        return ids;
    }

    private boolean kept(String name) {
        return Files.exists(folder.resolve(name + ".dat.unreadable"));
    }

    @Test
    void aWholeFileIsReadWholeAndNothingIsKeptBeside() throws Exception {
        CompoundTag file = whole();
        assertEquals(file, requests(file.copy()));
        assertFalse(kept(RequestData.NAME));
    }

    private static CompoundTag one(CompoundTag file, int request) {
        return file.getList("requests", Tag.TAG_COMPOUND).getCompound(request);
    }

    private static CompoundTag colony(CompoundTag file) {
        return file.getCompound("colonies").getCompound(COLONY);
    }

    private static Named<Consumer<CompoundTag>> of(String what, Consumer<CompoundTag> breaks) {
        return Named.of(what, breaks);
    }

    static Stream<Named<Consumer<CompoundTag>>> brokenOnes() {
        return Stream.of(of("no id", one -> one.remove("id")),
                of("no author", one -> one.remove("citizen")),
                of("the author of no colony there can be", one -> one.putString("citizen", "1@bad:1")),
                of("the author's number is too long", one -> one.putString("citizen", COLONY + ":99999999999")),
                of("nobody has it", one -> one.remove("taker")),
                of("no state", one -> one.remove("state")),
                of("no such difficulty", one -> one.putString("difficulty", "nonsense")),
                of("no days", one -> one.remove("days")),
                of("no data", one -> one.remove("data")),
                of("the reward is no reward", one -> one.putString("reward", "gold")),
                of("no count", one -> one.getCompound("data").remove("count")),
                of("none of it", one -> one.getCompound("data").putInt("count", 0)),
                of("no thing", one -> one.getCompound("data").remove("item")));
    }

    @ParameterizedTest
    @MethodSource("brokenOnes")
    void aBrokenRequestIsLeftOutAndTheOthersStay(Consumer<CompoundTag> breaks) throws Exception {
        CompoundTag file = whole();
        breaks.accept(one(file, 0));
        assertEquals(Set.of(1, 2, 3, 4, 5, 6), read(requests(file)));
        assertTrue(kept(RequestData.NAME));
    }

    /** What each kind can't do without. */
    @Test
    void ofEveryKindWhatIsLostIsNoticed() throws Exception {
        CompoundTag file = whole();
        one(file, 1).getCompound("data").getList("to", Tag.TAG_COMPOUND).getCompound(0).remove("citizen");
        one(file, 2).getCompound("data").remove("citizen");
        one(file, 3).getCompound("data").getList("sides", Tag.TAG_COMPOUND).removeFirst();
        one(file, 4).getCompound("data").remove("target");
        one(file, 5).getCompound("data").remove("count");
        assertEquals(Set.of(0, 6), read(requests(file)));
        assertTrue(kept(RequestData.NAME));
    }

    static Stream<Named<Consumer<CompoundTag>>> brokenTops() {
        return Stream.of(of("no requests", file -> file.remove("requests")),
                of("requests of another type", file -> {
                    ListTag words = new ListTag();
                    words.add(StringTag.valueOf("bread"));
                    file.put("requests", words);
                }),
                of("no colonies", file -> file.remove("colonies")),
                of("colonies of another type", file -> file.putString("colonies", "one")),
                of("no such colony", file -> file.getCompound("colonies").put("1@bad", colony(file))),
                of("a colony that is none", file -> file.getCompound("colonies").putInt("2@minecraft/overworld", 2)));
    }

    @ParameterizedTest
    @MethodSource("brokenTops")
    void aFileWithAPartOfAnotherTypeIsKept(Consumer<CompoundTag> breaks) throws Exception {
        CompoundTag file = whole();
        breaks.accept(file);
        write(RequestData.NAME, file);
        byte[] old = Files.readAllBytes(folder.resolve(RequestData.NAME + ".dat"));
        CompoundTag read = open(RequestData.factory(), RequestData.NAME);
        assertArrayEquals(old, Files.readAllBytes(folder.resolve(RequestData.NAME + ".dat.unreadable")));
        assertTrue(read(read).size() == 7 || colony(read).equals(colony(whole())), "the other part is read");
    }

    /** One thing at a time: the rest of the colony's days stay as they were. */
    @Test
    void aBrokenPieceOfAColonysDaysTakesOnlyItselfAway() throws Exception {
        CompoundTag whole = colony(whole());
        for (Consumer<CompoundTag> breaks : List.<Consumer<CompoundTag>>of(
                colony -> colony.getCompound("near").putInt("not a player", 5),
                colony -> colony.getCompound("schedule").getCompound("asked").putLong("somebody", 5),
                colony -> colony.getCompound("schedule").getCompound("wary").putLong("somebody", 5),
                colony -> colony.getCompound("schedule").getCompound("wary").putLong("5:nobody", 5),
                colony -> colony.getCompound("schedule").getCompound("wary").putLong("five:" + ALEX, 5))) {
            CompoundTag file = whole();
            breaks.accept(colony(file));
            assertEquals(whole, colony(requests(file)));
            assertTrue(kept(RequestData.NAME));
            Files.delete(folder.resolve(RequestData.NAME + ".dat.unreadable"));
        }
    }

    /** With no such number a colony would never ask for anything again. */
    @Test
    void aScheduleThatIsNoNumberBeginsAnew() throws Exception {
        CompoundTag file = whole();
        colony(file).getCompound("schedule").putDouble("due", Double.NaN);
        assertEquals(0, colony(requests(file)).getCompound("schedule").getDouble("due"));
        assertTrue(kept(RequestData.NAME));
    }

    private static CompoundTag memory() {
        CompoundTag help = new CompoundTag();
        help.putInt("count", 2);
        help.putLong("since", 3);
        help.putBoolean("tells", true);
        CompoundTag kinds = new CompoundTag();
        kinds.put("bring", help);
        CompoundTag one = new CompoundTag();
        one.put("kinds", kinds);
        CompoundTag players = new CompoundTag();
        players.put(COLONY + ":1:" + ALEX, one);
        players.put(COLONY + ":2:" + ALEX, one.copy());
        CompoundTag file = new HelpMemoryData().save(new CompoundTag(), RegistryAccess.EMPTY);
        file.put("players", players);
        return file;
    }

    static Stream<Named<Consumer<CompoundTag>>> brokenMemories() {
        String second = COLONY + ":2:" + ALEX;
        return Stream.of(of("nobody", players -> players.put("nobody", players.get(second))),
                of("somebody of no colony", players -> players.put("1@bad:1:" + ALEX, players.get(second))),
                of("no player", players -> players.put(COLONY + ":3:alex", players.get(second))),
                of("no memory", players -> players.putInt(COLONY + ":3:" + ALEX, 3)),
                of("a memory of nothing", players -> players.put(COLONY + ":3:" + ALEX, new CompoundTag())));
    }

    @ParameterizedTest
    @MethodSource("brokenMemories")
    void whatIsBrokenInTheMemoryOfHelpIsLeftOut(Consumer<CompoundTag> breaks) throws Exception {
        CompoundTag file = memory();
        breaks.accept(file.getCompound("players"));
        write(HelpMemoryData.NAME, file);
        assertEquals(memory(), open(HelpMemoryData.factory(), HelpMemoryData.NAME));
        assertTrue(kept(HelpMemoryData.NAME));
    }

    @Test
    void aMemoryWithoutItsPlayersIsKeptBeside() throws Exception {
        CompoundTag file = memory();
        file.putString("players", "all");
        write(HelpMemoryData.NAME, file);
        assertTrue(open(HelpMemoryData.factory(), HelpMemoryData.NAME).getCompound("players").isEmpty());
        assertTrue(kept(HelpMemoryData.NAME));
    }
}
