package me.bytefox.hearthvalley.personality;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.data.DataVersions;
import me.bytefox.hearthvalley.data.OldKeys;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;

/** Colonists' characters, saved with the world in {@code data/hearthvalley_personalities.dat}. */
public final class PersonalityData extends SavedData {
    public static final String NAME = "hearthvalley_personalities";
    /** Format of the saved file; raise it with a migration step in {@link #factory}. */
    static final int VERSION = 2;

    /** Archetype id by colonist key, {@code colonyId:citizenId}. Server thread only. */
    private final Map<String, String> archetypes = new HashMap<>();

    public static Factory<PersonalityData> factory() {
        return DataVersions.factory(NAME, VERSION, PersonalityData::new, PersonalityData::load,
                // 2: colonies are known by their dimension too.
                tag -> OldKeys.current().rename(tag, "archetypes"));
    }

    public String get(String key) {
        return archetypes.get(key);
    }

    void put(String key, String archetype) {
        archetypes.put(key, archetype);
        setDirty();
    }

    void move(String from, String to) {
        if (Citizens.move(archetypes, from, to)) {
            setDirty();
        }
    }

    void removeIf(Predicate<String> key) {
        if (archetypes.keySet().removeIf(key)) {
            setDirty();
        }
    }

    private static PersonalityData load(CompoundTag tag) {
        PersonalityData data = new PersonalityData();
        CompoundTag characters = tag.getCompound("archetypes");
        for (String key : characters.getAllKeys()) {
            data.archetypes.put(key, characters.getString(key));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag characters = new CompoundTag();
        archetypes.forEach(characters::putString);
        tag.put("archetypes", characters);
        return DataVersions.stamp(tag, VERSION);
    }
}
