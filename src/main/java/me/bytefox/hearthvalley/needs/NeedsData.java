package me.bytefox.hearthvalley.needs;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.data.DataVersions;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * What is kept of the colonies' needs, saved with the world in {@code data/hearthvalley_needs.dat}: since which day
 * each thing has been waiting (by {@code colony|what}) and what each player put aside, until when (game ticks).
 */
public final class NeedsData extends SavedData {
    public static final String NAME = "hearthvalley_needs";
    /** Format of the saved file; raise it with a migration step in {@link #factory}. */
    static final int VERSION = 2;

    private final Map<String, Long> waits = new HashMap<>();
    /** Until when a need is put aside, by {@code player|colony|need}. */
    private final Map<String, Long> snoozed = new HashMap<>();

    public static Factory<NeedsData> factory() {
        return DataVersions.factory(NAME, VERSION, NeedsData::new, NeedsData::load, NeedsData::daysAndPeople);
    }

    /**
     * Format 1 counted waits in game ticks from the first look at the book, which can't be told in days: they are noted
     * anew the next morning. It put all the homeless aside as one; now each is on their own.
     */
    static void daysAndPeople(CompoundTag tag) {
        tag.remove("waits");
        CompoundTag snoozed = tag.getCompound("snoozed");
        List.copyOf(snoozed.getAllKeys()).stream().filter(key -> key.endsWith("|homeless|colony")).forEach(snoozed::remove);
    }

    /** Since which day this has been waiting; today if it hasn't been noted. */
    public long since(ColonyKey colony, String what, long today) {
        return waits.getOrDefault(colony + "|" + what, today);
    }

    /** What waits in the colony this morning: what is new waits from today, what is over is let go. */
    public void waiting(ColonyKey colony, Set<String> what, long today) {
        String prefix = colony + "|";
        boolean changed = waits.keySet().removeIf(key -> key.startsWith(prefix) && !what.contains(key.substring(prefix.length())));
        for (String one : what) {
            changed |= waits.putIfAbsent(prefix + one, today) == null;
        }
        if (changed) {
            setDirty();
        }
    }

    /** Until when (game ticks) the player put the need aside; 0 if they didn't. */
    public long snoozed(UUID player, ColonyKey colony, String need) {
        return snoozed.getOrDefault(player + "|" + colony + "|" + need, 0L);
    }

    /** The player puts a need aside until then; what was put aside and is over is let go. */
    public void snooze(UUID player, ColonyKey colony, String need, long until, long now) {
        snoozed.values().removeIf(time -> time <= now);
        snoozed.put(player + "|" + colony + "|" + need, until);
        setDirty();
    }

    /** What the player put aside in the colony comes back; how much. */
    public int back(UUID player, ColonyKey colony) {
        int before = snoozed.size();
        if (snoozed.keySet().removeIf(key -> key.startsWith(player + "|" + colony + "|"))) {
            setDirty();
        }
        return before - snoozed.size();
    }

    /** A deleted colony: its waits and what was put aside of it go. */
    public void forget(ColonyKey colony) {
        if (waits.keySet().removeIf(key -> key.startsWith(colony + "|"))
                | snoozed.keySet().removeIf(key -> key.split("\\|", 3)[1].equals(colony.toString()))) {
            setDirty();
        }
    }

    /** A colonist is gone: what was put aside about them doesn't wait for whoever gets their number. */
    public void forget(ColonyKey colony, int citizen) {
        if (snoozed.keySet().removeIf(key -> {
            String[] parts = key.split("\\|", 3);
            return parts[1].equals(colony.toString()) && Need.about(parts[2], citizen);
        })) {
            setDirty();
        }
    }

    private static NeedsData load(CompoundTag tag) {
        NeedsData data = new NeedsData();
        CompoundTag waits = tag.getCompound("waits");
        waits.getAllKeys().forEach(key -> data.waits.put(key, waits.getLong(key)));
        CompoundTag snoozed = tag.getCompound("snoozed");
        snoozed.getAllKeys().forEach(key -> data.snoozed.put(key, snoozed.getLong(key)));
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag waitsTag = new CompoundTag();
        waits.forEach(waitsTag::putLong);
        tag.put("waits", waitsTag);
        CompoundTag snoozedTag = new CompoundTag();
        snoozed.forEach(snoozedTag::putLong);
        tag.put("snoozed", snoozedTag);
        return DataVersions.stamp(tag, VERSION);
    }
}
