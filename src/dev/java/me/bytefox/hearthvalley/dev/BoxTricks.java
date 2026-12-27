package me.bytefox.hearthvalley.dev;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.box.GiftBoxes;
import me.bytefox.hearthvalley.calendar.GiftBoxBlock;
import me.bytefox.hearthvalley.calendar.HolidayItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * {@code exchange-tricks}: a real player on a real server tries to get two things out of one, or loses it, as fast as
 * packets of one tick can come. After every trick the diamonds in their hands, on the ground and in the box are counted.
 */
final class BoxTricks {
    private static final int DIAMONDS = 5;

    private final ServerPlayer player;
    private final ServerLevel level;
    private final IColony colony;
    private final List<String> wrong = new ArrayList<>();
    private BlockPos box;
    private int ticks;
    private int seen;

    private BoxTricks(ServerPlayer player, IColony colony) {
        this.player = player;
        this.level = player.serverLevel();
        this.colony = colony;
    }

    static Runnable start(ServerPlayer player, IColony colony) {
        return new BoxTricks(player, colony)::tick;
    }

    private void run(String command) {
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(4).withSuppressedOutput(), command);
    }

    private void check(String what, boolean good) {
        LiveRuns.report("{}: {}, {}", what, good, "in the hands " + held() + ", on the ground " + lying() + ", " + level.getBlockState(box));
        if (!good) {
            wrong.add(what);
        }
    }

    private int held() {
        return player.getInventory().countItem(Items.DIAMOND);
    }

    private int lying() {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(box).inflate(32), item -> item.getItem().is(Items.DIAMOND)).stream()
                .mapToInt(item -> item.getItem().getCount()).sum();
    }

    private boolean stands() {
        return level.getBlockState(box).getBlock() instanceof GiftBoxBlock;
    }

    private boolean full() {
        BlockState state = level.getBlockState(box);
        return stands() && state.getValue(GiftBoxes.FULL);
    }

    private int all() {
        return held() + lying() + (full() ? 1 : 0);
    }

    private void click(InteractionHand hand) {
        player.gameMode.useItemOn(player, level, player.getItemInHand(hand), hand, new BlockHitResult(Vec3.atCenterOf(box), Direction.UP, box, false));
    }

    /** A new day, a new empty box at the home of whom it is for, and the diamonds in hand. */
    private void anew() {
        run("hvdebug festival reset");
        level.getEntitiesOfClass(ItemEntity.class, new AABB(box == null ? player.blockPosition() : box).inflate(32)).forEach(ItemEntity::discard);
        player.setGameMode(GameType.SURVIVAL);
        player.getInventory().clearContent();
        run("hvdebug festival box");
        ItemStack stack = player.getInventory().getItem(IntStream.range(0, 36).filter(at -> player.getInventory().getItem(at).getItem() instanceof GiftBoxBlock.Box)
                .findFirst().orElseThrow());
        String to = HolidayItem.read(stack).orElseThrow().name("to");
        ICitizenData citizen = colony.getCitizenManager().getCitizens().stream().filter(one -> one.getName().equals(to)).findFirst().orElseThrow();
        box = BoxCheck.Day.outside(level, citizen.getHomeBuilding().getPosition());
        citizen.getEntity().ifPresent(body -> body.teleportTo(box.getX() + 30, body.getY() + 20, box.getZ()));
        player.teleportTo(box.getX() + 0.5, box.getY(), box.getZ() + 2.5);
        player.getInventory().clearContent();
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        player.gameMode.useItemOn(player, level, stack, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(box.below()).add(0, 0.5, 0), Direction.UP, box.below(), false));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND, DIAMONDS));
        check("a box stands empty", stands() && !full() && all() == DIAMONDS);
    }

    private void empty() {
        player.getInventory().selected = 8;
        click(InteractionHand.MAIN_HAND);
        player.getInventory().selected = 0;
    }

    private void tick() {
        ticks++;
        if (ticks == 1) {
            run("hvdebug holiday gift_exchange");
            player.getInventory().selected = 0;
        } else if (ticks == 20) {
            anew();
            click(InteractionHand.MAIN_HAND);
            click(InteractionHand.MAIN_HAND);
            check("two clicks in one tick put one in", full() && held() == DIAMONDS - 1 && all() == DIAMONDS);
            empty();
            empty();
            check("two clicks in one tick take one out", !full() && all() == DIAMONDS);
        } else if (ticks == 40) {
            anew();
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND, 2));
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.DIAMOND, 3));
            click(InteractionHand.MAIN_HAND);
            click(InteractionHand.OFF_HAND);
            check("both hands put one in", full() && all() == DIAMONDS);
        } else if (ticks == 60) {
            anew();
            click(InteractionHand.MAIN_HAND);
            player.gameMode.destroyBlock(box);
            check("put in and broken at once", !stands() && all() == DIAMONDS);
        } else if (ticks == 80) {
            anew();
            click(InteractionHand.MAIN_HAND);
            empty();
            player.gameMode.destroyBlock(box);
            player.gameMode.destroyBlock(box);
            check("taken out and broken twice", !stands() && all() == DIAMONDS);
        } else if (ticks == 100) {
            anew();
            click(InteractionHand.MAIN_HAND);
            level.explode(null, box.getX() + 0.5, box.getY() + 1.5, box.getZ() + 0.5, 4, Level.ExplosionInteraction.TNT);
            level.getBlockState(box).onExplosionHit(level, box, new net.minecraft.world.level.Explosion(level, null, box.getX(), box.getY(), box.getZ(), 4, false,
                    net.minecraft.world.level.Explosion.BlockInteraction.DESTROY), (drop, at) -> net.minecraft.world.level.block.Block.popResource(level, at, drop));
            check("an explosion leaves it", full() && all() == DIAMONDS);
        } else if (ticks == 120) {
            anew();
            click(InteractionHand.MAIN_HAND);
            level.setBlockAndUpdate(box, Blocks.AIR.defaultBlockState());
            check("a command takes the box, nothing falls out", !stands() && lying() == 0 && held() == DIAMONDS - 1);
            run("hvdebug festival reset");
            check("and the present comes back once", all() == DIAMONDS);
        } else if (ticks == 140) {
            anew();
            click(InteractionHand.MAIN_HAND);
            run("clone " + at(box) + " " + at(box) + " " + at(box.above(3)));
        } else if (ticks == 170) {
            check("a copy of the box made by a command goes", level.getBlockState(box.above(3)).isAir() && full() && all() == DIAMONDS);
            player.setGameMode(GameType.CREATIVE);
            player.gameMode.destroyBlock(box);
            check("broken in creative", !stands() && all() == DIAMONDS);
            anew();
            player.setGameMode(GameType.CREATIVE);
            click(InteractionHand.MAIN_HAND);
            click(InteractionHand.MAIN_HAND);
            check("in creative the hand keeps its own, as with a decorated pot", full() && held() == DIAMONDS);
        } else if (ticks == 190) {
            anew();
            level.setBlockAndUpdate(box.below(), Blocks.HOPPER.defaultBlockState());
            click(InteractionHand.MAIN_HAND);
            run("hvdebug festival unwrap");
            check("it is opened", stands() && !full());
        } else if (ticks > 190 && ticks < 330) {
            seen += lying();
        } else if (ticks == 330) {
            check("what shows over the box never lies in the world", seen == 0 && !stands() && held() == DIAMONDS - 1
                    && level.getBlockEntity(box.below()) instanceof HopperBlockEntity hopper && hopper.isEmpty());
            level.setBlockAndUpdate(box.below(), Blocks.STONE.defaultBlockState());
            anew();
            click(InteractionHand.MAIN_HAND);
            player.connection.disconnect(net.minecraft.network.chat.Component.literal("a trick"));
        } else if (ticks == 380) {
            int saved = saved();
            check("they left right after the click: saved with " + saved, full() && saved == DIAMONDS - 1);
            LiveRuns.report(wrong.isEmpty() ? "PASS, no trick worked" : "FAIL, " + wrong);
            LiveRuns.done();
        }
    }

    private static String at(BlockPos at) {
        return at.getX() + " " + at.getY() + " " + at.getZ();
    }

    /** The diamonds in the file the player was saved to. */
    private int saved() {
        Path file = player.server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(player.getStringUUID() + ".dat");
        try {
            CompoundTag tag = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
            return tag.getList("Inventory", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast).filter(one -> one.getString("id").equals("minecraft:diamond"))
                    .mapToInt(one -> one.getInt("count")).sum();
        } catch (java.io.IOException e) {
            return -1;
        }
    }
}
