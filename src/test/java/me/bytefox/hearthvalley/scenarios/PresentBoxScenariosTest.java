package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import me.bytefox.hearthvalley.OnTheGround;
import me.bytefox.hearthvalley.box.GiftBoxes;
import me.bytefox.hearthvalley.box.PresentBoxBlock;
import me.bytefox.hearthvalley.box.PresentBoxEntity;
import me.bytefox.hearthvalley.calendar.HolidayItem;
import me.bytefox.hearthvalley.gifts.GiftMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** The gift box for any day: what goes in is one thing, and there is always exactly one of it. */
class PresentBoxScenariosTest {
    private static final BlockPos AT = new BlockPos(5, 64, 5);
    private static final RegistryAccess REGISTRIES = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);

    private final ServerLevel level = mock(ServerLevel.class);
    private final Map<BlockPos, BlockState> blocks = new HashMap<>();
    private final Map<BlockPos, BlockEntity> insides = new HashMap<>();
    private final List<ItemEntity> lying = new ArrayList<>();
    private final ServerPlayer ann = player();
    private final ServerPlayer bob = player();
    private long now = 1000;

    private static ServerPlayer player() {
        ServerPlayer player = mock(ServerPlayer.class);
        Inventory pockets = new Inventory(player);
        UUID id = UUID.randomUUID();
        when(player.getUUID()).thenReturn(id);
        when(player.getInventory()).thenReturn(pockets);
        when(player.getItemInHand(any())).thenAnswer(call -> call.getArgument(0) == InteractionHand.MAIN_HAND ? pockets.getSelected() : pockets.offhand.getFirst());
        return player;
    }

    @BeforeEach
    void world() {
        when(level.getGameTime()).thenAnswer(call -> now);
        when(level.registryAccess()).thenReturn(REGISTRIES);
        when(level.getRandom()).thenReturn(RandomSource.create(1));
        setRandom();
        when(level.getBlockState(any())).thenAnswer(call -> blocks.getOrDefault(call.<BlockPos>getArgument(0), Blocks.AIR.defaultBlockState()));
        when(level.getBlockEntity(any(BlockPos.class))).thenAnswer(call -> insides.get(call.<BlockPos>getArgument(0)));
        org.mockito.Mockito.doAnswer(call -> insides.remove(call.<BlockPos>getArgument(0))).when(level).removeBlockEntity(any());
        when(level.setBlock(any(), any(), anyInt())).thenAnswer(call -> set(call.getArgument(0), call.getArgument(1)));
        when(level.setBlockAndUpdate(any(), any())).thenAnswer(call -> set(call.getArgument(0), call.getArgument(1)));
        when(level.removeBlock(any(), anyBoolean())).thenAnswer(call -> set(call.getArgument(0), Blocks.AIR.defaultBlockState()));
        when(level.addFreshEntity(any())).thenAnswer(call -> lying.add(call.getArgument(0)));
        set(AT, PresentBoxBlock.BOX.get().defaultBlockState());
    }

    /** The world's own field, which its constructor would have filled. */
    private void setRandom() {
        try {
            var field = net.minecraft.world.level.Level.class.getField("random");
            field.setAccessible(true);
            field.set(level, RandomSource.create(1));
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** As the game does it: the old block is told it goes, and only then a new one has its insides. */
    private boolean set(BlockPos at, BlockState state) {
        BlockState old = blocks.getOrDefault(at, Blocks.AIR.defaultBlockState());
        blocks.put(at.immutable(), state);
        old.onRemove(level, at, state, false);
        if (state.getBlock() instanceof PresentBoxBlock block && !insides.containsKey(at)) {
            BlockEntity made = block.newBlockEntity(at, state);
            made.setLevel(level);
            insides.put(at.immutable(), made);
        }
        return true;
    }

    /** A right click with whatever is in the hands: one hand, then the other, until one of them does something. */
    private void click(ServerPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(AT), Direction.UP, AT, false);
            ItemInteractionResult done = state().useItemOn(player.getItemInHand(hand), level, player, hand, hit);
            if (done.consumesAction() || done == ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION && hand == InteractionHand.MAIN_HAND
                    && state().useWithoutItem(level, player, hit).consumesAction()) {
                return;
            }
        }
    }

    private void sneakClick(ServerPlayer player) {
        when(player.isSecondaryUseActive()).thenReturn(true);
        click(player);
        when(player.isSecondaryUseActive()).thenReturn(false);
    }

    private void later() {
        now += 20;
    }

    private void breaks(boolean survival) {
        BlockState state = state();
        ItemStack box = new ItemStack(PresentBoxBlock.ITEM.get());
        set(AT, Blocks.AIR.defaultBlockState());
        if (survival && state.getBlock() instanceof PresentBoxBlock) {
            lying.add(new ItemEntity(level, AT.getX(), AT.getY(), AT.getZ(), box, 0, 0, 0));
        }
    }

    private BlockState state() {
        return level.getBlockState(AT);
    }

    private boolean closed() {
        return state().getBlock() instanceof PresentBoxBlock && state().getValue(GiftBoxes.FULL);
    }

    private PresentBoxEntity inside() {
        return (PresentBoxEntity) insides.get(AT);
    }

    private int inBox(Item item) {
        return insides.values().stream().map(PresentBoxEntity.class::cast).map(PresentBoxEntity::present).filter(stack -> stack.is(item))
                .mapToInt(ItemStack::getCount).sum();
    }

    private int onGround(Item item) {
        return lying.stream().map(ItemEntity::getItem).filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum();
    }

    private int all(Item item) {
        return ann.getInventory().countItem(item) + bob.getInventory().countItem(item) + onGround(item) + inBox(item);
    }

    private static void holds(ServerPlayer player, Item item, int count) {
        player.getInventory().setItem(player.getInventory().selected, new ItemStack(item, count));
    }

    private static void emptyHanded(ServerPlayer player) {
        player.getInventory().selected = 8;
    }

    private void filled() {
        holds(ann, Items.DIAMOND, 5);
        click(ann);
        later();
        emptyHanded(ann);
    }

    @Test
    void oneOfTheThingsGoesInAndTheBoxIsTied() {
        holds(ann, Items.DIAMOND, 5);
        click(ann);
        assertTrue(closed());
        assertEquals(1, inBox(Items.DIAMOND));
        assertEquals(4, ann.getInventory().countItem(Items.DIAMOND));
    }

    @Test
    void whatFliesOutIsForAnyPlayerAndNoColonist() {
        filled();
        click(bob);
        ItemEntity out = lying.getFirst();
        OnTheGround.pass(out, 19);
        assertFalse(OnTheGround.playerTakes(bob, out), "it is seen flying first");
        OnTheGround.pass(out, 1);
        assertTrue(OnTheGround.playerTakes(bob, out) && OnTheGround.playerTakes(ann, out));
        assertFalse(OnTheGround.colonistTakes(out));
        OnTheGround.pass(out, 5000);
        assertFalse(OnTheGround.colonistTakes(out));
        assertTrue(OnTheGround.playerTakes(ann, out));
    }

    @Test
    void anybodyOpensItAndTheThingFliesOut() {
        filled();
        holds(bob, Items.DIRT, 3);
        click(bob);
        assertFalse(closed());
        assertEquals(1, lying.size());
        ItemEntity out = lying.getFirst();
        assertTrue(out.getItem().is(Items.DIAMOND) && out.getItem().getCount() == 1);
        assertTrue(rises(out) > 1.5 && rises(out) < 2.5, "a couple of blocks, not " + rises(out));
        assertEquals(5, all(Items.DIAMOND));
        assertEquals(3, bob.getInventory().countItem(Items.DIRT), "what they held stays with them");
        later();
        click(bob);
        assertTrue(closed(), "it can be filled again");
        assertEquals(1, inBox(Items.DIRT));
    }

    /** How high it goes, by the game's own pull and drag. */
    private static double rises(ItemEntity item) {
        double speed = item.getDeltaMovement().y;
        double high = 0;
        while (speed > 0) {
            speed -= 0.04;
            high += Math.max(0, speed);
            speed *= 0.98;
        }
        return high;
    }

    @Test
    void whoPutItInTakesItBackQuietly() {
        filled();
        sneakClick(ann);
        assertFalse(closed());
        assertEquals(5, ann.getInventory().countItem(Items.DIAMOND));
        assertTrue(lying.isEmpty());
        verify(level, never()).playSound(any(), any(BlockPos.class), eq(net.minecraft.sounds.SoundEvents.FIREWORK_ROCKET_BLAST), any(),
                org.mockito.ArgumentMatchers.anyFloat(), org.mockito.ArgumentMatchers.anyFloat());
    }

    @Test
    void nobodyElseTakesItQuietly() {
        filled();
        sneakClick(bob);
        assertTrue(closed(), "nor does it open");
        assertEquals(1, inBox(Items.DIAMOND));
        ArgumentCaptor<Component> said = ArgumentCaptor.forClass(Component.class);
        verify(bob).displayClientMessage(said.capture(), eq(true));
        assertEquals(Component.translatable("hearthvalley.present_box.not_yours"), said.getValue());
    }

    @Test
    void brokenFullItLeavesTheThing() {
        filled();
        breaks(true);
        assertEquals(1, onGround(Items.DIAMOND));
        assertEquals(1, onGround(PresentBoxBlock.ITEM.get()));
        assertEquals(5, all(Items.DIAMOND));
    }

    @Test
    void whatCannotBeAGiftStaysInTheHand() {
        ItemStack chest = new ItemStack(Items.CHEST);
        chest.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND))));
        assertFalse(GiftMenu.giftable(chest, REGISTRIES));
        ann.getInventory().setItem(0, chest);
        click(ann);
        assertFalse(closed());
        assertEquals(1, ann.getInventory().countItem(Items.CHEST));
        verify(ann, atLeastOnce()).displayClientMessage(any(), eq(true));
    }

    @Test
    void theBoxItselfIsAnOrdinaryGift() {
        ItemStack box = new ItemStack(PresentBoxBlock.ITEM.get());
        assertFalse(HolidayItem.is(box));
        assertTrue(GiftMenu.giftable(box, REGISTRIES));
    }

    /** A second click too soon after the first is the same press: it neither opens what was just tied nor fills what was just opened. */
    @Test
    void twoClicksInOneTickAreOne() {
        holds(ann, Items.DIAMOND, 5);
        holds(bob, Items.DIAMOND, 5);
        click(ann);
        click(bob);
        click(ann);
        assertTrue(closed());
        assertEquals(10, all(Items.DIAMOND));
        assertEquals(9, ann.getInventory().countItem(Items.DIAMOND) + bob.getInventory().countItem(Items.DIAMOND));
        later();
        emptyHanded(ann);
        click(ann);
        click(bob);
        assertFalse(closed());
        assertEquals(1, onGround(Items.DIAMOND));
        assertEquals(10, all(Items.DIAMOND));
    }

    @Test
    void theButtonHeldDownIsOneClickToo() {
        holds(ann, Items.DIAMOND, 5);
        for (int i = 0; i < 40; i++) {
            click(ann);
            now += 4;
        }
        assertTrue(closed());
        assertEquals(4, ann.getInventory().countItem(Items.DIAMOND));
    }

    @Test
    void theOtherHandFillsItWhenTheFirstIsEmpty() {
        ann.getInventory().offhand.set(0, new ItemStack(Items.DIAMOND, 2));
        click(ann);
        assertTrue(closed());
        assertEquals(1, ann.getInventory().offhand.getFirst().getCount());
        assertEquals(2, all(Items.DIAMOND));
    }

    @Test
    void takenAndBrokenAtOnceThereIsOne() {
        filled();
        sneakClick(ann);
        click(bob);
        breaks(true);
        assertEquals(5, all(Items.DIAMOND));
        filledAnew();
        breaks(false);
        breaks(false);
        assertEquals(5, all(Items.DIAMOND));
    }

    private void filledAnew() {
        set(AT, PresentBoxBlock.BOX.get().defaultBlockState());
        ann.getInventory().selected = 0;
        click(ann);
        later();
    }

    /** What stands in the box's place is the old box still for whoever kept hold of it. */
    @Test
    void aBoxAlreadyGoneGivesNothingMore() {
        filled();
        PresentBoxEntity old = inside();
        BlockState state = state();
        breaks(true);
        insides.put(AT, old);
        state.onRemove(level, AT, Blocks.AIR.defaultBlockState(), false);
        assertEquals(5, all(Items.DIAMOND));
        assertTrue(old.present().isEmpty());
    }

    @Test
    void creativeHandsKeepTheirOwnAndOneGoesIn() {
        when(ann.hasInfiniteMaterials()).thenReturn(true);
        holds(ann, Items.DIAMOND, 5);
        click(ann);
        assertEquals(1, inBox(Items.DIAMOND));
        assertEquals(5, ann.getInventory().countItem(Items.DIAMOND));
        breaks(false);
        assertEquals(1, onGround(Items.DIAMOND));
        assertEquals(0, onGround(PresentBoxBlock.ITEM.get()));
    }

    @Test
    void aRestartKeepsTheThingAndWhoseItIs() {
        filled();
        CompoundTag saved = inside().saveWithFullMetadata(REGISTRIES);
        BlockEntity loaded = BlockEntity.loadStatic(AT, state(), saved, REGISTRIES);
        assertNotNull(loaded);
        loaded.setLevel(level);
        insides.put(AT, loaded);
        assertEquals(1, inBox(Items.DIAMOND));
        sneakClick(bob);
        assertTrue(closed());
        sneakClick(ann);
        assertEquals(5, ann.getInventory().countItem(Items.DIAMOND));
    }

    /** A builder of MineColonies, a structure block and /clone write a copy's insides into the block that already stands there. */
    @Test
    void aCopyOfAFullBoxIsEmpty() {
        filled();
        CompoundTag saved = inside().saveWithFullMetadata(REGISTRIES);
        BlockPos there = AT.above(3);
        set(there, state());
        insides.get(there).loadWithComponents(saved, REGISTRIES);
        assertEquals(5, all(Items.DIAMOND));
        inside().loadWithComponents(new CompoundTag(), REGISTRIES);
        assertEquals(5, all(Items.DIAMOND), "nor does such a thing empty a full one");
        breaks(true);
        set(AT, blocks.get(there));
        assertTrue(closed());
        emptyHanded(bob);
        click(bob);
        assertFalse(closed(), "tied up and with nothing in it, it just opens");
        assertEquals(1, onGround(Items.DIAMOND));
    }

    @Test
    void nothingButAPlayerMovesOrTakesIt() {
        filled();
        BlockState state = state();
        state.onExplosionHit(level, AT, mock(Explosion.class), (stack, at) -> fail("dropped"));
        assertTrue(closed());
        assertEquals(PushReaction.BLOCK, state.getPistonPushReaction());
        assertFalse(state.canBeReplaced(Fluids.LAVA));
        LiquidBlockContainer dry = (LiquidBlockContainer) state.getBlock();
        assertFalse(dry.canPlaceLiquid(null, level, AT, state, Fluids.WATER) || dry.placeLiquid(level, AT, state, Fluids.WATER.defaultFluidState()));
        assertFalse(state.canEntityDestroy(level, AT, mock(WitherBoss.class)));
        assertTrue(state.getBlock() instanceof com.minecolonies.api.entity.ai.workers.util.IBuilderUndestroyable);
        assertEquals(5, all(Items.DIAMOND));
    }

    @Test
    void aHopperSeesNothingInIt() {
        filled();
        assertFalse((Object) inside() instanceof Container);
        assertNull(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK.getCapability(level, AT, state(), inside(), Direction.DOWN));
    }

    /** What is inside is a surprise: a player's game isn't told. */
    @Test
    void theOthersGamesDoNotKnowWhatIsInIt() {
        filled();
        assertTrue(inside().getUpdateTag(REGISTRIES).isEmpty());
        assertNull(inside().getUpdatePacket());
    }

    /** Whatever two players do to it, as fast as they like, there are as many as there were. */
    @Test
    void howeverTheyTryThereAreAsManyAsThereWere() {
        for (int seed = 0; seed < 300; seed++) {
            Random random = new Random(seed);
            lying.clear();
            insides.clear();
            blocks.clear();
            set(AT, PresentBoxBlock.BOX.get().defaultBlockState());
            for (ServerPlayer one : List.of(ann, bob)) {
                one.getInventory().clearContent();
                one.getInventory().selected = 0;
                holds(one, Items.DIAMOND, 7);
                one.getInventory().offhand.set(0, new ItemStack(Items.DIAMOND, 3));
            }
            StringBuilder did = new StringBuilder("seed " + seed + ":");
            for (int i = 0; i < 60; i++) {
                ServerPlayer one = random.nextBoolean() ? ann : bob;
                int what = random.nextInt(9);
                did.append(' ').append(one == ann ? "ann" : "bob").append(what);
                switch (what) {
                    case 0, 1, 2 -> click(one);
                    case 3 -> sneakClick(one);
                    case 4 -> one.getInventory().selected = random.nextBoolean() ? 0 : 8;
                    case 5 -> breaks(true);
                    case 6 -> set(AT, state().getBlock() instanceof PresentBoxBlock ? state() : PresentBoxBlock.BOX.get().defaultBlockState());
                    case 7 -> now += random.nextInt(20);
                    default -> state().onExplosionHit(level, AT, mock(Explosion.class), (stack, at) -> fail("dropped"));
                }
                if (state().isAir() && random.nextBoolean()) {
                    set(AT, PresentBoxBlock.BOX.get().defaultBlockState());
                }
                assertEquals(20, all(Items.DIAMOND), did.toString());
            }
        }
    }

    /** The mod it came from is taken out of the game for a while. */
    @Test
    void aThingTheGameDoesNotKnowWaitsForItsMod() {
        filled();
        CompoundTag saved = inside().saveWithFullMetadata(REGISTRIES);
        saved.getCompound("present").putString("id", "gone:thing");
        BlockEntity loaded = BlockEntity.loadStatic(AT, state(), saved, REGISTRIES);
        assertNotNull(loaded);
        assertEquals(saved, loaded.saveWithFullMetadata(REGISTRIES));
    }
}
