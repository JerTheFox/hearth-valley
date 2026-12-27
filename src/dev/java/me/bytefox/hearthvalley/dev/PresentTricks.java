package me.bytefox.hearthvalley.dev;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.placement.handlers.placement.PlacementHandlers;
import com.minecolonies.api.colony.IColony;
import com.mojang.authlib.GameProfile;
import me.bytefox.hearthvalley.box.GiftBoxes;
import me.bytefox.hearthvalley.box.PresentBoxBlock;
import me.bytefox.hearthvalley.box.PresentBoxEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/**
 * HV-29: {@code present-tricks}: a real player and another beside them try to get two things out of one in a gift box for
 * any day, or to lose it. After every trick the diamonds in all hands, on the ground and in the boxes are counted.
 * {@code present-again}, after a restart: the one left in a box is still there and still theirs.
 */
final class PresentTricks {
    private static final int DIAMONDS = 5;

    private final ServerPlayer player;
    private final FakePlayer other;
    private final ServerLevel level;
    private final BlockPos box;
    private final boolean again;
    private final List<String> wrong = new ArrayList<>();
    private int ticks;
    private double highest;

    private PresentTricks(ServerPlayer player, IColony colony, boolean again) {
        this.player = player;
        this.again = again;
        level = player.serverLevel();
        other = FakePlayerFactory.get(level, new GameProfile(UUID.nameUUIDFromBytes("other".getBytes()), "Other"));
        // Outside the colony: MineColonies lets nothing blow up inside.
        box = colony.getCenter().offset(1000, 0, 0).atY(150);
        player.setGameMode(GameType.CREATIVE);
        player.teleportTo(level, box.getX() + 0.5, box.getY(), box.getZ() + 2.5, 180, 30);
    }

    static Runnable start(ServerPlayer player, IColony colony, boolean again) {
        return new PresentTricks(player, colony, again)::tick;
    }

