package me.bytefox.hearthvalley.recollection;

import java.util.HashMap;
import java.util.Map;

import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.data.DataVersions;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * What each village's people have remembered aloud, saved with the world in {@code data/hearthvalley_recollections.dat}. It
 * names people by their numbers in the chronicle, which nobody else ever gets. A world from before has no such file: nothing
 * was told yet.
 */
public final class RecollectionData extends SavedData {
    public static final String NAME = "hearthvalley_recollections";
    /** Format of the saved file; raise it with a migration step in {@link #factory}. */
    static final int VERSION = 1;
    /** A day long before any. */
    private static final long NEVER = -1_000_000;

    /** One village's. */
    static final class Village {
        /** The game day somebody last remembered something. */
        long last = NEVER;
        /** The calendar day each thing was told, by {@code person:what:when}. */
        final Map<String, Integer> told = new HashMap<>();
    }

    final Map<ColonyKey, Village> villages = new HashMap<>();

    public static Factory<RecollectionData> factory() {
        return DataVersions.factory(NAME, VERSION, RecollectionData::new, RecollectionData::load);
    }

    private static RecollectionData load(CompoundTag tag) {
        RecollectionData data = new RecollectionData();
        CompoundTag villages = DataVersions.compound(NAME, tag, "villages");
        for (String key : villages.getAllKeys()) {
            DataVersions.piece(NAME, "What a village has remembered", () -> {
                CompoundTag saved = DataVersions.compound(NAME, villages, key);
                Village village = new Village();
                village.last = saved.contains("last", Tag.TAG_LONG) ? saved.getLong("last") : NEVER;
                CompoundTag told = saved.getCompound("told");
                told.getAllKeys().forEach(what -> village.told.put(what, told.getInt(what)));
                data.villages.put(ColonyKey.parse(key), village);
            });
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag all = new CompoundTag();
        villages.forEach((colony, village) -> {
            CompoundTag saved = new CompoundTag();
            saved.putLong("last", village.last);
            CompoundTag told = new CompoundTag();
            village.told.forEach(told::putInt);
            saved.put("told", told);
            all.put(colony.toString(), saved);
        });
        tag.put("villages", all);
        return DataVersions.stamp(tag, VERSION);
    }
}
