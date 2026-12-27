package me.bytefox.hearthvalley.calendar;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.mojang.serialization.MapCodec;
import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * A candle in memory of one colonist, from the Night of Remembrance: it looks like the game's own and is lit and put out
 * like it, says whose it is, and stays for good. By dawn it goes out by itself, in a place nobody has loaded once they do.
 */
public final class CandleBlock extends HolidayBlock {
    static final BooleanProperty LIT = BlockStateProperties.LIT;
    /** What its {@link HolidayNote} names: whose it is by {@link Departed#id}, then what its label says; "" for unknown. */
    static final String DEPARTED = "departed";
    static final String NAME = "name";
    static final String JOB = "job";
    /** As {@code season:day} and {@code season:day:year}. */
    static final String BORN = "born";
    static final String DIED = "died";

    private static final String ID = "remembrance_candle";
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(HearthValley.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(HearthValley.MODID);
    private static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, HearthValley.MODID);
    public static final DeferredBlock<CandleBlock> CANDLE = BLOCKS.register(ID, () -> new CandleBlock(BlockBehaviour.Properties.of()
            .noOcclusion().strength(0.1F).sound(SoundType.CANDLE).noLootTable().lightLevel(state -> state.getValue(LIT) ? 3 : 0)));
    public static final DeferredItem<Candle> ITEM = ITEMS.register(ID, () -> new Candle(CANDLE.get()));
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CandleBlockEntity>> TYPE = TYPES.register(ID,
            () -> BlockEntityType.Builder.of(CandleBlockEntity::new, CANDLE.get()).build(null));

    private static final VoxelShape SHAPE = Block.box(7, 0, 7, 9, 6, 9);
    /** How often a burning one looks whether it is dawn, in ticks. */
    private static final int CHECK = 20;

    /** Who minds the candles; set by the mod at start. */
    interface Keeper {
        /** Someone put a candle down, {@code player} null if it wasn't one; whether it burns at once. */
        boolean placed(Level level, BlockPos at, HolidayNote note, String by, UUID player);

        /** One is no longer there. */
        void gone(Level level, BlockPos at);

        /** Whether it is the Night of Remembrance in the candle's colony. */
        boolean night(HolidayNote note);

        /** Whether the mayor has taken another candle today in place of this one. */
        boolean replaced(HolidayNote note);
    }

    private static Keeper keeper;

