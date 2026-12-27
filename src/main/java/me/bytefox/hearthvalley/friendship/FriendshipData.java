package me.bytefox.hearthvalley.friendship;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Predicate;

import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.data.DataVersions;
import me.bytefox.hearthvalley.data.OldKeys;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;

/** Friendships of colonists with players, saved with the world in {@code data/hearthvalley_friendship.dat}. */
public final class FriendshipData extends SavedData {
    public static final String NAME = "hearthvalley_friendship";
    static final int VERSION = 2;

    /** By {@code colonyId:citizenId:playerUuid}. Server thread only. */
    private final Map<String, Bond> bonds = new HashMap<>();
    /** Each colonist's bonds by player, by {@code colony:citizen}: built when first asked after a change. */
    private Map<String, Map<String, Bond>> index;

    private void changed() {
        index = null;
        setDirty();
    }

    public static Factory<FriendshipData> factory() {
        return DataVersions.factory(NAME, VERSION, FriendshipData::new, FriendshipData::load,
                // 2: colonies are known by their dimension too.
                tag -> OldKeys.current().rename(tag, "bonds"));
    }

    public Bond bond(String key) {
        return bonds.getOrDefault(key, Bond.EMPTY);
    }

    /** The colonist's bonds with every player, by {@code colony:citizen}: the player's id as text, and the bond. */
    Map<String, Bond> of(String citizen) {
        if (index == null) {
            index = new HashMap<>();
            bonds.forEach((key, bond) -> index.computeIfAbsent(Citizens.citizenOf(key), id -> new HashMap<>()).put(Citizens.playerOf(key), bond));
        }
        return index.getOrDefault(citizen, Map.of());
    }

    /** Whether any bond of the player's, with anyone anywhere, is so. */
    boolean any(UUID player, Predicate<Bond> so) {
        return bonds.entrySet().stream().anyMatch(one -> Citizens.isFor(one.getKey(), player) && so.test(one.getValue()));
    }

    void put(String key, Bond bond) {
        bonds.put(key, bond);
        changed();
    }

    /** Every bond changed by {@code change}, which gets the key and the bond; returns the same bond to keep it. */
    void update(BiFunction<String, Bond, Bond> change) {
        bonds.replaceAll((key, bond) -> {
            Bond next = change.apply(key, bond);
            if (!next.equals(bond)) {
                changed();
            }
            return next;
        });
    }

    void move(String from, String to) {
        if (Citizens.move(bonds, from, to)) {
            changed();
        }
    }

    void removeIf(Predicate<String> citizen) {
        if (bonds.keySet().removeIf(key -> citizen.test(Citizens.citizenOf(key)))) {
            changed();
        }
    }

    private static FriendshipData load(CompoundTag tag) {
        FriendshipData data = new FriendshipData();
        CompoundTag all = tag.getCompound("bonds");
        for (String key : all.getAllKeys()) {
            CompoundTag one = all.getCompound(key);
            data.bonds.put(key, new Bond(one.getInt("rapport"), one.getLong("contact"), one.getInt("missed"), one.getInt("reached"),
                    one.getLong("talked"), one.getLong("praised"), one.contains("hurt") ? one.getLong("hurt") : -1));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag all = new CompoundTag();
        bonds.forEach((key, bond) -> {
            CompoundTag one = new CompoundTag();
            one.putInt("rapport", bond.rapport());
            one.putLong("contact", bond.contact());
            one.putInt("missed", bond.missed());
            one.putInt("reached", bond.reached());
            one.putLong("talked", bond.talked());
            one.putLong("praised", bond.praised());
            one.putLong("hurt", bond.hurt());
            all.put(key, one);
        });
        tag.put("bonds", all);
        return DataVersions.stamp(tag, VERSION);
    }
}
