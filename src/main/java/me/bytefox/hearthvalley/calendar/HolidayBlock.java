package me.bytefox.hearthvalley.calendar;

import java.util.List;
import java.util.function.BiConsumer;

import com.minecolonies.api.entity.ai.workers.util.IBuilderUndestroyable;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.LootParams;

/**
 * A block a mayor puts down on a holiday, signed like the {@link HolidayItem} it was. It stands anywhere, on nothing too,
 * and only a player breaks it, one {@link #breaks} lets: not an explosion, a piston, water or a boss. MineColonies' builders
 * leave it where it is, clearing the ground or building right over it: the building goes up around it, without its own block
 * in that place. Whatever else takes its place, it drops as the item it was; {@link #vanish} takes it away for good.
 */
public abstract class HolidayBlock extends BaseEntityBlock implements IBuilderUndestroyable, LiquidBlockContainer {
    protected HolidayBlock(Properties properties) {
        super(properties.pushReaction(PushReaction.BLOCK));
    }

    /**
     * Whether the player may break it, in creative too; asked on both sides, so it goes by the note and the player alone.
     * Where players can't break blocks at all, in a colony that isn't theirs, they can't break this one either way.
     */
    protected boolean breaks(Player player, HolidayNote note) {
        return true;
    }

    /** What a player who looks at it reads under the crosshair, line by line; asked in their game. */
    public List<Component> label(BlockState state, HolidayNote note) {
        return List.of();
    }

    private boolean guarded(BlockGetter level, BlockPos pos, Player player) {
        return level.getBlockEntity(pos) instanceof HolidayBlockEntity signed && signed.note().filter(note -> !breaks(player, note)).isPresent();
    }

    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
        return guarded(level, pos, player) ? 0 : super.getDestroyProgress(state, player, level, pos);
    }

    /** Creative breaks a block at once, whatever {@link #getDestroyProgress} says. */
    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player, boolean willHarvest, FluidState fluid) {
        return !guarded(level, pos, player) && super.onDestroyedByPlayer(state, level, pos, player, willHarvest, fluid);
    }

    @Override
    protected void onExplosionHit(BlockState state, Level level, BlockPos pos, Explosion explosion, BiConsumer<ItemStack, BlockPos> drops) {
    }

    @Override
    public boolean canEntityDestroy(BlockState state, BlockGetter level, BlockPos pos, Entity entity) {
        return entity instanceof Player;
    }

    /** Water would wash a small block away, and a bucket of lava would take its place. */
    @Override
    public boolean canPlaceLiquid(Player player, BlockGetter level, BlockPos pos, BlockState state, Fluid fluid) {
        return false;
    }

    @Override
    public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluid) {
        return false;
    }

    @Override
    protected boolean canBeReplaced(BlockState state, Fluid fluid) {
        return false;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (level.getBlockEntity(pos) instanceof HolidayBlockEntity signed) {
            HolidayItem.read(stack).ifPresent(signed::sign);
        }
    }

    /** It drops in {@link #onRemove}, whoever or whatever removes it. */
    @Override
    protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return List.of();
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
        if (!state.is(now.getBlock()) && !level.isClientSide() && level.getBlockEntity(pos) instanceof HolidayBlockEntity signed && !signed.vanishing()) {
            Block.popResource(level, pos, signed.stack());
        }
        super.onRemove(state, level, pos, now, moved);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return level.getBlockEntity(pos) instanceof HolidayBlockEntity signed ? signed.stack() : super.getCloneItemStack(level, pos, state);
    }

    /** Takes the block away without leaving an item. */
    static void vanish(Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof HolidayBlockEntity signed) {
            signed.vanish();
            level.removeBlock(pos, false);
        }
    }
}
