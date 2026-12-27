package me.bytefox.hearthvalley.calendar;

import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** What a {@link HolidayBlock} has written on it; the players' games know it too. */
public class HolidayBlockEntity extends BlockEntity {
    private static final String NOTE = "note";

    private HolidayNote note;
    private boolean vanishing;

    public HolidayBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public Optional<HolidayNote> note() {
        return Optional.ofNullable(note);
    }

    void sign(HolidayNote note) {
        this.note = note;
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** The item it was, and is again once it is broken. */
    ItemStack stack() {
        ItemStack stack = new ItemStack(getBlockState().getBlock());
        return note == null ? stack : HolidayItem.write(stack, note);
    }

    void vanish() {
        vanishing = true;
    }

    boolean vanishing() {
        return vanishing;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (note != null) {
            tag.put(NOTE, note.save());
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        note = HolidayNote.load(tag.getCompound(NOTE)).orElse(null);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