    private void run(String command) {
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(4).withSuppressedOutput(), command);
    }

    private void check(String what, boolean good) {
        LiveRuns.report("{}: {}, in the hands {}, on the ground {}, in boxes {}, {}", what, good, held(), lying(), inBoxes(), level.getBlockState(box));
        if (!good) {
            wrong.add(what);
        }
    }

    private int held() {
        return player.getInventory().countItem(Items.DIAMOND) + other.getInventory().countItem(Items.DIAMOND);
    }

    private int lying() {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(box).inflate(32), item -> item.getItem().is(Items.DIAMOND)).stream()
                .mapToInt(item -> item.getItem().getCount()).sum();
    }

    private int boxesLying() {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(box).inflate(32), item -> item.getItem().is(PresentBoxBlock.ITEM.get())).stream()
                .mapToInt(item -> item.getItem().getCount()).sum();
    }

    private int inBoxes() {
        return BlockPos.betweenClosedStream(box.offset(-5, -5, -5), box.offset(5, 5, 5)).mapToInt(at ->
                level.getBlockEntity(at) instanceof PresentBoxEntity one && one.present().is(Items.DIAMOND) ? one.present().getCount() : 0).sum();
    }

    private int all() {
        return held() + lying() + inBoxes();
    }

    private boolean full() {
        return closed(box) && inBoxes() == 1;
    }

    private boolean closed(BlockPos at) {
        BlockState state = level.getBlockState(at);
        return state.getBlock() instanceof PresentBoxBlock && state.getValue(GiftBoxes.FULL);
    }

    private void click(ServerPlayer who) {
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(box), Direction.UP, box, false);
        for (InteractionHand hand : InteractionHand.values()) {
            if (who.gameMode.useItemOn(who, level, who.getItemInHand(hand), hand, hit).consumesAction()) {
                return;
            }
        }
    }

    private void sneakClick(ServerPlayer who) {
        who.setShiftKeyDown(true);
        click(who);
        who.setShiftKeyDown(false);
    }

    private void anew() {
        level.getEntitiesOfClass(ItemEntity.class, new AABB(box).inflate(32)).forEach(ItemEntity::discard);
        BlockPos.betweenClosed(box.offset(-5, -1, -5), box.offset(5, 5, 5)).forEach(at -> level.setBlockAndUpdate(at,
                at.getY() < box.getY() ? Blocks.OBSIDIAN.defaultBlockState() : Blocks.AIR.defaultBlockState()));
        level.getEntitiesOfClass(ItemEntity.class, new AABB(box).inflate(32)).forEach(ItemEntity::discard);
        for (ServerPlayer one : List.of(player, other)) {
            one.setGameMode(GameType.SURVIVAL);
            one.getInventory().clearContent();
            one.getInventory().selected = 0;
        }
        other.setPos(box.getX() + 2.5, box.getY(), box.getZ() + 0.5);
        player.teleportTo(box.getX() + 0.5, box.getY(), box.getZ() + 3.5);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(PresentBoxBlock.ITEM.get()));
        player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(box.below()).add(0, 0.5, 0), Direction.UP, box.below(), false));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND, DIAMONDS));
        if (all() != DIAMONDS || !(level.getBlockState(box).getBlock() instanceof PresentBoxBlock)) {
            check("a box put down, empty", false);
        }
    }

    private void filled() {
        anew();
        click(player);
        player.getInventory().selected = 8;
    }

    private void tick() {
        ticks++;
        if (again) {
            after();
        } else {
            tricks();
        }
    }

    private void after() {
        if (ticks == 60) {
            check("after a restart it is tied up with the thing in it", full() && held() == DIAMONDS - 1);
            player.setGameMode(GameType.SURVIVAL);
            player.getInventory().selected = 8;
            sneakClick(other);
            check("not the other's to take", full());
            sneakClick(player);
            check("whoever put it there takes it", !closed(box) && held() == DIAMONDS && all() == DIAMONDS);
            finish();
        }
    }

    private void tricks() {
        switch (ticks) {
            case 20 -> {
                ItemStack paper = new ItemStack(Items.PAPER);
                var grid = CraftingInput.of(3, 3, List.of(paper, new ItemStack(Items.STRING), paper, paper, new ItemStack(Items.RED_DYE), paper, paper,
                        new ItemStack(Items.GUNPOWDER), paper));
                ItemStack made = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level).map(found -> found.value().assemble(grid,
                        level.registryAccess())).orElse(ItemStack.EMPTY);
                anew();
                check("the recipe makes " + made, made.is(PresentBoxBlock.ITEM.get()) && made.getCount() == 1);
                click(player);
                click(player);
                click(other);
                check("clicks of one tick put one in", full() && held() == DIAMONDS - 1 && all() == DIAMONDS);
            }
            case 40 -> {
                player.getInventory().selected = 8;
                click(other);
                click(player);
                sneakClick(player);
                check("two open it in one tick", !closed(box) && lying() == 1 && all() == DIAMONDS);
                highest = 0;
            }
            case 90 -> {
                check("it flew " + highest + " up and lies there", highest > 1.5 && highest < 3 && all() == DIAMONDS);
                filled();
            }
            case 110 -> {
                sneakClick(other);
                check("the other can't take it quietly", full() && other.getInventory().isEmpty());
                player.getInventory().offhand.set(0, new ItemStack(Items.TORCH, 2));
                sneakClick(player);
                check("with a torch in the other hand they take it back", !closed(box) && held() == DIAMONDS && player.getOffhandItem().getCount() == 2);
                player.gameMode.destroyBlock(box);
                check("and break it at once", all() == DIAMONDS && boxesLying() == 1);
            }
            case 130 -> {
                filled();
                player.gameMode.destroyBlock(box);
                player.gameMode.destroyBlock(box);
                click(player);
                check("filled and broken at once", all() == DIAMONDS && lying() == 1 && boxesLying() == 1);
            }
            case 150 -> {
                anew();
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND, 2));
                player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIAMOND, 3));
                BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(box), Direction.UP, box, false);
                player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
                player.gameMode.useItemOn(player, level, player.getOffhandItem(), InteractionHand.OFF_HAND, hit);
                check("both hands put one in", full() && all() == DIAMONDS);
                player.setGameMode(GameType.CREATIVE);
                player.gameMode.destroyBlock(box);
                check("broken in creative it leaves the thing alone", lying() == 1 && all() == DIAMONDS && boxesLying() == 0);
            }
            case 170 -> {
                anew();
                ItemStack chest = new ItemStack(Items.CHEST);
                chest.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.GOLD_INGOT))));
                player.setItemInHand(InteractionHand.MAIN_HAND, chest);
                click(player);
                check("a full chest stays in the hand", !closed(box) && player.getMainHandItem().is(Items.CHEST));
                filled();
                level.setBlockAndUpdate(box.south(), Blocks.STONE.defaultBlockState());
                level.explode(null, box.getX() + 0.5, box.getY() + 1.5, box.getZ() + 0.5, 4, Level.ExplosionInteraction.TNT);
                check("an explosion took the stone and left the box", level.getBlockState(box.south()).isAir() && full() && all() == DIAMONDS);
                level.setBlockAndUpdate(box.east(), Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.WEST));
                level.setBlockAndUpdate(box.east(2), Blocks.REDSTONE_BLOCK.defaultBlockState());
            }
            case 190 -> {
                check("a piston leaves it", full() && !level.getBlockState(box.east()).getValue(PistonBaseBlock.EXTENDED) && all() == DIAMONDS);
                level.setBlockAndUpdate(box.above(), Blocks.WATER.defaultBlockState());
                level.setBlockAndUpdate(box.below(), Blocks.HOPPER.defaultBlockState());
                level.setBlockAndUpdate(box.west(), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.EAST));
                ((HopperBlockEntity) level.getBlockEntity(box.west())).setItem(0, new ItemStack(Items.DIRT));
            }
            case 260 -> {
                LiveRuns.report("water beside it {}, hopper below {}, hopper beside it {}", level.getFluidState(box.south()), ((HopperBlockEntity) level.getBlockEntity(box.below())).getItem(0),
                        ((HopperBlockEntity) level.getBlockEntity(box.west())).getItem(0));
                check("water and hoppers leave it", full() && all() == DIAMONDS && !level.getFluidState(box.south()).isEmpty()
                        // A stone of the explosion may lie about; what counts is the thing in the box.
                        && ((HopperBlockEntity) level.getBlockEntity(box.below())).countItem(Items.DIAMOND) == 0
                        && ((HopperBlockEntity) level.getBlockEntity(box.west())).getItem(0).getCount() == 1);
                filled();
                run("clone " + at(box) + " " + at(box) + " " + at(box.above(3)));
                check("a copy by a command is empty", closed(box.above(3)) && full() && all() == DIAMONDS);
                run("clone " + at(box) + " " + at(box) + " " + at(box.above(2)) + " replace move");
                check("one moved by a command leaves the thing", level.getBlockState(box).isAir() && all() == DIAMONDS);
            }
            case 280 -> {
                filled();
                run("setblock " + at(box) + " minecraft:stone");
                check("another block put in its place", all() == DIAMONDS && lying() == 1);
                filled();
                CompoundTag scan = level.getBlockEntity(box).saveWithFullMetadata(level.registryAccess());
                BlockState state = level.getBlockState(box);
                PlacementHandlers.handleBlockPlacement(level, box.above(3), state, RotationMirror.NONE, scan.copy());
                check("a colony's builder makes an empty one from a scan", closed(box.above(3)) && full() && all() == DIAMONDS);
                player.gameMode.destroyBlock(box);
                PlacementHandlers.handleBlockPlacement(level, box, state, RotationMirror.NONE, scan.copy());
                check("and in the very same place", closed(box) && inBoxes() == 0 && all() == DIAMONDS);
            }
            case 300 -> {
                click(player);
                check("a box tied up with nothing in it just opens", !closed(box) && all() == DIAMONDS);
                filled();
                player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, box.getCenter().subtract(0, 0.2, 0));
                run("hvdebug giftbox");
                check("looked at, the command gives nothing", player.getInventory().countItem(PresentBoxBlock.ITEM.get()) == 0);
                player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, player.getEyePosition().add(0, 5, 0.1));
                run("hvdebug giftbox");
                check("the command gives a box", player.getInventory().countItem(PresentBoxBlock.ITEM.get()) == 1);
                player.connection.disconnect(net.minecraft.network.chat.Component.literal("a trick"));
            }
            case 350 -> {
                check("they left right after the click", full() && held() == DIAMONDS - 1);
                finish();
            }
            default -> {
                if (ticks > 40 && ticks < 90) {
                    level.getEntitiesOfClass(ItemEntity.class, new AABB(box).inflate(4), item -> item.getItem().is(Items.DIAMOND))
                            .forEach(item -> highest = Math.max(highest, item.getY() - box.getY() - 0.5));
                }
            }
        }
    }

    private void finish() {
        LiveRuns.report(wrong.isEmpty() ? "PASS, no trick worked" : "FAIL, " + wrong);
        LiveRuns.done();
    }

    private static String at(BlockPos at) {
        return at.getX() + " " + at.getY() + " " + at.getZ();
    }

    /** What the scenes of {@code box-look} ask for: somebody else's thing in the box before the player. */
    static final String ASK = "[live run] a stranger fills ";

    static void asked(ServerPlayer player, String where) {
        String[] at = where.split(" ");
        BlockPos pos = new BlockPos(Integer.parseInt(at[0]), Integer.parseInt(at[1]), Integer.parseInt(at[2]));
        FakePlayer stranger = FakePlayerFactory.get(player.serverLevel(), new GameProfile(UUID.nameUUIDFromBytes("stranger".getBytes()), "Stranger"));
        stranger.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CAKE));
        // Past MineColonies, which lets no stranger touch a thing in the colony.
        player.level().getBlockState(pos).useItemOn(stranger.getMainHandItem(), player.level(), stranger, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
    }
}