    private CandleBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(LIT, false));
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

    /** The candle as an item. */
    public static final class Candle extends BlockItem implements HolidayItem {
        private Candle(Block block) {
            super(block, new Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
        }

        /** One the mayor has changed for another is gone, wherever it lay when they did. */
        @Override
        public InteractionResult place(BlockPlaceContext context) {
            Player player = context.getPlayer();
            if (!context.getLevel().isClientSide() && HolidayItem.read(context.getItemInHand()).filter(note -> keeper.replaced(note)).isPresent()) {
                context.getItemInHand().shrink(1);
                if (player != null) {
                    player.displayClientMessage(Component.translatable("hearthvalley.candle.replaced"), true);
                }
                return InteractionResult.FAIL;
            }
            return super.place(context);
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
            HolidayItem.read(stack).ifPresent(note -> {
                words(note).forEach(line -> tooltip.add(line.copy().withStyle(ChatFormatting.GRAY)));
                tooltip.add(day(note).copy().withStyle(ChatFormatting.DARK_GRAY));
            });
        }
    }

    /** The day it was taken for: without a word it reads as one more date of the departed. */
    static Component day(HolidayNote note) {
        return Component.translatable("hearthvalley.candle.date", note.date());
    }

    @Override
    public List<Component> label(BlockState state, HolidayNote note) {
        return words(note);
    }

    /** The name, what they did, when they were born and when they died; of one from before the mod kept it only the name. */
    static List<Component> words(HolidayNote note) {
        List<Component> lines = new ArrayList<>(List.of(Component.literal(note.name(NAME))));
        if (!note.name(JOB).isEmpty()) {
            lines.add(Component.translatable(note.name(JOB)).withStyle(ChatFormatting.GRAY));
        }
        int[] born = numbers(note.name(BORN), 2);
        if (born != null) {
            lines.add(Component.translatable("hearthvalley.candle.born", Component.translatable("hearthvalley.date." + season(born), born[1]))
                    .withStyle(ChatFormatting.GRAY));
        }
        int[] died = numbers(note.name(DIED), 3);
        if (died != null) {
            lines.add(Component.translatable("hearthvalley.candle.died", Component.translatable("hearthvalley.date." + season(died), died[1]), died[2])
                    .withStyle(ChatFormatting.GRAY));
        }
        return lines;
    }

    private static String season(int[] date) {
        return CalendarDate.SEASONS[Math.floorMod(date[0], CalendarDate.SEASONS.length)];
    }

    private static int[] numbers(String text, int count) {
        try {
            int[] numbers = java.util.Arrays.stream(text.split(":")).mapToInt(Integer::parseInt).toArray();
            return numbers.length == count ? numbers : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide()) {
            HolidayItem.read(stack).ifPresent(note -> {
                if (keeper.placed(level, pos, note, placer == null ? "" : placer.getName().getString(),
                        placer instanceof Player player ? player.getUUID() : null)) {
                    light(level, pos);
                }
            });
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
        if (!state.is(now.getBlock()) && !level.isClientSide()) {
            keeper.gone(level, pos);
        }
        super.onRemove(state, level, pos, now, moved);
    }

    /** It burns from now till dawn, with white lights over it on the Night of Remembrance. */
    static void light(Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof CandleBlockEntity candle && level.getBlockState(pos).getBlock() instanceof CandleBlock) {
            candle.burn(day(level), candle.note().filter(note -> keeper.night(note)).isPresent());
            level.setBlock(pos, level.getBlockState(pos).setValue(LIT, true), Block.UPDATE_ALL_IMMEDIATE);
        }
    }

    private static void putOut(Level level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state.setValue(LIT, false), Block.UPDATE_ALL_IMMEDIATE);
        level.playSound(null, pos, SoundEvents.CANDLE_EXTINGUISH, SoundSource.BLOCKS, 1, 1);
    }

    /** Which of the game's days it is, from dawn to dawn. */
    private static long day(Level level) {
        return Math.floorDiv(level.getDayTime(), 24000L);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (state.getValue(LIT) || !player.mayBuild() || !stack.is(Items.FLINT_AND_STEEL) && !stack.is(Items.FIRE_CHARGE)) {
            return super.useItemOn(stack, state, level, pos, player, hand, hit);
        }
        if (!level.isClientSide()) {
            level.playSound(null, pos, stack.is(Items.FIRE_CHARGE) ? SoundEvents.FIRECHARGE_USE : SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1, 1);
            light(level, pos);
            if (stack.is(Items.FIRE_CHARGE)) {
                stack.consume(1, player);
            } else {
                stack.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!state.getValue(LIT) || !player.mayBuild() || !player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            putOut(level, pos, state);
        }
        return InteractionResult.sidedSuccess(level.isClientSide());
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide() || !state.getValue(LIT) ? null
                : createTickerHelper(type, TYPE.get(), (world, pos, lit, candle) -> {
                    if (world.getGameTime() % CHECK == 0 && candle.burnt(day(world))) {
                        putOut(world, pos, lit);
                    }
                });
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(LIT)) {
            return;
        }
        double x = pos.getX() + 0.5;
        double y = pos.getY() + 0.5;
        double z = pos.getZ() + 0.5;
        if (random.nextFloat() < 0.3F) {
            level.addParticle(ParticleTypes.SMOKE, x, y, z, 0, 0, 0);
        }
        level.addParticle(ParticleTypes.SMALL_FLAME, x, y, z, 0, 0, 0);
        if (level.getBlockEntity(pos) instanceof CandleBlockEntity candle && candle.night()) {
            level.addParticle(ParticleTypes.END_ROD, x + (random.nextDouble() - 0.5) * 0.7, y + 0.2, z + (random.nextDouble() - 0.5) * 0.7,
                    0, 0.06 + random.nextDouble() * 0.06, 0);
        }
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIT);
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return simpleCodec(CandleBlock::new);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CandleBlockEntity(pos, state);
    }
}
