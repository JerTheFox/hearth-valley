package me.bytefox.hearthvalley.feed;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import me.bytefox.hearthvalley.api.FeedEntry;
import me.bytefox.hearthvalley.calendar.CalendarTable;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.data.DataVersions;
import me.bytefox.hearthvalley.data.OldKeys;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

/** The colonies' feeds, oldest first, saved with the world in {@code data/hearthvalley_feed.dat}. */
public final class FeedData extends SavedData {
    public static final String NAME = "hearthvalley_feed";
    /** Format of the saved file; raise it with a migration step in {@link #factory}. */
    static final int VERSION = 2;

    private final Map<ColonyKey, List<FeedEntry>> entries = new HashMap<>();

    public static Factory<FeedData> factory() {
        return DataVersions.factory(NAME, VERSION, FeedData::new, FeedData::load,
                // 2: colonies are known by their dimension too.
                FeedData::withDimensions);
    }

    List<FeedEntry> entries(ColonyKey colony) {
        return entries.getOrDefault(colony, List.of());
    }

    /** A deleted colony's news goes. */
    void forget(ColonyKey colony) {
        if (entries.remove(colony) != null) {
            setDirty();
        }
    }

    void add(ColonyKey colony, FeedEntry entry) {
        entries.computeIfAbsent(colony, key -> new ArrayList<>()).add(entry);
        setDirty();
    }

    void replace(ColonyKey colony, FeedEntry old, FeedEntry entry) {
        List<FeedEntry> news = entries.get(colony);
        news.set(news.indexOf(old), entry);
        setDirty();
    }

    void removeIf(Predicate<FeedEntry> old) {
        for (List<FeedEntry> news : entries.values()) {
            if (news.removeIf(old)) {
                setDirty();
            }
        }
    }

    private static void withDimensions(CompoundTag tag) {
        OldKeys keys = OldKeys.current();
        for (Tag entry : tag.getList("entries", Tag.TAG_COMPOUND)) {
            CompoundTag saved = (CompoundTag) entry;
            saved.putString("colony", keys.colony(saved.getInt("colony")).toString());
        }
    }

    private static FeedData load(CompoundTag tag) {
        FeedData data = new FeedData();
        for (Tag element : DataVersions.list(NAME, tag, "entries", Tag.TAG_COMPOUND)) {
            DataVersions.piece(NAME, "A piece of news", () -> {
                FeedEntry entry = entry((CompoundTag) element);
                if (!entry.kind().equals("holiday." + CalendarTable.YEAR_END)) {
                    data.entries.computeIfAbsent(entry.colony(), key -> new ArrayList<>()).add(entry);
                }
            });
        }
        return data;
    }

    private static FeedEntry entry(CompoundTag saved) {
        if (saved.getString("kind").isEmpty() || !saved.contains("day", Tag.TAG_ANY_NUMERIC)) {
            throw new IllegalArgumentException("no kind or day");
        }
        List<Integer> citizens = list(saved, "citizens", Tag.TAG_INT).stream().map(id -> ((IntTag) id).getAsInt()).toList();
        List<String> names = list(saved, "names", Tag.TAG_STRING).stream().map(Tag::getAsString).toList();
        FeedEntry entry = new FeedEntry(saved.getString("kind"), saved.getLong("day"), ColonyKey.parse(saved.getString("colony")), citizens, names);
        Feed.number(entry);
        return entry;
    }

    private static ListTag list(CompoundTag saved, String key, int type) {
        if (saved.get(key) instanceof ListTag list && (list.isEmpty() || list.getElementType() == type)) {
            return list;
        }
        throw new IllegalArgumentException("no " + key);
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        entries.forEach((colony, news) -> news.forEach(entry -> {
            CompoundTag saved = new CompoundTag();
            saved.putString("kind", entry.kind());
            saved.putLong("day", entry.day());
            saved.putString("colony", colony.toString());
            ListTag citizens = new ListTag();
            entry.citizens().forEach(id -> citizens.add(IntTag.valueOf(id)));
            saved.put("citizens", citizens);
            ListTag names = new ListTag();
            entry.names().forEach(name -> names.add(StringTag.valueOf(name)));
            saved.put("names", names);
            list.add(saved);
        }));
        tag.put("entries", list);
        return DataVersions.stamp(tag, VERSION);
    }
}
