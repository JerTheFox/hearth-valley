package me.bytefox.hearthvalley.calendar;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;

/** The gift boxes as they stand in the world. In a place that isn't loaded a box puts itself right once it is. */
public interface BoxWorld {
    /** The box there is closed and tied up, or open. */
    void show(GlobalPos at, boolean full);

    /** The box there is gone, and no item is left of it. */
    void vanish(GlobalPos at);

    /** Leaves the thing lying there for as long as it takes. */
    void drop(GlobalPos at, ItemStack stack);

    /** What the things in the boxes are saved with. */
    HolderLookup.Provider registries();
}
