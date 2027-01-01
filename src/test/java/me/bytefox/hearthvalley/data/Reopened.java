package me.bytefox.hearthvalley.data;

import java.nio.file.Files;
import java.nio.file.Path;

import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;

/** A file of the mod written to the disk and opened from there as the server opens it, for the tests outside this package. */
public final class Reopened {
    private Reopened() {
    }

    public static <T extends SavedData> T open(Path folder, SavedData.Factory<T> factory, String name, CompoundTag file) throws Exception {
        CompoundTag root = NbtUtils.addCurrentDataVersion(new CompoundTag());
        root.put("data", file);
        NbtIo.writeCompressed(root, folder.resolve(name + ".dat"));
        var storage = new DimensionDataStorage(folder.toFile(), net.minecraft.util.datafix.DataFixers.getDataFixer(), RegistryAccess.EMPTY);
        return DataVersions.open(storage, folder, factory, name);
    }

    /** Whether the file as it was is kept beside the one that was read in part. */
    public static boolean kept(Path folder, String name) {
        return Files.exists(folder.resolve(name + ".dat.unreadable"));
    }
}
