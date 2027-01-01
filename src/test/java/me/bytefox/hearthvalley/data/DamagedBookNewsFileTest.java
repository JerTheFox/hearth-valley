package me.bytefox.hearthvalley.data;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mockStatic;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

import me.bytefox.hearthvalley.book.BookNewsData;
import me.bytefox.hearthvalley.colony.Colonies;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.level.storage.DimensionDataStorage;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;

/** What is new in the books, read from a file with something broken in it: the rest stays, and the file is kept beside. */
class DamagedBookNewsFileTest {
    private static final String PLAYER = new UUID(1, 2).toString();
    private static final String WHOLE = "1@minecraft/overworld:7:" + PLAYER;
    private static final String BROKEN = "1@minecraft/overworld:8:" + PLAYER;

    @TempDir
    private Path folder;

    private static CompoundTag file(int version, Consumer<CompoundTag> breaks) {
        CompoundTag all = new CompoundTag();
        if (version == 2) {
            ListTag what = new ListTag();
            what.add(StringTag.valueOf("#level"));
            all.put(WHOLE, what);
        } else {
            CompoundTag ages = new CompoundTag();
            ages.putInt("#level", 2);
            all.put(WHOLE, ages);
        }
        breaks.accept(all);
        CompoundTag file = new CompoundTag();
        file.putInt("formatVersion", version);
        file.put("unseen", all);
        return file;
    }

    private Path written(CompoundTag file) throws Exception {
        CompoundTag root = NbtUtils.addCurrentDataVersion(new CompoundTag());
        root.put("data", file);
        Path path = folder.resolve(BookNewsData.NAME + ".dat");
        NbtIo.writeCompressed(root, path);
        return path;
    }

    private CompoundTag open() {
        // An older file is brought up to date only when MineColonies can say which colonies there are.
        try (MockedStatic<Colonies> colonies = mockStatic(Colonies.class)) {
            colonies.when(Colonies::all).thenReturn(List.of());
            return read();
        }
    }

    private CompoundTag read() {
        var storage = new DimensionDataStorage(folder.toFile(), net.minecraft.util.datafix.DataFixers.getDataFixer(), RegistryAccess.EMPTY);
        return DataVersions.open(storage, folder, BookNewsData.factory(), BookNewsData.NAME).save(new CompoundTag(), RegistryAccess.EMPTY);
    }

    private Path kept() {
        return folder.resolve(BookNewsData.NAME + ".dat.unreadable");
    }

    private static Named<CompoundTag> of(String what, int version, Consumer<CompoundTag> breaks) {
        return Named.of(what, file(version, breaks));
    }

    private static CompoundTag age(int age) {
        CompoundTag ages = new CompoundTag();
        ages.putInt("#level", age);
        return ages;
    }

    static Stream<Named<CompoundTag>> brokenOnes() {
        return Stream.of(of("0.6.0: no list", 2, all -> all.putString(BROKEN, "broken")),
                of("0.6.0: no player", 2, all -> all.put("1@minecraft/overworld:8:bad", all.get(WHOLE).copy())),
                of("no player", 3, all -> all.put("1@minecraft/overworld:8:bad", age(1))),
                of("no colonist", 3, all -> all.put("bad", age(1))),
                of("no ages", 3, all -> all.putString(BROKEN, "broken")),
                of("an age that never ends", 3, all -> all.put(BROKEN, age(Integer.MAX_VALUE))),
                of("an age below none", 3, all -> all.put(BROKEN, age(-5))));
    }

    @ParameterizedTest
    @MethodSource("brokenOnes")
    void whatIsBrokenIsLeftOutAndTheRestStays(CompoundTag file) throws Exception {
        byte[] before = Files.readAllBytes(written(file));
        assertEquals(List.of(WHOLE), List.copyOf(open().getCompound("unseen").getAllKeys()));
        assertArrayEquals(before, Files.readAllBytes(kept()));
    }

    /** How far the chronicle was read, by seasons as a 0.7 build had it: that of one player can't be made out. */
    @Test
    void whatCantBeReadOfTheChronicleIsLeftOut() throws Exception {
        CompoundTag file = file(4, all -> { });
        CompoundTag read = new CompoundTag();
        read.putInt("1@minecraft/overworld:" + PLAYER, 3);
        read.putString("2@minecraft/overworld:" + PLAYER, "broken");
        file.put("read", read);
        written(file);
        CompoundTag saved = open();
        assertEquals("{}", saved.getCompound("read").toString());
        assertEquals(List.of("1@minecraft/overworld:" + PLAYER), List.copyOf(saved.getCompound("readSeasons").getAllKeys()));
        assertEquals(true, Files.exists(kept()));
    }

    @Test
    void aWholeFileOfEitherVersionIsReadWhole() throws Exception {
        written(file(3, all -> { }));
        assertEquals(2, open().getCompound("unseen").getCompound(WHOLE).getInt("#level"));
        written(file(2, all -> { }));
        assertEquals("{\"#level\":0}", open().getCompound("unseen").getCompound(WHOLE).toString());
        assertFalse(Files.exists(kept()));
    }
}
