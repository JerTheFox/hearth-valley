package me.bytefox.hearthvalley.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

import me.bytefox.hearthvalley.feed.FeedData;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.storage.DimensionDataStorage;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** One entry of the feed is broken: the others are read, and the file as it was is kept before the game writes over it. */
class DamagedFeedFileTest {
    @TempDir
    private Path folder;

    private static CompoundTag entry(String kind, String... names) {
        CompoundTag tag = new CompoundTag();
        tag.putString("kind", kind);
        tag.putLong("day", 3);
        tag.putString("colony", "1@minecraft/overworld");
        ListTag citizens = new ListTag();
        citizens.add(IntTag.valueOf(1));
        tag.put("citizens", citizens);
        ListTag all = new ListTag();
        Stream.of(names).forEach(name -> all.add(StringTag.valueOf(name)));
        tag.put("names", all);
        return tag;
    }

    private static CompoundTag whole() {
        CompoundTag file = new FeedData().save(new CompoundTag(), RegistryAccess.EMPTY);
        ListTag entries = new ListTag();
        entries.addAll(List.of(entry("death", "Old Tom"), entry("birth.many", "3"), entry("raid"), entry("milestone.friend.many", "Ann", "Alex", "4"),
                entry("a_kind_of_tomorrow", "Leaf")));
        file.put("entries", entries);
        return file;
    }

    private CompoundTag open(CompoundTag file) throws Exception {
        CompoundTag root = NbtUtils.addCurrentDataVersion(new CompoundTag());
        root.put("data", file);
        NbtIo.writeCompressed(root, folder.resolve(FeedData.NAME + ".dat"));
        var storage = new DimensionDataStorage(folder.toFile(), net.minecraft.util.datafix.DataFixers.getDataFixer(), RegistryAccess.EMPTY);
        return DataVersions.open(storage, folder, FeedData.factory(), FeedData.NAME).save(new CompoundTag(), RegistryAccess.EMPTY);
    }

    private static List<String> kinds(CompoundTag file) {
        return file.getList("entries", Tag.TAG_COMPOUND).stream().map(one -> ((CompoundTag) one).getString("kind")).toList();
    }

    private boolean kept() {
        return Files.exists(folder.resolve(FeedData.NAME + ".dat.unreadable"));
    }

    @Test
    void aWholeFileIsReadWholeWithWhatTheModDoesntKnow() throws Exception {
        CompoundTag file = whole();
        assertEquals(file, open(file.copy()));
        assertFalse(kept());
    }

    private static Named<Consumer<CompoundTag>> of(String what, Consumer<CompoundTag> breaks) {
        return Named.of(what, breaks);
    }

    static Stream<Named<Consumer<CompoundTag>>> brokenOnes() {
        return Stream.of(of("a colony there can't be", one -> one.putString("colony", "broken")),
                of("no colony", one -> one.remove("colony")),
                of("no kind", one -> one.remove("kind")),
                of("no day", one -> one.remove("day")),
                of("no names", one -> one.remove("names")),
                of("the colonists are no list", one -> one.putString("citizens", "all")),
                of("the count is no number", one -> count(one, "?")),
                of("the count is none", one -> count(one, "0")),
                of("the count is lost", one -> one.put("names", new ListTag())),
                of("the count can't grow", one -> count(one, String.valueOf(Integer.MAX_VALUE))));
    }

    private static void count(CompoundTag one, String count) {
        ListTag names = new ListTag();
        names.add(StringTag.valueOf(count));
        one.put("names", names);
    }

    @ParameterizedTest
    @MethodSource("brokenOnes")
    void aBrokenEntryIsLeftOutAndTheOthersStay(Consumer<CompoundTag> breaks) throws Exception {
        CompoundTag file = whole();
        breaks.accept(file.getList("entries", Tag.TAG_COMPOUND).getCompound(1));
        assertEquals(List.of("death", "raid", "milestone.friend.many", "a_kind_of_tomorrow"), kinds(open(file)));
        assertTrue(kept());
    }

    @Test
    void aFileWithoutEntriesIsKept() throws Exception {
        CompoundTag file = whole();
        file.putString("entries", "gone");
        assertEquals(List.of(), kinds(open(file)));
        assertTrue(kept());
    }
}
