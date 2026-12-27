package me.bytefox.hearthvalley.calendar;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

/** What a {@link CandleBlock} knows of its flame. */
public final class CandleBlockEntity extends HolidayBlockEntity {
    /** The game's day it was lit on, -1 for none it knows of. */
    private long lit = -1;
    /** Whether that was on the Night of Remembrance. */
    private boolean night;

    CandleBlockEntity(BlockPos pos, BlockState state) {
        super(CandleBlock.TYPE.get(), pos, state);
    }

    void burn(long day, boolean night) {
        lit = day;
        this.night = night;
        setChanged();
    }

    /** Whether it has burnt since before this day's dawn. */
    boolean burnt(long today) {
        if (lit < 0) {
            burn(today, false);
        }
        return lit != today;
    }

    boolean night() {
        return night;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putLong("lit", lit);
        tag.putBoolean("night", night);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        lit = tag.contains("lit") ? tag.getLong("lit") : -1;
        night = tag.getBoolean("night");
    }
}
