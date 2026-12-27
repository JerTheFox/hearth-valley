package me.bytefox.hearthvalley.box;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What is in a {@link PresentBoxBlock} and who put it there. No container, so hoppers and other mods see nothing in it, and
 * the players' games aren't told either.
 */
public final class PresentBoxEntity extends BlockEntity {
    private static final String PRESENT = "present";
    private static final String GIVER = "giver";
    /** Ticks after one click in which the next is still the same: a held button clicks every four. */
    private static final int SAME = 8;

    private ItemStack present = ItemStack.EMPTY;
    /** A present the game doesn't know now, of a mod that is gone: it waits as it was for the mod to come back. */
    private CompoundTag unknown = new CompoundTag();
    private UUID giver;
    private long clicked = Long.MIN_VALUE / 2;

    PresentBoxEntity(BlockPos pos, BlockState state) {
        super(PresentBoxBlock.TYPE.get(), pos, state);
    }

    public ItemStack present() {
        return present;
    }

    public UUID giver() {
        return giver;
    }

    void put(ItemStack stack, UUID by) {
        present = stack;
        unknown = new CompoundTag();
        giver = by;
        setChanged();
    }

    /** The only way out for it, so that it comes out once. */
    ItemStack take() {
        ItemStack taken = present;
        present = ItemStack.EMPTY;
        giver = null;
        setChanged();
        return taken;
    }

    /** Whether this click only goes on with the last one, a held button or two players at once. */
    boolean goesOn() {
        long now = level.getGameTime();
        boolean same = now - clicked < SAME;
        if (same) {
            clicked = now;
        }
        return same;
    }

    void clicked() {
        clicked = level.getGameTime();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!present.isEmpty()) {
            tag.put(PRESENT, present.save(registries));
        } else if (!unknown.isEmpty()) {
            tag.put(PRESENT, unknown);
        }
        if (tag.contains(PRESENT) && giver != null) {
            tag.putUUID(GIVER, giver);
        }
    }

    /**
     * A box that comes with its chunk isn't in the world yet. In one that is, only a copy is written: by a colony's builder
     * from a scan, by /clone, a structure or an item, and its present would be a second one.
     */
    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (level == null) {
            present = ItemStack.parseOptional(registries, tag.getCompound(PRESENT));
            unknown = present.isEmpty() ? tag.getCompound(PRESENT).copy() : new CompoundTag();
            giver = tag.hasUUID(GIVER) ? tag.getUUID(GIVER) : null;
        }
    }
}
