package me.bytefox.hearthvalley.bonds;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.data.DataVersions;
import me.bytefox.hearthvalley.data.OldKeys;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * How colonists get along among themselves, by pair {@code colony:first:second} (the lower id first), saved with the
 * world in {@code data/hearthvalley_bonds.dat}.
 */
public final class BondsData extends SavedData {
    public static final String NAME = "hearthvalley_bonds";
    /** Format of the saved file; raise it with a migration step in {@link #factory}. */
    static final int VERSION = 2;

    private final Map<String, Integer> pairs = new HashMap<>();
    /** Each colonist's relations by {@code colony:citizen}, built from {@link #pairs} when first asked after a change. */
    private Map<String, Map<Integer, Integer>> index;

    public static Factory<BondsData> factory() {
        return DataVersions.factory(NAME, VERSION, BondsData::new, BondsData::load,
                // 2: colonies are known by their dimension too.
                tag -> OldKeys.current().rename(tag, "pairs"));
    }

    static String pair(ColonyKey colony, int first, int second) {
        return Citizens.Pair.of(colony, first, second).toString();
    }

    int rapport(String pair) {
        return pairs.getOrDefault(pair, 0);
    }

    void set(String pair, int rapport) {
        if (rapport == 0) {
            pairs.remove(pair);
        } else {
            pairs.put(pair, rapport);
        }
        changed();
    }

    Map<String, Integer> pairs() {
        return pairs;
    }

    /** The colonist's relations with the others, by id: read many times a day, so kept as an index. */
    Map<Integer, Integer> relations(ColonyKey colony, int citizen) {
        if (index == null) {
            index = new HashMap<>();
            pairs.forEach((key, rapport) -> {
                Citizens.Pair pair = Citizens.Pair.parse(key);
                index.computeIfAbsent(pair.firstKey(), id -> new HashMap<>()).put(pair.second(), rapport);
                index.computeIfAbsent(pair.secondKey(), id -> new HashMap<>()).put(pair.first(), rapport);
            });
        }
        return index.getOrDefault(Citizens.key(colony, citizen), Map.of());
    }

    private void changed() {
        index = null;
        setDirty();
    }

    /** A colonist brought back under a new id ({@code colony:citizen} keys) keeps their bonds. */
    void move(String from, String to) {
        String colony = Citizens.colonyOf(from);
        if (!colony.equals(Citizens.colonyOf(to))) {
            return;
        }
        int before = Citizens.numberOf(from);
        int after = Citizens.numberOf(to);
        boolean moved = false;
        for (String key : List.copyOf(pairs.keySet())) {
            Citizens.Pair pair = Citizens.Pair.parse(key);
            if (!pair.colony().equals(colony)) {
                continue;
            }
            if (pair.first() == before || pair.second() == before) {
                int other = pair.first() == before ? pair.second() : pair.first();
                pairs.put(new Citizens.Pair(colony, after, other).toString(), pairs.remove(key));
                moved = true;
            }
        }
        if (moved) {
            changed();
        }
    }

    /** Pairs with a colonist gone for good ({@code colony:citizen} keys) are dropped. */
    void removeIf(Predicate<String> citizen) {
        boolean removed = pairs.keySet().removeIf(key -> {
            Citizens.Pair pair = Citizens.Pair.parse(key);
            return citizen.test(pair.firstKey()) || citizen.test(pair.secondKey());
        });
        if (removed) {
            changed();
        }
    }

    private static BondsData load(CompoundTag tag) {
        BondsData data = new BondsData();
        CompoundTag pairs = tag.getCompound("pairs");
        for (String key : pairs.getAllKeys()) {
            data.pairs.put(key, pairs.getInt(key));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag saved = new CompoundTag();
        pairs.forEach(saved::putInt);
        tag.put("pairs", saved);
        return DataVersions.stamp(tag, VERSION);
    }
}
