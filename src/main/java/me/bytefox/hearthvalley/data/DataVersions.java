package me.bytefox.hearthvalley.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Format versions of the mod's saved files: each file says which version wrote it, and an older
 * one is brought up to date step by step when read. A file without a version is version 1, the format
 * from before versions existed.
 */
public final class DataVersions {
    public static final String KEY = "formatVersion";
    /**
     * Files to be left as they are on disk: of a newer mod, or met in an old format while MineColonies couldn't say where
     * the colonies are. Server thread only.
     */
    private static final Set<String> POSTPONED = new HashSet<>();
    /** Files opened as they are on disk and not read: what the mod has instead is empty. Server thread only. */
    private static final Set<String> UNREAD = new HashSet<>();
    /** Files that were on disk and couldn't be read at all when opened: the game began them anew. Server thread only. */
    private static final Set<String> LOST = new HashSet<>();
    /** Files read without trouble since they were asked for. Server thread only. */
    private static final Set<String> READ = new HashSet<>();
    /** Of those, the ones with something in them that couldn't be read. Server thread only. */
    private static final Set<String> DAMAGED = new HashSet<>();

    /** One step of a migration: changes a tag of version {@code n} into version {@code n + 1}, in place. */
    @FunctionalInterface
    public interface Step {
        void apply(CompoundTag tag);
    }

    private DataVersions() {
    }

    /**
     * The tag brought up to {@code current}: {@code steps[0]} turns version 1 into 2, and so on.
     *
     * @throws IllegalArgumentException for a version there never was, or of a newer mod: nothing can turn it back
     */
    public static CompoundTag read(String name, CompoundTag tag, int current, Step... steps) {
        int version = tag.contains(KEY) ? tag.getInt(KEY) : 1;
        if (version < 1 || version > current) {
            throw new IllegalArgumentException(name + " is of format " + version + ", this mod reads 1 to " + current);
        }
        for (int v = version; v < current; v++) {
            steps[v - 1].apply(tag);
        }
        tag.putInt(KEY, current);
        return tag;
    }

    /**
     * How the game makes and reads one of the mod's files: an older one goes through {@code steps} and is saved again
     * in today's format, so it is brought up to date once. Open it with {@link #open}.
     */
    public static <T extends SavedData> SavedData.Factory<T> factory(String name, int current, Supplier<T> create,
                                                                      Function<CompoundTag, T> load, Step... steps) {
        return new SavedData.Factory<>(create, (tag, registries) -> {
            if (tag.getInt(KEY) > current) {
                HearthValley.LOGGER.error("{} was saved by a newer version of the mod (format {}, this one reads {}): it stays as it is, "
                        + "and what the mod would keep there now is lost when the server stops", name, tag.getInt(KEY), current);
                POSTPONED.add(name);
                READ.add(name);
                return create.get();
            }
            boolean old = !tag.contains(KEY) || tag.getInt(KEY) < current;
            if (old && !OldKeys.current().known()) {
                POSTPONED.add(name);
                READ.add(name);
                return create.get();
            }
            T data = load.apply(read(name, tag, current, steps));
            if (old) {
                data.setDirty();
            }
            READ.add(name);
            return data;
        }, null);
    }

    /** Something in the file being read can't be: the rest of it is used, and the file as it was is kept beside. */
    public static void damaged(String name) {
        DAMAGED.add(name);
    }

    /** What the file always has under the key, a list of this type; without it the file is {@link #damaged}, and there is nothing in it. */
    public static ListTag list(String name, CompoundTag tag, String key, int type) {
        if (!(tag.get(key) instanceof ListTag list && (list.isEmpty() || list.getElementType() == type))) {
            damaged(name);
        }
        return tag.getList(key, type);
    }

    /** The same for a compound. */
    public static CompoundTag compound(String name, CompoundTag tag, String key) {
        if (!tag.contains(key, Tag.TAG_COMPOUND)) {
            damaged(name);
        }
        return tag.getCompound(key);
    }

    /** Reads one piece of the file; one that can't be is left out, and the file is {@link #damaged}. */
    public static void piece(String name, String what, Runnable read) {
        try {
            read.run();
        } catch (RuntimeException e) {
            HearthValley.LOGGER.warn("{} in {} can't be read and is left out: {}", what, name, e.toString());
            damaged(name);
        }
    }

    /**
     * Opens one of the mod's files. One of a newer mod, or one that can't be brought up to date now, stays as it is on disk:
     * the storage keeps an empty stand-in that never changes and so is never saved, and the mod works with another, for this run only. For one
     * that can't be read at all the game starts anew and writes over it: what was there is kept beside it, as with one
     * read but in part ({@link #damaged}).
     */
    public static <T extends SavedData> T open(MinecraftServer server, SavedData.Factory<T> factory, String name) {
        return open(server.overworld().getDataStorage(), server.getWorldPath(LevelResource.ROOT).resolve("data"), factory, name);
    }

    static <T extends SavedData> T open(DimensionDataStorage storage, Path folder, SavedData.Factory<T> factory, String name) {
        Path file = folder.resolve(name + ".dat");
        boolean there = Files.exists(file);
        READ.remove(name);
        DAMAGED.remove(name);
        T data = storage.computeIfAbsent(factory, name);
        boolean read = READ.remove(name);
        if (there && (DAMAGED.remove(name) || !read)) {
            keep(file, read);
        }
        if (there && !read) {
            LOST.add(name);
        } else {
            LOST.remove(name);
        }
        if (POSTPONED.remove(name)) {
            UNREAD.add(name);
            return factory.constructor().get();
        }
        UNREAD.remove(name);
        return data;
    }

    /** Whether the file is on disk but wasn't read when last opened: its emptiness in this run says nothing. */
    public static boolean unread(String name) {
        return UNREAD.contains(name);
    }

    /** Whether the file was on disk but couldn't be read at all when last opened, and was begun anew: what was in it may still be put back. */
    public static boolean lost(String name) {
        return LOST.contains(name);
    }

    private static void keep(Path file, boolean inPart) {
        try {
            Path copy = file.resolveSibling(file.getFileName() + ".unreadable");
            for (int n = 2; Files.exists(copy); n++) {
                copy = file.resolveSibling(file.getFileName() + ".unreadable" + n);
            }
            Files.copy(file, copy);
            HearthValley.LOGGER.error("{} can't be read{}; the old one is kept as {}", file.getFileName(),
                    inPart ? " whole, so the mod goes on without a part of it" : ", so the mod starts it anew", copy.getFileName());
        } catch (IOException e) {
            HearthValley.LOGGER.error("{} can't be read, and couldn't be copied before the mod writes over it", file.getFileName(), e);
        }
    }

    /** Marks a tag being saved with its format version. */
    public static CompoundTag stamp(CompoundTag tag, int current) {
        tag.putInt(KEY, current);
        return tag;
    }
}
