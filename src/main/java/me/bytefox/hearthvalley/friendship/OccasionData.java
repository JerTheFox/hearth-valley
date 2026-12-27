package me.bytefox.hearthvalley.friendship;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.data.DataVersions;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * What colonists did lately worth thanking them for, saved with the world in {@code data/hearthvalley_occasions.dat}.
 * Colonists are {@code colony:citizen}, what concerns one player {@code colony:citizen:player}.
 */
public final class OccasionData extends SavedData {
    public static final String NAME = "hearthvalley_occasions";
    static final int VERSION = 1;

    /** The last time something of a kind happened: the day, and its place among all that ever did. */
    record Deed(long day, long order) {
    }

    /** What had happened when the player last thanked the colonist, and how many days they had worked. */
    record Closed(long order, int worked) {
    }

    /** By the colonist for what anyone may thank for, by colonist and player for help to that player; then by kind. */
    private final Map<String, Map<String, Deed>> deeds = new HashMap<>();
    /** Days with a job, of those the colony was played, since the mod first saw the colonist at work. */
    private final Map<String, Integer> worked = new HashMap<>();
    private final Map<String, Closed> closed = new HashMap<>();
    private long order;

    public static Factory<OccasionData> factory() {
        return DataVersions.factory(NAME, VERSION, OccasionData::new, OccasionData::load);
    }

    Map<String, Deed> deeds(String key) {
        return deeds.getOrDefault(key, Map.of());
    }

    void add(String key, String kind, long day) {
        deeds.computeIfAbsent(key, k -> new HashMap<>()).put(kind, new Deed(day, ++order));
        setDirty();
    }

    int worked(String citizen) {
        return worked.getOrDefault(citizen, 0);
    }

    /** How many days the colonist had worked when any player last thanked them. */
    int thankedAt(String citizen) {
        return closed.entrySet().stream().filter(entry -> citizen(entry.getKey()).equals(citizen))
                .mapToInt(entry -> entry.getValue().worked()).max().orElse(0);
    }

    void workedADay(String citizen) {
        worked.merge(citizen, 1, Integer::sum);
        setDirty();
    }

    Closed closed(String key) {
        return closed.getOrDefault(key, new Closed(0, 0));
    }

    void close(String key, String citizen) {
        closed.put(key, new Closed(order, worked(citizen)));
        setDirty();
    }

    /** What happened before this day is let go. */
    void letGo(long before) {
        deeds.values().forEach(kinds -> kinds.values().removeIf(deed -> deed.day() < before));
        if (deeds.values().removeIf(Map::isEmpty)) {
            setDirty();
        }
    }

    void move(String from, String to) {
        if (Citizens.move(deeds, from, to) | Citizens.move(worked, from, to) | Citizens.move(closed, from, to)) {
            setDirty();
        }
    }

    void removeIf(Predicate<String> citizen) {
        Predicate<String> about = key -> citizen.test(citizen(key));
        if (deeds.keySet().removeIf(about) | worked.keySet().removeIf(citizen) | closed.keySet().removeIf(about)) {
            setDirty();
        }
    }

    /** The colonist of a key with a player or without: a player's id has no colons. */
    private static String citizen(String key) {
        return Citizens.playerOf(key).length() == 36 ? Citizens.citizenOf(key) : key;
    }

    private static OccasionData load(CompoundTag tag) {
        OccasionData data = new OccasionData();
        data.order = tag.getLong("order");
        CompoundTag all = tag.getCompound("deeds");
        for (String key : all.getAllKeys()) {
            CompoundTag kinds = all.getCompound(key);
            Map<String, Deed> read = new HashMap<>();
            for (String kind : kinds.getAllKeys()) {
                CompoundTag one = kinds.getCompound(kind);
                read.put(kind, new Deed(one.getLong("day"), one.getLong("order")));
            }
            data.deeds.put(key, read);
        }
        CompoundTag days = tag.getCompound("worked");
        days.getAllKeys().forEach(key -> data.worked.put(key, days.getInt(key)));
        CompoundTag thanked = tag.getCompound("closed");
        for (String key : thanked.getAllKeys()) {
            CompoundTag one = thanked.getCompound(key);
            data.closed.put(key, new Closed(one.getLong("order"), one.getInt("worked")));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLong("order", order);
        CompoundTag all = new CompoundTag();
        deeds.forEach((key, kinds) -> {
            CompoundTag one = new CompoundTag();
            kinds.forEach((kind, deed) -> {
                CompoundTag written = new CompoundTag();
                written.putLong("day", deed.day());
                written.putLong("order", deed.order());
                one.put(kind, written);
            });
            all.put(key, one);
        });
        tag.put("deeds", all);
        CompoundTag days = new CompoundTag();
        worked.forEach(days::putInt);
        tag.put("worked", days);
        CompoundTag thanked = new CompoundTag();
        closed.forEach((key, at) -> {
            CompoundTag one = new CompoundTag();
            one.putLong("order", at.order());
            one.putInt("worked", at.worked());
            thanked.put(key, one);
        });
        tag.put("closed", thanked);
        return DataVersions.stamp(tag, VERSION);
    }
}
