package me.bytefox.hearthvalley.talk;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.data.DataVersions;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * How many times today each thing with a daily limit was done in talks, by {@code colony:citizen:player|what}; another day
 * starts it over. Saved with the world in {@code data/hearthvalley_talks.dat}.
 */
public final class TalkData extends SavedData {
    public static final String NAME = "hearthvalley_talks";
    /** Format of the saved file; raise it with a migration step in {@link #factory}. */
    static final int VERSION = 1;

    private long day;
    private final Map<String, Integer> done = new HashMap<>();

    public static Factory<TalkData> factory() {
        return DataVersions.factory(NAME, VERSION, TalkData::new, TalkData::load);
    }

    int today(String key, long today) {
        return today == day ? done.getOrDefault(key, 0) : 0;
    }

    /** Once more; how many times that makes today. */
    int count(String key, long today) {
        if (today != day) {
            done.clear();
            day = today;
        }
        setDirty();
        return done.merge(key, 1, Integer::sum);
    }

    /** As if it hadn't been today. */
    void forget(String key) {
        done.remove(key);
        setDirty();
    }

    void move(String from, String to) {
        if (Citizens.move(done, from, to)) {
            setDirty();
        }
    }

    void removeIf(Predicate<String> citizen) {
        if (done.keySet().removeIf(key -> citizen.test(Citizens.citizenOf(key)))) {
            setDirty();
        }
    }

    private static TalkData load(CompoundTag tag) {
        TalkData data = new TalkData();
        data.day = tag.getLong("day");
        CompoundTag done = tag.getCompound("done");
        done.getAllKeys().forEach(key -> data.done.put(key, done.getInt(key)));
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putLong("day", day);
        CompoundTag saved = new CompoundTag();
        done.forEach(saved::putInt);
        tag.put("done", saved);
        return DataVersions.stamp(tag, VERSION);
    }
}
