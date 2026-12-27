package me.bytefox.hearthvalley.colony;

import me.bytefox.hearthvalley.data.DataVersions;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;

/** The mod's day count, saved with the world in {@code data/hearthvalley_days.dat}. */
public final class GameDaysData extends SavedData {
    public static final String NAME = "hearthvalley_days";
    /** Format of the saved file; raise it with a migration step in {@link DataVersions#read}. */
    static final int VERSION = 1;

    private boolean started;
    private long today;
    private long lastWorldDay;

    public static Factory<GameDaysData> factory() {
        return DataVersions.factory(NAME, VERSION, GameDaysData::new, GameDaysData::load);
    }

    boolean started() {
        return started;
    }

    long today() {
        return today;
    }

    long lastWorldDay() {
        return lastWorldDay;
    }

    void set(long today, long lastWorldDay) {
        this.started = true;
        this.today = today;
        this.lastWorldDay = lastWorldDay;
        setDirty();
    }

    private static GameDaysData load(CompoundTag tag) {
        GameDaysData data = new GameDaysData();
        if (tag.contains("today")) {
            data.started = true;
            data.today = tag.getLong("today");
            data.lastWorldDay = tag.getLong("lastWorldDay");
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        if (started) {
            tag.putLong("today", today);
            tag.putLong("lastWorldDay", lastWorldDay);
        }
        return DataVersions.stamp(tag, VERSION);
    }
}
