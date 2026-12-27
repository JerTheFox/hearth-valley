package me.bytefox.hearthvalley.afterlife;

import me.bytefox.hearthvalley.data.DataVersions;
import me.bytefox.hearthvalley.data.OldKeys;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;

/** Graves of colonists who died lately, saved with the world ({@code data/hearthvalley_afterlife.dat}). */
public final class AfterlifeData extends SavedData {
    public static final String NAME = "hearthvalley_afterlife";
    static final int VERSION = 2;

    private Graves graves = new Graves();

    public static Factory<AfterlifeData> factory() {
        return DataVersions.factory(NAME, VERSION, AfterlifeData::new, AfterlifeData::load,
                // 2: colonies are known by their dimension too.
                tag -> OldKeys.current().rename(tag, "graves"));
    }

    private static AfterlifeData load(CompoundTag tag) {
        AfterlifeData data = new AfterlifeData();
        data.graves = Graves.load(tag.getCompound("graves"));
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.put("graves", graves.save());
        return DataVersions.stamp(tag, VERSION);
    }

    Graves graves() {
        return graves;
    }
}
