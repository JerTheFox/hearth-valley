package me.bytefox.hearthvalley.growth;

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
 * The colonists who grew up: the game day they did and the mayors they have greeted since, by {@code colony:citizen};
 * saved with the world in {@code data/hearthvalley_growth.dat}.
 */
public final class GrowthData extends SavedData {
    public static final String NAME = "hearthvalley_growth";
    /** Format of the saved file; raise it with a migration step in {@link #factory}. */
    static final int VERSION = 2;

    private final Map<String, Long> grown = new HashMap<>();
    private final Map<String, Set<String>> greeted = new HashMap<>();

    public static Factory<GrowthData> factory() {
        return DataVersions.factory(NAME, VERSION, GrowthData::new, GrowthData::load,
                // 2: colonies are known by their dimension too.
                tag -> OldKeys.current().rename(tag, "grown"));
    }

    Long grownOn(String citizen) {
        return grown.get(citizen);
    }

    void grew(String citizen, long day) {
        grown.put(citizen, day);
        greeted.remove(citizen);
        setDirty();
    }

    /** Marks the mayor greeted; false if they already were. */
    boolean greet(String citizen, String player) {
        boolean first = greeted.computeIfAbsent(citizen, key -> new HashSet<>()).add(player);
        if (first) {
            setDirty();
        }
        return first;
    }

    void move(String from, String to) {
        if (Citizens.move(grown, from, to) | Citizens.move(greeted, from, to)) {
            setDirty();
        }
    }

    void removeIf(Predicate<String> citizen) {
        boolean removed = grown.keySet().removeIf(citizen);
        removed |= greeted.keySet().removeIf(citizen);
        if (removed) {
            setDirty();
        }
    }

    private static GrowthData load(CompoundTag tag) {
        GrowthData data = new GrowthData();
        CompoundTag all = tag.getCompound("grown");
        for (String key : all.getAllKeys()) {
            CompoundTag one = all.getCompound(key);
            data.grown.put(key, one.getLong("day"));
            Set<String> players = new HashSet<>();
            one.getList("greeted", Tag.TAG_STRING).forEach(player -> players.add(player.getAsString()));
            data.greeted.put(key, players);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag all = new CompoundTag();
        grown.forEach((key, day) -> {
            CompoundTag one = new CompoundTag();
            one.putLong("day", day);
            ListTag players = new ListTag();
            greeted.getOrDefault(key, Set.of()).forEach(player -> players.add(StringTag.valueOf(player)));
            one.put("greeted", players);
            all.put(key, one);
        });
        tag.put("grown", all);
        return DataVersions.stamp(tag, VERSION);
    }
}
