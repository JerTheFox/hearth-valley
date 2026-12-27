package me.bytefox.hearthvalley.village;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.data.DataVersions;
import me.bytefox.hearthvalley.data.OldKeys;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Each colony's cohesion at the start of the day, to tell which way it goes; when each colonist was first seen and when
 * their loneliness was last news; whom the mayors talked with lately. Saved in {@code data/hearthvalley_village.dat}.
 */
public final class VillageData extends SavedData {
    public static final String NAME = "hearthvalley_village";
    /** Format of the saved file; raise it with a migration step in {@link #factory}. */
    static final int VERSION = 2;

    private final Map<ColonyKey, Integer> yesterday = new HashMap<>();
    /** The day each colonist was first seen, by {@code colony:citizen}: a newcomer has a few days to settle in. */
    private final Map<String, Long> seen = new HashMap<>();
    /** The day each colonist's loneliness last went into the feed. */
    private final Map<String, Long> lonelyNews = new HashMap<>();
    /** The day the mod first looked at each colony. */
    private final Map<ColonyKey, Long> colonies = new HashMap<>();
    /**
     * Whom the colony's mayors talked with on each of the last days one of them played, by citizen id, today last. Those
     * who are gone stay as {@link #GONE}: the talk happened, and a newcomer with their id has nothing to do with it.
     */
    private final Map<ColonyKey, List<List<Integer>>> talks = new HashMap<>();
    static final int GONE = -1;

    public static Factory<VillageData> factory() {
        return DataVersions.factory(NAME, VERSION, VillageData::new, VillageData::load,
                // 2: colonies are known by their dimension too.
                tag -> OldKeys.current().rename(tag, "cohesion", "seen", "lonelyNews", "colonies"));
    }

    /** A deleted colony: its cohesion, its colonists' first days and lonely news go. */
    void forget(ColonyKey colony) {
        boolean gone = yesterday.remove(colony) != null | colonies.remove(colony) != null | talks.remove(colony) != null
                | seen.keySet().removeIf(key -> Citizens.isIn(key, colony)) | lonelyNews.keySet().removeIf(key -> Citizens.isIn(key, colony));
        if (gone) {
            setDirty();
        }
    }

    /** A colonist brought back, or a dead one's data parked under a free key. */
    void move(String from, String to) {
        if (Citizens.move(seen, from, to) | Citizens.move(lonelyNews, from, to)
                | renumber(key -> key.equals(from) ? to : key)) {
            setDirty();
        }
    }

    /** Colonists gone for good: a stranger with an id of theirs is a newcomer. */
    void removeIf(Predicate<String> citizen) {
        if (seen.keySet().removeIf(citizen) | lonelyNews.keySet().removeIf(citizen)
                | renumber(key -> citizen.test(key) ? "" : key)) {
            setDirty();
        }
    }

    /** Colonists the mayors talked with under other keys now; a key that is no citizen's id is someone gone. */
    private boolean renumber(Function<String, String> key) {
        boolean changed = false;
        for (Map.Entry<ColonyKey, List<List<Integer>>> colony : talks.entrySet()) {
            for (List<Integer> day : colony.getValue()) {
                for (int i = 0; i < day.size(); i++) {
                    int id = day.get(i);
                    if (id == GONE) {
                        continue;
                    }
                    String before = Citizens.key(colony.getKey(), id);
                    String now = key.apply(before);
                    if (!now.equals(before)) {
                        // One parked under a number below zero is nobody's either.
                        day.set(i, Citizens.isIn(now, colony.getKey()) ? Math.max(GONE, Citizens.numberOf(now)) : GONE);
                        changed = true;
                    }
                }
            }
        }
        return changed;
    }

    /** The days of the colony's talks, today last; there is always a today. */
    List<List<Integer>> talks(ColonyKey colony) {
        return talks.computeIfAbsent(colony, key -> new ArrayList<>(List.of(new ArrayList<>())));
    }

    /** A new day of talks begins; only the last {@code keep} days stay. */
    void newTalkDay(ColonyKey colony, int keep) {
        List<List<Integer>> days = talks(colony);
        days.add(new ArrayList<>());
        while (days.size() > keep) {
            days.removeFirst();
        }
        setDirty();
    }

    /** The colony's cohesion when the day began; null before the first day the mod saw. */
    Integer yesterday(ColonyKey colony) {
        return yesterday.get(colony);
    }

    void put(ColonyKey colony, int cohesion) {
        yesterday.put(colony, cohesion);
        setDirty();
    }

    /** The day the colonist was first seen; today if this is the first time. */
    long firstSeen(String colonist, long today) {
        Long day = seen.get(colonist);
        if (day == null) {
            seen.put(colonist, today);
            setDirty();
            return today;
        }
        return day;
    }

    /** The day the mod first looked at the colony; today if this is the first time. */
    long colonyFirstSeen(ColonyKey colony, long today) {
        Long day = colonies.get(colony);
        if (day == null) {
            colonies.put(colony, today);
            setDirty();
            return today;
        }
        return day;
    }

    /** The day the colonist's loneliness last went into the feed, or null. */
    Long lonelyNews(String colonist) {
        return lonelyNews.get(colonist);
    }

    void lonelyNews(String colonist, long day) {
        lonelyNews.put(colonist, day);
        setDirty();
    }

    private static VillageData load(CompoundTag tag) {
        VillageData data = new VillageData();
        CompoundTag saved = tag.getCompound("cohesion");
        saved.getAllKeys().forEach(key -> data.yesterday.put(ColonyKey.parse(key), saved.getInt(key)));
        CompoundTag seen = tag.getCompound("seen");
        seen.getAllKeys().forEach(key -> data.seen.put(key, seen.getLong(key)));
        CompoundTag news = tag.getCompound("lonelyNews");
        news.getAllKeys().forEach(key -> data.lonelyNews.put(key, news.getLong(key)));
        CompoundTag colonies = tag.getCompound("colonies");
        colonies.getAllKeys().forEach(key -> data.colonies.put(ColonyKey.parse(key), colonies.getLong(key)));
        CompoundTag talks = tag.getCompound("talks");
        for (String key : talks.getAllKeys()) {
            List<List<Integer>> days = new ArrayList<>();
            for (Tag day : talks.getList(key, Tag.TAG_INT_ARRAY)) {
                List<Integer> ids = new ArrayList<>();
                for (int id : ((IntArrayTag) day).getAsIntArray()) {
                    ids.add(id);
                }
                days.add(ids);
            }
            if (!days.isEmpty()) {
                data.talks.put(ColonyKey.parse(key), days);
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag saved = new CompoundTag();
        yesterday.forEach((colony, cohesion) -> saved.putInt(colony.toString(), cohesion));
        tag.put("cohesion", saved);
        CompoundTag seenTag = new CompoundTag();
        seen.forEach(seenTag::putLong);
        tag.put("seen", seenTag);
        CompoundTag news = new CompoundTag();
        lonelyNews.forEach(news::putLong);
        tag.put("lonelyNews", news);
        CompoundTag coloniesTag = new CompoundTag();
        colonies.forEach((colony, day) -> coloniesTag.putLong(colony.toString(), day));
        tag.put("colonies", coloniesTag);
        CompoundTag talksTag = new CompoundTag();
        talks.forEach((colony, days) -> {
            ListTag list = new ListTag();
            days.forEach(day -> list.add(new IntArrayTag(day)));
            talksTag.put(colony.toString(), list);
        });
        tag.put("talks", talksTag);
        return DataVersions.stamp(tag, VERSION);
    }
}
