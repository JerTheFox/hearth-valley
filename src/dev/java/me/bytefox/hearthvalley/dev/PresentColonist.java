package me.bytefox.hearthvalley.dev;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.mojang.authlib.GameProfile;
import me.bytefox.hearthvalley.HandOver;
import me.bytefox.hearthvalley.box.PresentBoxBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/**
 * HV-85: {@code present-colonist}: what flies out of a gift box, and what the mod lays at a player's feet, must wait for the
 * player with a colonist standing by. Colonists gather whatever lies near them, whoever it is meant for.
 * {@code present-colonist-again}, after a restart: both still lie there, and the player picks them up.
 */
final class PresentColonist {
    /** Longer than anything flies before it can be picked up. */
    private static final int WAIT = 160;

    private final ServerPlayer player;
    private final ServerLevel level;
    private final BlockPos box;
    private final ICitizenData colonist;
    private final boolean again;
    private final List<String> wrong = new ArrayList<>();
    private int ticks;
    private int opens;
    private Vec3 stands;

    private PresentColonist(ServerPlayer player, IColony colony, boolean again) {
        this.player = player;
        this.again = again;
        level = player.serverLevel();
        // High over the town: nobody else comes by.
        box = colony.getCenter().atY(200);
        colonist = colony.getCitizenManager().getCitizens().stream().filter(one -> !one.isChild() && one.getEntity().isPresent()).findFirst().orElseThrow();
        BlockPos.betweenClosed(box.offset(-8, -1, -8), box.offset(8, -1, 8)).forEach(at -> level.setBlockAndUpdate(at, Blocks.OBSIDIAN.defaultBlockState()));
        player.setGameMode(GameType.SURVIVAL);
        player.teleportTo(level, box.getX() + 0.5, box.getY(), box.getZ() + 4.5, 180, 30);
        away();
    }

    static Runnable start(ServerPlayer player, IColony colony, boolean again) {
        return new PresentColonist(player, colony, again)::tick;
    }

    private void away() {
        stands = Vec3.atBottomCenterOf(box.offset(-7, 0, -7));
    }

    private void tick() {
        ticks++;
        colonist.setSaturation(20);
        AbstractEntityCitizen body = colonist.getEntity().orElseThrow();
        if (body.position().distanceTo(stands) > 0.3) {
            body.getNavigation().stop();
            body.teleportTo(stands.x, stands.y, stands.z);
        }
        if (again) {
            after();
        } else {
            before();
        }
    }

    private void before() {
        if (ticks == opens) {
            click(ItemStack.EMPTY);
        }
        switch (ticks) {
            case 40 -> open();
            case 40 + WAIT -> {
                waits("out of the box, the colonist far off", Items.DIAMOND);
                stands = Vec3.atBottomCenterOf(box.east());
                open();
            }
            case 40 + 2 * WAIT -> {
                waits("out of the box, the colonist beside it", Items.DIAMOND);
                away();
                player.getInventory().clearContent();
                IntStream.range(0, 36).forEach(slot -> player.getInventory().setItem(slot, new ItemStack(Items.DIRT, 64)));
            }
            case 60 + 2 * WAIT -> {
                HandOver.giveOwn(player, new ItemStack(Items.EMERALD));
                stands = player.position().add(1, 0, 0);
            }
            case 60 + 3 * WAIT -> {
                waits("a reward at the player's feet, the colonist beside them", Items.EMERALD);
                strangerTouches();
                waits("a reward another player has touched", Items.EMERALD);
                waits("what flew out, for the restart", Items.DIAMOND);
                finish();
            }
            default -> {
            }
        }
    }

    private void after() {
        switch (ticks) {
            case 40 -> stands = player.position().add(1, 0, 0);
            case 40 + WAIT -> {
                waits("a reward after a restart, the colonist beside it", Items.EMERALD);
                strangerTouches();
                waits("a reward another player has touched after a restart", Items.EMERALD);
                stands = Vec3.atBottomCenterOf(box.east());
            }
            case 40 + 2 * WAIT -> {
                waits("what flew out, after a restart, the colonist beside it", Items.DIAMOND);
                player.getInventory().clearContent();
            }
            case 60 + 2 * WAIT -> {
                Vec3 lies = lying(Items.DIAMOND).getFirst().position();
                player.teleportTo(lies.x, lies.y, lies.z);
            }
            case 80 + 2 * WAIT -> {
                has(Items.EMERALD);
                has(Items.DIAMOND);
                finish();
            }
            default -> {
            }
        }
    }

    private void strangerTouches() {
        var stranger = FakePlayerFactory.get(level, new GameProfile(UUID.nameUUIDFromBytes("stranger".getBytes()), "Stranger"));
        stranger.getInventory().clearContent();
        lying(Items.EMERALD).forEach(pay -> pay.playerTouch(stranger));
    }

    private void has(Item item) {
        LiveRuns.report("the player picked up {}: {}, lying {}", item, player.getInventory().countItem(item), lying(item).size());
        if (player.getInventory().countItem(item) != 1 || !lying(item).isEmpty()) {
            wrong.add("the player picks up " + item);
        }
    }

    private void finish() {
        LiveRuns.report(wrong.isEmpty() ? "PASS, all of it waits for the player" : "FAIL, " + wrong);
        LiveRuns.done();
    }

    private void open() {
        level.getEntitiesOfClass(ItemEntity.class, new AABB(box).inflate(16)).forEach(ItemEntity::discard);
        empty(Items.DIAMOND);
        level.setBlockAndUpdate(box, PresentBoxBlock.BOX.get().defaultBlockState());
        click(new ItemStack(Items.DIAMOND));
        // A click right after the first one is taken for the same.
        opens = ticks + 20;
    }

    private void click(ItemStack stack) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        player.gameMode.useItemOn(player, level, stack, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(box), Direction.UP, box, false));
    }

    private List<ItemEntity> lying(Item item) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(box).inflate(16), one -> one.getItem().is(item));
    }

    private int carried(Item item) {
        var bag = colonist.getInventory();
        return IntStream.range(0, bag.getSlots()).filter(slot -> bag.getStackInSlot(slot).is(item)).map(slot -> bag.getStackInSlot(slot).getCount()).sum();
    }

    private void empty(Item item) {
        var bag = colonist.getInventory();
        IntStream.range(0, bag.getSlots()).filter(slot -> bag.getStackInSlot(slot).is(item)).forEach(slot -> bag.setStackInSlot(slot, ItemStack.EMPTY));
    }

    private void waits(String what, Item item) {
        int lying = lying(item).stream().mapToInt(one -> one.getItem().getCount()).sum();
        LiveRuns.report("{}: lying {}, with {} {}, with the player {}", what, lying, colonist.getName(), carried(item), player.getInventory().countItem(item));
        if (lying != 1) {
            wrong.add(what);
        }
    }
}
