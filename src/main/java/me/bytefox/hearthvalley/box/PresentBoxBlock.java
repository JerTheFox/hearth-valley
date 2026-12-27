package me.bytefox.hearthvalley.box;

import java.util.List;
import java.util.function.BiConsumer;

import com.minecolonies.api.entity.ai.workers.util.IBuilderUndestroyable;
import com.mojang.serialization.MapCodec;
import me.bytefox.hearthvalley.HandOver;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.gifts.GiftMenu;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * A gift box for any day, nobody's and with nothing written on it: one thing goes in, and it flies out for whoever opens
 * the box. Like a holiday's box it goes only by a player's hand; what is in it lies in the box itself.
 */
public final class PresentBoxBlock extends BaseEntityBlock implements IBuilderUndestroyable, LiquidBlockContainer {
    private static final String ID = "present_box";
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(HearthValley.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(HearthValley.MODID);
    private static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, HearthValley.MODID);
    public static final DeferredBlock<PresentBoxBlock> BOX = BLOCKS.register(ID,
            () -> new PresentBoxBlock(GiftBoxes.properties().pushReaction(PushReaction.BLOCK)));
    public static final DeferredItem<BlockItem> ITEM = ITEMS.registerSimpleBlockItem(BOX);
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PresentBoxEntity>> TYPE = TYPES.register(ID,
            () -> BlockEntityType.Builder.of(PresentBoxEntity::new, BOX.get()).build(null));

    /** Up, in blocks a tick: about two blocks high. */
    private static final double UP = 0.42;

    private PresentBoxBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(GiftBoxes.FULL, false).setValue(GiftBoxes.FACING, Direction.NORTH));
    }

    public static void register(IEventBus modBus, IEventBus gameBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        TYPES.register(modBus);
        // First, so that whoever forbids the click has the last word.
        gameBus.addListener(EventPriority.HIGHEST, PresentBoxBlock::sneaking);
    }

    /** With something in the other hand the game doesn't let a sneaking player use a block. */
    private static void sneaking(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() == InteractionHand.MAIN_HAND && event.getItemStack().isEmpty() && event.getEntity().isSecondaryUseActive()
                && event.getLevel().getBlockState(event.getPos()).getBlock() instanceof PresentBoxBlock) {
            event.setUseBlock(TriState.TRUE);
        }
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.isEmpty()) {
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof PresentBoxEntity box && !box.goesOn()) {
            if (!box.present().isEmpty()) {
                open(server, pos, box);
            } else if (GiftMenu.giftable(stack, level.registryAccess())) {
                box.put(stack.consumeAndReturn(1, player), player.getUUID());
                box.clicked();
                show(level, pos, true);
                GiftBoxes.tied(level, pos);
            } else {
                player.displayClientMessage(Component.translatable("hearthvalley.box.refused"), true);
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!state.getValue(GiftBoxes.FULL)) {
            // The other hand may have something for it.
            return InteractionResult.PASS;
        }
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof PresentBoxEntity box && !box.goesOn()) {
            if (box.present().isEmpty()) {
                // A copy of a full box: tied up, with nothing in it.
                show(level, pos, false);
            } else if (!player.isSecondaryUseActive()) {
                open(server, pos, box);
            } else if (player.getUUID().equals(box.giver())) {
                HandOver.give(player, box.take());
                box.clicked();
                show(level, pos, false);
                GiftBoxes.untied(level, pos);
            } else {
                player.displayClientMessage(Component.translatable("hearthvalley.present_box.not_yours"), true);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    private static void open(ServerLevel level, BlockPos pos, PresentBoxEntity box) {
        ItemEntity out = new ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, box.take(), 0, UP, 0);
        HandOver.flies(out);
        level.addFreshEntity(out);
        box.clicked();
        show(level, pos, false);
        GiftBoxes.pop(level, pos);
    }

    private static void show(Level level, BlockPos pos, boolean full) {
        level.setBlock(pos, level.getBlockState(pos).setValue(GiftBoxes.FULL, full), Block.UPDATE_ALL);
    }

    /** Whoever or whatever takes the box away, what is in it stays. */
    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
        if (!state.is(now.getBlock()) && level instanceof ServerLevel && level.getBlockEntity(pos) instanceof PresentBoxEntity box && !box.present().isEmpty()) {
            Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), box.take());
        }
        super.onRemove(state, level, pos, now, moved);
    }

    @Override
    protected void onExplosionHit(BlockState state, Level level, BlockPos pos, Explosion explosion, BiConsumer<ItemStack, BlockPos> drops) {
    }

    @Override
    public boolean canEntityDestroy(BlockState state, BlockGetter level, BlockPos pos, Entity entity) {
        return entity instanceof Player;
    }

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
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        for (int line = 1; line <= 2; line++) {
            tooltip.add(Component.translatable("hearthvalley.present_box.how." + line).withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    /** Its front to whoever puts it down, the lid behind it. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(GiftBoxes.FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(GiftBoxes.FACING, rotation.rotate(state.getValue(GiftBoxes.FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return GiftBoxes.shape(state.getValue(GiftBoxes.FACING), state.getValue(GiftBoxes.FULL));
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(GiftBoxes.FULL, GiftBoxes.FACING);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PresentBoxEntity(pos, state);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(PresentBoxBlock::new);
    }
}
