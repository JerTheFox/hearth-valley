package me.bytefox.hearthvalley.dev;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import me.bytefox.hearthvalley.calendar.HolidayBlock;
import me.bytefox.hearthvalley.calendar.HolidayBlockEntity;
import me.bytefox.hearthvalley.calendar.HolidayItem;
import me.bytefox.hearthvalley.calendar.HolidayNote;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;

/**
 * HV-25: a holiday's block in the air before the player. The client reads what is under the crosshair and tries to break
 * one that isn't theirs; the server blows it up, pushes it, floods it and lets the wrong and the right player break it.
 */
final class BlockCheck {
    private static final String GO = "[live run] block";
    private static final String DONE = "block checked: ";

    /** Server side. */
    private final ServerPlayer player;
    private final ServerLevel level;
    private final BlockPos at;
    private final List<String> wrong = new ArrayList<>();
    private int ticks;
    private static boolean go;

    private BlockCheck(ServerPlayer player) {
        this.player = player;
        level = player.serverLevel();
        // Outside the colony: MineColonies lets nothing blow up inside.
        BlockPos feet = player.blockPosition().offset(1000, 60, 0);
        BlockPos.betweenClosed(feet.offset(-1, -1, -1), feet.offset(1, -1, 1)).forEach(pos -> level.setBlockAndUpdate(pos, Blocks.OBSIDIAN.defaultBlockState()));
        player.setGameMode(GameType.CREATIVE);
        player.teleportTo(level, feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5, 0, 0);
        at = feet.offset(0, 1, 2);
        put(UUID.randomUUID());
    }

    static Runnable start(ServerPlayer player) {
        go = false;
        return new BlockCheck(player)::tick;
    }

    static boolean asked(String text) {
        go |= text.equals(GO);
        return text.equals(GO);
    }

    private void put(UUID mayor) {
        level.setBlockAndUpdate(at, SignedBlock.block.defaultBlockState());
        SignedBlock.block.setPlacedBy(level, at, level.getBlockState(at), player, HolidayItem.write(new ItemStack(SignedBlock.block),
                new HolidayNote(UUID.randomUUID(), "?", 5, 0, 6, 1, mayor, Map.of("name", "Rowan Ellis"))));
    }

    private boolean stands() {
        return level.getBlockEntity(at) instanceof HolidayBlockEntity signed && signed.note().isPresent();
    }

    private void check(String what, boolean good) {
        LiveRuns.report("{}: {}", what, good);
        if (!good) {
            wrong.add(what);
        }
    }

    private void tick() {
        if (!go) {
            return;
        }
        switch (ticks++) {
            case 0 -> {
                level.setBlockAndUpdate(at.south(), Blocks.STONE.defaultBlockState());
                level.explode(null, at.getX() + 0.5, at.getY() - 0.6, at.getZ() + 0.5, 4, Level.ExplosionInteraction.TNT);
                check("an explosion took the stone beside it", level.getBlockState(at.south()).isAir());
                check("it stands after the explosion", stands());
                level.setBlockAndUpdate(at.east(2), Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(at.east(), Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.WEST));
                level.setBlockAndUpdate(at.east(2), Blocks.REDSTONE_BLOCK.defaultBlockState());
                level.setBlockAndUpdate(at.offset(4, 0, 0), Blocks.REDSTONE_BLOCK.defaultBlockState());
                level.setBlockAndUpdate(at.offset(4, 0, 1), Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.SOUTH));
            }
            case 20 -> {
                check("a piston beside another block goes out", level.getBlockState(at.offset(4, 0, 1)).getValue(PistonBaseBlock.EXTENDED));
                check("it stands before the piston", stands() && !level.getBlockState(at.east()).getValue(PistonBaseBlock.EXTENDED));
                level.setBlockAndUpdate(at.east(), Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(at.above(), Blocks.WATER.defaultBlockState());
            }
            case 80 -> {
                check("water came down beside it", !level.getFluidState(at.south()).isEmpty());
                check("it stands in the water", stands());
                level.setBlockAndUpdate(at.above(), Blocks.AIR.defaultBlockState());
            }
            case 160 -> {
                for (GameType mode : List.of(GameType.SURVIVAL, GameType.CREATIVE)) {
                    player.setGameMode(mode);
                    player.gameMode.destroyBlock(at);
                    check("another mayor's stands in " + mode.getName(), stands() && dropped() == 0);
                }
                player.setGameMode(GameType.SURVIVAL);
                put(player.getUUID());
                player.gameMode.destroyBlock(at);
                check("their own is broken and drops", !stands() && dropped() == 1);
                player.setGameMode(GameType.CREATIVE);
                player.sendSystemMessage(Component.literal(DONE + wrong));
            }
            default -> {
            }
        }
    }

    private long dropped() {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(1.5), item -> HolidayItem.is(item.getItem())).size();
    }

    /** The client's part. */
    static final class View {
        private final Minecraft minecraft = Minecraft.getInstance();
        private final Scenes steps = new Scenes(20, 60, () -> { });

        View() {
            steps.scene("block", this::play);
        }

        private boolean before() {
            return minecraft.hitResult instanceof BlockHitResult hit && minecraft.level.getBlockState(hit.getBlockPos()).getBlock() instanceof HolidayBlock
                    && minecraft.level.getBlockEntity(hit.getBlockPos()) instanceof HolidayBlockEntity signed && signed.note().isPresent();
        }

        private void play() {
            steps.calm();
            steps.add(this::before);
            steps.shot("label");
            steps.add(() -> {
                minecraft.gameMode.destroyBlock(((BlockHitResult) minecraft.hitResult).getBlockPos());
                if (!before()) {
                    steps.fail("another mayor's block is gone on the client");
                }
                minecraft.player.connection.sendChat(GO);
                return true;
            });
            steps.add(() -> {
                String done = steps.chat().stream().filter(line -> line.startsWith(DONE)).findFirst().orElse(null);
                if (done != null && !done.equals(DONE + "[]")) {
                    steps.fail(done);
                }
                return done != null;
            });
        }

        boolean tick() {
            return steps.tick();
        }
    }
}
