package me.bytefox.hearthvalley.calendar;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.mojang.serialization.MapCodec;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.box.GiftBoxes;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The box a mayor hides at a colonist's home at the Gift Exchange: open until there is a present in it, then closed and
 * tied with a ribbon. The present itself is not here but with the colony, see {@link ExchangeDay}; a box that no longer
 * counts goes by itself from the world, from the ground and from a player's hands; one in a chest once it is taken out.
 */
public final class GiftBoxBlock extends HolidayBlock {
    static final BooleanProperty FULL = GiftBoxes.FULL;
    static final DirectionProperty FACING = GiftBoxes.FACING;
    /** Whom its {@link HolidayNote} names. */
    static final String TO = "to";
    /** On a box whose present can't be taken back any more. */
    static final String SEALED = "sealed";

    private static final String ID = "gift_box";
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(HearthValley.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(HearthValley.MODID);
    private static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, HearthValley.MODID);
    public static final DeferredBlock<GiftBoxBlock> BOX = BLOCKS.register(ID, () -> new GiftBoxBlock(GiftBoxes.properties().noLootTable()));
    public static final DeferredItem<Box> ITEM = ITEMS.register(ID, () -> new Box(BOX.get()));
    private static final DeferredHolder<BlockEntityType<?>, BlockEntityType<HolidayBlockEntity>> TYPE = TYPES.register(ID,
            () -> BlockEntityType.Builder.of(GiftBoxBlock::entity, BOX.get()).build(null));

    /** How often a box looks whether it still counts, in ticks. */
    private static final int CHECK = 20;

    /** Who minds the boxes; set by the mod at start. What it answers a player with is why not, empty when it is done. */
    interface Keeper {
        /** Why the box can't be put down there by the player. */
        Optional<Component> misplaced(Level level, BlockPos at, HolidayNote note, Player player);

        void placed(Level level, BlockPos at, HolidayNote note);

        /** It is no longer there; whether it goes on as an item. */
        boolean gone(Level level, BlockPos at, HolidayNote note);

        /** One of the things in the player's hand goes into the box. */
        Optional<Component> put(Level level, BlockPos at, HolidayNote note, Player player, ItemStack stack);

        /** The player takes the present back. */
        Optional<Component> take(Level level, BlockPos at, HolidayNote note, Player player);

        /** Whether the box still counts; {@code at} is null for the item. */
        boolean current(HolidayNote note, GlobalPos at);

        boolean full(HolidayNote note);

        /** Whether the present can't be taken back any more. */
        boolean sealed(HolidayNote note);
    }

    private static Keeper keeper;

