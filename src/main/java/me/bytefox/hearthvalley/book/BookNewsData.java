package me.bytefox.hearthvalley.book;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.data.DataVersions;
import me.bytefox.hearthvalley.data.OldKeys;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * What a player hasn't seen yet in their book, saved with the world in {@code data/hearthvalley_book_news.dat}: by
 * {@code colony:citizen:player}, the tastes learned and whether the friendship grew a level, each with how many days it
 * has been new.
 */
public final class BookNewsData extends SavedData {
    public static final String NAME = "hearthvalley_book_news";
    static final int VERSION = 3;

    private final Map<String, Map<String, Integer>> unseen = new HashMap<>();

    public static Factory<BookNewsData> factory() {
        return DataVersions.factory(NAME, VERSION, BookNewsData::new, BookNewsData::load,
                // 2: colonies are known by their dimension too.
                tag -> OldKeys.current().rename(tag, "unseen"),
                // 3: each has its age; what was there before begins at none.
                BookNewsData::ages);
    }

    private static void ages(CompoundTag tag) {
        CompoundTag all = DataVersions.compound(NAME, tag, "unseen");
        for (String key : List.copyOf(all.getAllKeys())) {
            CompoundTag ages = new CompoundTag();
            DataVersions.list(NAME, all, key, Tag.TAG_STRING).forEach(what -> ages.putInt(what.getAsString(), 0));
            all.put(key, ages);
        }
    }

    Set<String> unseen(String key) {
        return Set.copyOf(unseen.getOrDefault(key, Map.of()).keySet());
    }

    void add(String key, String what) {
        Integer age = unseen.computeIfAbsent(key, k -> new HashMap<>()).put(what, 0);
        if (age == null || age != 0) {
            setDirty();
        }
    }

    void remove(String key, String what) {
        Map<String, Integer> ages = unseen.get(key);
        if (ages != null && ages.remove(what) != null) {
            if (ages.isEmpty()) {
                unseen.remove(key);
            }
            setDirty();
        }
    }

    /** A day more for all of these keys; what has been new for {@code days} goes. */
    void age(Predicate<String> which, int days) {
        for (String key : List.copyOf(unseen.keySet())) {
            if (which.test(key)) {
                Map<String, Integer> ages = unseen.get(key);
                ages.replaceAll((what, age) -> age + 1);
                ages.values().removeIf(age -> age >= days);
                if (ages.isEmpty()) {
                    unseen.remove(key);
                }
                setDirty();
            }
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
        CompoundTag all = DataVersions.compound(NAME, tag, "unseen");
        for (String key : all.getAllKeys()) {
            DataVersions.piece(NAME, "What is new about a colonist", () -> {
                if (key.indexOf(':') < 0 || !Citizens.isKey(Citizens.citizenOf(key))) {
                    throw new IllegalArgumentException(key);
                }
                UUID.fromString(Citizens.playerOf(key));
                CompoundTag saved = DataVersions.compound(NAME, all, key);
                Map<String, Integer> ages = new HashMap<>();
                saved.getAllKeys().forEach(what -> DataVersions.piece(NAME, "Something new about a colonist", () -> ages.put(what, age(saved, what))));
                if (!ages.isEmpty()) {
                    data.unseen.put(key, ages);
                }
            });
        }
        return data;
    }

    private static int age(CompoundTag saved, String what) {
        if (!saved.contains(what, Tag.TAG_INT) || saved.getInt(what) < 0 || saved.getInt(what) >= BookNews.DAYS) {
            throw new IllegalArgumentException("no age: " + saved.get(what));
        }
        return saved.getInt(what);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag all = new CompoundTag();
        unseen.forEach((key, ages) -> {
            CompoundTag one = new CompoundTag();
            ages.forEach(one::putInt);
            all.put(key, one);
        });
        tag.put("unseen", all);
        return DataVersions.stamp(tag, VERSION);
    }
}
