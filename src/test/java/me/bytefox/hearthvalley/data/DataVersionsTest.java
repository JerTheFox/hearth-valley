package me.bytefox.hearthvalley.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DataVersionsTest {
    @Test
    void anOldFileIsBroughtUpToDateStepByStep() {
        CompoundTag old = new CompoundTag();
        old.putString("name", "Darcy");
        CompoundTag read = DataVersions.read("test.dat", old, 3,
                tag -> tag.putString("name", tag.getString("name") + " Abbott"),
                tag -> tag.putInt("age", 30));
        assertEquals("Darcy Abbott", read.getString("name"));
        assertEquals(30, read.getInt("age"));
        assertEquals(3, read.getInt(DataVersions.KEY));
    }

    private static final class Notes extends SavedData {
        private String text = "";

        static Factory<Notes> factory() {
            return DataVersions.factory("notes", 1, Notes::new, tag -> {
                if (tag.contains("broken")) {
                    throw new IllegalStateException("broken");
                }
                Notes notes = new Notes();
                notes.text = tag.getString("text");
                return notes;
            });
        }

        @Override
        public CompoundTag save(CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
            tag.putString("text", text);
            return DataVersions.stamp(tag, 1);
        }
    }

    private static Notes open(Path folder) {
        return DataVersions.open(new DimensionDataStorage(folder.toFile(), net.minecraft.util.datafix.DataFixers.getDataFixer(),
                net.minecraft.core.RegistryAccess.EMPTY), folder, Notes.factory(), "notes");
    }

    private static void write(Path folder, String key, String text) throws java.io.IOException {
        CompoundTag data = DataVersions.stamp(new CompoundTag(), 1);
        data.putString(key, text);
        CompoundTag file = net.minecraft.nbt.NbtUtils.addCurrentDataVersion(new CompoundTag());
        file.put("data", data);
        net.minecraft.nbt.NbtIo.writeCompressed(file, folder.resolve("notes.dat"));
    }

    private static long files(Path folder) throws java.io.IOException {
        try (var all = java.nio.file.Files.list(folder)) {
            return all.count();
        }
    }

    /** The game starts such a file anew and writes over it at the next save. */
    @Test
    void whatCannotBeReadIsKeptBesideTheNewFile(@TempDir Path folder) throws Exception {
        write(folder, "broken", "years of letters");
        byte[] old = java.nio.file.Files.readAllBytes(folder.resolve("notes.dat"));
        assertEquals("", open(folder).text);
        org.junit.jupiter.api.Assertions.assertArrayEquals(old, java.nio.file.Files.readAllBytes(folder.resolve("notes.dat.unreadable")));
        java.nio.file.Files.writeString(folder.resolve("notes.dat"), "not even a file of the game");
        assertEquals("", open(folder).text);
        assertEquals("not even a file of the game", java.nio.file.Files.readString(folder.resolve("notes.dat.unreadable2")));
    }

    @Test
    void aGoodFileOrNoneLeavesNothingBeside(@TempDir Path folder) throws Exception {
        assertEquals("", open(folder).text);
        write(folder, "text", "Darcy");
        assertEquals("Darcy", open(folder).text);
        assertEquals(1, files(folder));
    }

    @Test
    void aCurrentFileIsLeftAlone() {
        CompoundTag current = DataVersions.stamp(new CompoundTag(), 2);
        current.putString("name", "Darcy");
        DataVersions.read("test.dat", current, 2, tag -> tag.putString("name", "changed"));
        assertEquals("Darcy", current.getString("name"));
    }

    /** Nothing can turn it back, and half of it may be unknown here. */
    @Test
    void aFileFromANewerModStaysAsItIs(@TempDir Path folder) throws Exception {
        write(folder, "text", "Darcy");
        CompoundTag file = net.minecraft.nbt.NbtIo.readCompressed(folder.resolve("notes.dat"), net.minecraft.nbt.NbtAccounter.unlimitedHeap());
        DataVersions.stamp(file.getCompound("data"), 5);
        net.minecraft.nbt.NbtIo.writeCompressed(file, folder.resolve("notes.dat"));
        byte[] old = java.nio.file.Files.readAllBytes(folder.resolve("notes.dat"));
        var storage = new DimensionDataStorage(folder.toFile(), net.minecraft.util.datafix.DataFixers.getDataFixer(), net.minecraft.core.RegistryAccess.EMPTY);
        Notes notes = DataVersions.open(storage, folder, Notes.factory(), "notes");
        assertEquals("", notes.text);
        notes.setDirty();
        storage.save();
        net.neoforged.neoforge.common.IOUtilities.waitUntilIOWorkerComplete();
        org.junit.jupiter.api.Assertions.assertArrayEquals(old, java.nio.file.Files.readAllBytes(folder.resolve("notes.dat")));
        assertEquals(1, files(folder), "nothing is wrong with it: no copy");
    }

    @Test
    void aVersionThereNeverWasIsNoVersion() {
        for (int version : new int[] {-1, 0, 5}) {
            CompoundTag strange = DataVersions.stamp(new CompoundTag(), version);
            org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> DataVersions.read("test.dat", strange, 2, tag -> {
            }));
        }
    }

    /** What each part of the mod saves it reads at the next start, and nothing is said to be broken. */
    @Test
    void everyFileOfTheModOpensAgain(@TempDir Path folder) throws Exception {
        var all = me.bytefox.hearthvalley.SavedFiles.classes();
        assertTrue(all.size() >= 20, "" + all);
        for (Class<?> type : all) {
            opensAgain(folder, (SavedData.Factory<?>) type.getMethod("factory").invoke(null), (String) type.getField("NAME").get(null));
        }
    }

    private static <T extends SavedData> void opensAgain(Path folder, SavedData.Factory<T> factory, String name) throws java.io.IOException {
        var registries = net.minecraft.core.RegistryAccess.EMPTY;
        CompoundTag file = net.minecraft.nbt.NbtUtils.addCurrentDataVersion(new CompoundTag());
        file.put("data", factory.constructor().get().save(new CompoundTag(), registries));
        net.minecraft.nbt.NbtIo.writeCompressed(file, folder.resolve(name + ".dat"));
        DataVersions.open(new DimensionDataStorage(folder.toFile(), net.minecraft.util.datafix.DataFixers.getDataFixer(), registries), folder, factory, name);
        org.junit.jupiter.api.Assertions.assertFalse(java.nio.file.Files.exists(folder.resolve(name + ".dat.unreadable")), name);
    }
}