    private GiftBoxBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FULL, false).setValue(FACING, Direction.NORTH));
    }

    static void register(IEventBus modBus, Keeper minds) {
        keeper = minds;
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        TYPES.register(modBus);
    }

    static ItemStack stack(HolidayNote note) {
        return HolidayItem.write(new ItemStack(ITEM.get()), note);
    }

    /** The empty box as an item. */
    public static final class Box extends BlockItem implements HolidayItem {
        private Box(Block block) {
            super(block, new Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
        }

        /** Only the server knows where it may stand: in the player's game nothing happens before it answers. */
        @Override
        public InteractionResult place(BlockPlaceContext context) {
            Level level = context.getLevel();
            HolidayNote note = HolidayItem.read(context.getItemInHand()).orElse(null);
            Player player = context.getPlayer();
            if (note == null || player == null) {
                return super.place(context);
            }
            if (level.isClientSide()) {
                return InteractionResult.SUCCESS;
            }
            Optional<Component> why = keeper.misplaced(level, context.getClickedPos(), note, player);
            why.ifPresent(words -> player.displayClientMessage(words, true));
            return why.isPresent() ? InteractionResult.FAIL : super.place(context);
        }

        @Override
        public void inventoryTick(ItemStack stack, Level level, Entity holder, int slot, boolean selected) {
            if (!level.isClientSide() && level.getGameTime() % CHECK == 0 && stale(stack)) {
                stack.setCount(0);
            }
        }

        @Override
        public boolean onEntityItemUpdate(ItemStack stack, ItemEntity entity) {
            if (!entity.level().isClientSide() && entity.getAge() % CHECK == 0 && stale(stack)) {
                entity.discard();
                return true;
            }
            return HolidayItem.super.onEntityItemUpdate(stack, entity);
        }

        private static boolean stale(ItemStack stack) {
            return HolidayItem.read(stack).filter(note -> !keeper.current(note, null)).isPresent();
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            HolidayItem.read(stack).ifPresent(note -> {
                tooltip.add(Component.translatable("hearthvalley.box.to", note.name(TO)).withStyle(ChatFormatting.GRAY));
                for (int line = 1; line <= 2; line++) {
                    tooltip.add(Component.translatable("hearthvalley.box.how." + line).withStyle(ChatFormatting.DARK_GRAY));
                }
            });
        }
    }

    @Override
    public List<Component> label(BlockState state, HolidayNote note) {
        List<Component> lines = new ArrayList<>(List.of(Component.translatable("hearthvalley.box.to", note.name(TO))));
        boolean sealed = !note.name(SEALED).isEmpty();
        if (state.getValue(FULL) || !sealed) {
            lines.add(Component.translatable("hearthvalley.box." + (!state.getValue(FULL) ? "empty" : sealed ? "waits" : "full"))
                    .withStyle(ChatFormatting.GRAY));
        }
        return lines;
    }

    /** The mayor whose it is, and no longer once the present waits to be found. */
    @Override
    protected boolean breaks(Player player, HolidayNote note) {
        return note.mayor().equals(player.getUUID()) && note.name(SEALED).isEmpty();
    }

    /** Broken with the present in it, it is as if they had taken it out first. */
    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player, boolean willHarvest, FluidState fluid) {
        HolidayNote note = note(level, pos);
        if (!level.isClientSide() && note != null && breaks(player, note) && keeper.full(note) && keeper.take(level, pos, note, player).isPresent()) {
            return false;
        }
        return super.onDestroyedByPlayer(level.getBlockState(pos), level, pos, player, willHarvest, fluid);
    }

    private static HolidayNote note(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof HolidayBlockEntity signed ? signed.note().orElse(null) : null;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide()) {
            HolidayItem.read(stack).ifPresent(note -> keeper.placed(level, pos, note));
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
        if (!state.is(now.getBlock()) && !level.isClientSide() && level.getBlockEntity(pos) instanceof HolidayBlockEntity signed
                && signed.note().filter(note -> !keeper.gone(level, pos, note)).isPresent()) {
            signed.vanish();
        }
        super.onRemove(state, level, pos, now, moved);
    }

    static void show(Level level, BlockPos pos, boolean full) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof GiftBoxBlock && state.getValue(FULL) != full) {
            level.setBlock(pos, state.setValue(FULL, full), Block.UPDATE_ALL);
        }
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        HolidayNote note = note(level, pos);
        if (stack.isEmpty() || note == null) {
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }
        if (!level.isClientSide()) {
            answer(player, keeper.put(level, pos, note, player, stack), () -> GiftBoxes.tied(level, pos));
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        HolidayNote note = note(level, pos);
        if (!state.getValue(FULL) || note == null) {
            // The other hand may have something for it.
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            answer(player, keeper.take(level, pos, note, player), () -> GiftBoxes.untied(level, pos));
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    private static void answer(Player player, Optional<Component> why, Runnable done) {
        why.ifPresentOrElse(words -> player.displayClientMessage(words, true), done);
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() ? null : createTickerHelper(type, TYPE.get(), (world, pos, box, signed) -> {
            HolidayNote note = world.getGameTime() % CHECK != 0 ? null : signed.note().orElse(null);
            if (note != null) {
                mind((ServerLevel) world, pos, signed, note);
            }
        });
    }

    private static void mind(ServerLevel level, BlockPos pos, HolidayBlockEntity signed, HolidayNote note) {
        if (!keeper.current(note, GlobalPos.of(level.dimension(), pos))) {
            HolidayBlock.vanish(level, pos);
            return;
        }
        show(level, pos, keeper.full(note));
        boolean sealed = keeper.sealed(note);
        if (sealed == note.name(SEALED).isEmpty()) {
            Map<String, String> names = new HashMap<>(note.names());
            if (sealed) {
                names.put(SEALED, "1");
            } else {
                names.remove(SEALED);
            }
            signed.sign(new HolidayNote(note.id(), note.colony(), note.day(), note.season(), note.dayOfSeason(), note.year(), note.mayor(), Map.copyOf(names)));
        }
    }

    /** Its front to whoever puts it down, the lid behind it. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return GiftBoxes.shape(state.getValue(FACING), state.getValue(FULL));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FULL, FACING);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(GiftBoxBlock::new);
    }

    private static HolidayBlockEntity entity(BlockPos pos, BlockState state) {
        return new HolidayBlockEntity(TYPE.get(), pos, state);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return entity(pos, state);
    }
}
