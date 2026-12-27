package me.bytefox.hearthvalley.book;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.data.DataVersions;
import me.bytefox.hearthvalley.data.OldKeys;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * What a player hasn't seen yet in their book, saved with the world in {@code data/hearthvalley_book_news.dat}: by
 * {@code colony:citizen:player}, the tastes learned and whether the friendship grew a level.
 */
public final class BookNewsData extends SavedData {
    public static final String NAME = "hearthvalley_book_news";
    static final int VERSION = 2;

    private final Map<String, Set<String>> unseen = new HashMap<>();

    public static Factory<BookNewsData> factory() {
        return DataVersions.factory(NAME, VERSION, BookNewsData::new, BookNewsData::load,
                // 2: colonies are known by their dimension too.
                tag -> OldKeys.current().rename(tag, "unseen"));
    }

    Set<String> unseen(String key) {
        return Set.copyOf(unseen.getOrDefault(key, Set.of()));
    }

    void add(String key, String what) {
        if (unseen.computeIfAbsent(key, k -> new HashSet<>()).add(what)) {
            setDirty();
        }
    }

    void remove(String key, String what) {
        Set<String> set = unseen.get(key);
        if (set != null && set.remove(what)) {
            if (set.isEmpty()) {
                unseen.remove(key);
            }
            setDirty();
        }
    }

    void move(String from, String to) {
        if (Citizens.move(unseen, from, to)) {
            setDirty();
        }
    }

    void removeIf(Predicate<String> citizen) {
        if (unseen.keySet().removeIf(key -> citizen.test(Citizens.citizenOf(key)))) {
            setDirty();
        }
    }

    private static BookNewsData load(CompoundTag tag) {
        BookNewsData data = new BookNewsData();
        CompoundTag all = tag.getCompound("unseen");
        for (String key : all.getAllKeys()) {
            Set<String> set = new HashSet<>();
            all.getList(key, Tag.TAG_STRING).forEach(item -> set.add(item.getAsString()));
            data.unseen.put(key, set);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag all = new CompoundTag();
        unseen.forEach((key, set) -> {
            ListTag list = new ListTag();
            set.forEach(item -> list.add(StringTag.valueOf(item)));
            all.put(key, list);
        });
        tag.put("unseen", all);
        return DataVersions.stamp(tag, VERSION);
    }
}
