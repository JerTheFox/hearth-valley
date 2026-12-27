package me.bytefox.hearthvalley.care;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.data.DataVersions;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The waits of care, saved with the world in {@code data/hearthvalley_care.dat}: a restart gives no second helping.
 * Help and words wait in game ticks, a close friend's cheer in the mod's days. What is over is dropped as new comes in.
 * Colonists are {@code colony:citizen}, a colonist with one player {@code colony:citizen:player}.
 */
public final class CareData extends SavedData {
    public static final String NAME = "hearthvalley_care";
    static final int VERSION = 1;

    /** Until when each player waits for the next help. */
    private final Map<String, Long> waits = new HashMap<>();
    /** Until when each colonist rests from helping a player. */
    private final Map<String, Long> rests = new HashMap<>();
    /** Until when each player hears no more kind words. */
    private final Map<String, Long> heard = new HashMap<>();
    /** Until when each colonist says no more of them. */
    private final Map<String, Long> said = new HashMap<>();
    /** The last day the dice were rolled for a cheer for each player. */
    private final Map<String, Long> rolled = new HashMap<>();
    /** The last day each colonist cheered a player. */
    private final Map<String, Long> cheered = new HashMap<>();
    private final Map<String, Map<String, Long>> all = Map.of("waits", waits, "rests", rests, "heard", heard, "said", said,
            "rolled", rolled, "cheered", cheered);

    public static Factory<CareData> factory() {
        return DataVersions.factory(NAME, VERSION, CareData::new, CareData::load);
    }

    boolean waits(UUID player, long now) {
        return until(waits, player.toString()) > now;
    }

    /** Game ticks until the player may be helped again. */
    long waitLeft(UUID player, long now) {
        return waits(player, now) ? until(waits, player.toString()) - now : 0;
    }

    boolean rests(String citizen, UUID player, long now) {
        return until(rests, Citizens.key(citizen, player)) > now;
    }

    /** How many colonists rest from helping this player. */
    long resting(UUID player, long now) {
        return rests.entrySet().stream().filter(rest -> Citizens.isFor(rest.getKey(), player) && rest.getValue() > now).count();
    }

    void helped(String citizen, UUID player, long now, long playerWaits, long colonistRests) {
        put(waits, player.toString(), playerWaits, now);
        put(rests, Citizens.key(citizen, player), colonistRests, now);
    }

    boolean heard(UUID player, long now) {
        return until(heard, player.toString()) > now;
    }

    boolean said(String citizen, long now) {
        return until(said, citizen) > now;
    }

    void spoke(String citizen, UUID player, long now, long playerWaits, long colonistRests) {
        put(heard, player.toString(), playerWaits, now);
        put(said, citizen, colonistRests, now);
    }

    boolean rolledOn(UUID player, long day) {
        return until(rolled, player.toString()) == day;
    }

    void rolled(UUID player, long day) {
        put(rolled, player.toString(), day, day - 1);
    }

    /** Whether the colonist cheered the player on this day or later. */
    boolean cheeredSince(String citizen, UUID player, long day) {
        return until(cheered, Citizens.key(citizen, player)) >= day;
    }

    void cheered(String citizen, UUID player, long day, int restDays) {
        put(cheered, Citizens.key(citizen, player), day, day - restDays);
    }

    private static long until(Map<String, Long> map, String key) {
        return map.getOrDefault(key, Long.MIN_VALUE);
    }

    /** Keeps the new one, and drops whatever isn't later than {@code over}. */
    private void put(Map<String, Long> map, String key, long value, long over) {
        map.values().removeIf(until -> until <= over);
        map.put(key, value);
        setDirty();
    }

    void clear() {
        all.values().forEach(Map::clear);
        setDirty();
    }

    void move(String from, String to) {
        if (Citizens.move(rests, from, to) | Citizens.move(said, from, to) | Citizens.move(cheered, from, to)) {
            setDirty();
        }
    }

    void removeIf(Predicate<String> citizen) {
        Predicate<String> about = key -> citizen.test(Citizens.citizenOf(key));
        if (rests.keySet().removeIf(about) | said.keySet().removeIf(citizen) | cheered.keySet().removeIf(about)) {
            setDirty();
        }
    }

    private static CareData load(CompoundTag tag) {
        CareData data = new CareData();
        data.all.forEach((name, map) -> {
            CompoundTag kept = tag.getCompound(name);
            kept.getAllKeys().forEach(key -> map.put(key, kept.getLong(key)));
        });
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        all.forEach((name, map) -> {
            CompoundTag kept = new CompoundTag();
            map.forEach(kept::putLong);
            tag.put(name, kept);
        });
        return DataVersions.stamp(tag, VERSION);
    }
}
