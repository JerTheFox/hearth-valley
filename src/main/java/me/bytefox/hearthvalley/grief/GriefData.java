package me.bytefox.hearthvalley.grief;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

import me.bytefox.hearthvalley.data.DataVersions;
import me.bytefox.hearthvalley.data.OldKeys;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;

/** Who grieves for whom, by mourner {@code colony:citizen}, saved with the world in {@code data/hearthvalley_grief.dat}. */
public final class GriefData extends SavedData {
    public static final String NAME = "hearthvalley_grief";
    /** Format of the saved file; raise it with a migration step in {@link #factory}. */
    static final int VERSION = 2;

    private final Map<String, Mourning> mourners = new HashMap<>();

    public static Factory<GriefData> factory() {
        return DataVersions.factory(NAME, VERSION, GriefData::new, GriefData::load,
                // 2: colonies are known by their dimension too.
                GriefData::withDimensions);
    }

    Mourning of(String mourner) {
        return mourners.get(mourner);
    }

    void put(String mourner, Mourning mourning) {
        mourners.put(mourner, mourning);
        setDirty();
    }

    /** A dead colonist's key changed: their own grief and others' grief for them follow. */
    void move(String from, String to) {
        Mourning own = mourners.remove(from);
        if (own != null) {
            mourners.put(to, own);
        }
        mourners.replaceAll((mourner, mourning) -> mourning.deceased().equals(from)
                ? new Mourning(to, mourning.name(), mourning.until(), mourning.comforted()) : mourning);
        setDirty();
    }

    /** Grief that matches: for one brought back, of mourners gone for good, or long over. */
    void removeIf(Predicate<Map.Entry<String, Mourning>> drop) {
        if (mourners.entrySet().removeIf(drop)) {
            setDirty();
        }
    }

    private static void withDimensions(CompoundTag tag) {
        OldKeys keys = OldKeys.current();
        keys.rename(tag, "mourners");
        CompoundTag all = tag.getCompound("mourners");
        for (String mourner : all.getAllKeys()) {
            CompoundTag one = all.getCompound(mourner);
            one.putString("deceased", keys.key(one.getString("deceased")));
        }
    }

    private static GriefData load(CompoundTag tag) {
        GriefData data = new GriefData();
        CompoundTag all = tag.getCompound("mourners");
        for (String key : all.getAllKeys()) {
            CompoundTag one = all.getCompound(key);
            data.mourners.put(key, new Mourning(one.getString("deceased"), one.getString("name"), one.getLong("until"),
                    one.getLong("comforted")));
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag all = new CompoundTag();
        mourners.forEach((key, mourning) -> {
            CompoundTag one = new CompoundTag();
            one.putString("deceased", mourning.deceased());
            one.putString("name", mourning.name());
            one.putLong("until", mourning.until());
            one.putLong("comforted", mourning.comforted());
            all.put(key, one);
        });
        tag.put("mourners", all);
        return DataVersions.stamp(tag, VERSION);
    }
}
