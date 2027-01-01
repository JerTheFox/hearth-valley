package me.bytefox.hearthvalley.book;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.data.DataVersions;
import me.bytefox.hearthvalley.data.OldKeys;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * What a player hasn't seen yet in their book, saved with the world in {@code data/hearthvalley_book_news.dat}: by
 * {@code colony:citizen:player}, the tastes learned and whether the friendship grew a level, each with how many days it
 * has been new; and by {@code colony:player}, how far they have read the
 * chronicle: the last day of the last season whose end they have read of. Not the season, for its number changes with its length.
 */
public final class BookNewsData extends SavedData {
    public static final String NAME = "hearthvalley_book_news";
    static final int VERSION = 5;

    private final Map<String, Map<String, Integer>> unseen = new HashMap<>();
    private final Map<String, Integer> read = new HashMap<>();
    /** The same as a 0.7 build saved it, by the season counted from the first spring, until it is known how long one is. */
    private final Map<String, Integer> seasons = new HashMap<>();

    public static Factory<BookNewsData> factory() {
        return DataVersions.factory(NAME, VERSION, BookNewsData::new, BookNewsData::load,
                // 2: colonies are known by their dimension too.
                tag -> OldKeys.current().rename(tag, "unseen"),
                // 3: each has its age; what was there before begins at none.
                BookNewsData::ages,
                // 4: how far the chronicle has been read, by nobody yet.
                tag -> tag.put("read", new CompoundTag()),
                // 5: that by days. How many a season has isn't in the file: see #seasonDays.
                tag -> {
                    tag.put("readSeasons", DataVersions.compound(NAME, tag, "read"));
                    tag.put("read", new CompoundTag());
                });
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

    int read(String key) {
        return read.getOrDefault(key, -1);
    }

    /** What was saved as seasons is turned into days. */
    void seasonDays(int days) {
        if (!seasons.isEmpty()) {
            seasons.forEach((key, season) -> read.merge(key, (season + 1) * days - 1, Math::max));
            seasons.clear();
            setDirty();
        }
    }

    /** Never back: somebody may look at an older one later. */
    void read(String key, int day) {
        if (day > read(key)) {
            read.put(key, day);
            setDirty();
        }
    }

    void forget(ColonyKey colony) {
        if (read.keySet().removeIf(key -> Citizens.isIn(key, colony)) | seasons.keySet().removeIf(key -> Citizens.isIn(key, colony))) {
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
        reads(DataVersions.compound(NAME, tag, "read"), data.read);
        if (tag.contains("readSeasons")) {
            reads(DataVersions.compound(NAME, tag, "readSeasons"), data.seasons);
        }
        return data;
    }

    private static void reads(CompoundTag saved, Map<String, Integer> read) {
        for (String key : saved.getAllKeys()) {
            DataVersions.piece(NAME, "How far a player has read the chronicle", () -> {
                ColonyKey.parse(Citizens.colonyOf(key));
                UUID.fromString(Citizens.playerOf(key));
                if (!saved.contains(key, Tag.TAG_INT)) {
                    throw new IllegalArgumentException("no number: " + saved.get(key));
                }
                read.put(key, saved.getInt(key));
            });
        }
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
        CompoundTag days = new CompoundTag();
        read.forEach(days::putInt);
        tag.put("read", days);
        if (!seasons.isEmpty()) {
            CompoundTag waiting = new CompoundTag();
            seasons.forEach(waiting::putInt);
            tag.put("readSeasons", waiting);
        }
        return DataVersions.stamp(tag, VERSION);
    }
}
