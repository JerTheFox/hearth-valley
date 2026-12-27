package me.bytefox.hearthvalley.dev;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import me.bytefox.hearthvalley.calendar.Errand;
import me.bytefox.hearthvalley.calendar.GiftBoxBlock;
import me.bytefox.hearthvalley.colony.Colonies;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** What a player can't be shown of the Gift Exchange, on the server alone. */
final class BoxCheck {
    private BoxCheck() {
    }

    /**
     * {@code exchange-day}: nobody is moved for two days, and every second it is noted which of the grown-ups is awake
     * within 8 blocks of where their box could stand: on open ground by the home, and in the home itself. {@code free}
     * leaves out whoever wouldn't open it then, on their way to bed first of all; 16 blocks are there to compare.
     */
    static final class Day {
        private static final int EVERY = 20;
        private static final int DAY = 24000;
        private static final int DAYS = Integer.getInteger("hearthvalley.liveRun.days", 2);

        /** The seconds of the day somebody was by the place, by day. */
        private static final class Seen {
            final String what;
            final BlockPos at;
            final int reach;
            final boolean free;
            final List<List<Integer>> days = new ArrayList<>(IntStream.range(0, DAYS).mapToObj(day -> (List<Integer>) new ArrayList<Integer>()).toList());

            Seen(String what, BlockPos at, int reach, boolean free) {
                this.what = what + " " + reach + (free ? " free" : "");
                this.at = at;
                this.reach = reach;
                this.free = free;
            }
        }

        private final ServerPlayer player;
        private final IColony colony;
        private final Errand errand = errand();
        private final Map<ICitizenData, List<Seen>> places = new LinkedHashMap<>();
        private int ticks;

        private Day(ServerPlayer player, IColony colony) {
            this.player = player;
            this.colony = colony;
        }

        static Runnable start(ServerPlayer player, IColony colony) {
            return new Day(player, colony)::tick;
        }

        private void run(String command) {
            player.server.getCommands().performPrefixedCommand(player.server.createCommandSourceStack().withSuppressedOutput(), command);
        }

        private void tick() {
            ServerLevel level = player.serverLevel();
            if (ticks++ == 0) {
                run("difficulty peaceful");
                run("weather clear 1000000");
                run("gamerule doDaylightCycle true");
                player.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
                run("time add " + (DAY - level.getDayTime() % DAY));
                for (ICitizenData one : colony.getCitizenManager().getCitizens()) {
                    if (!one.isChild() && one.getHomeBuilding() != null) {
                        BlockPos home = one.getHomeBuilding().getPosition();
                        BlockPos ground = outside(level, home);
                        places.put(one, List.of(new Seen("outside", ground, 8, false), new Seen("outside", ground, 8, true), new Seen("outside", ground, 16, true),
                                new Seen("at home", home, 8, false), new Seen("at home", home, 8, true), new Seen("at home", home, 16, true)));
                    }
                }
                // Not at a sprint: MineColonies looks for paths beside the game and wouldn't keep up.
                player.server.tickRateManager().setTickRate(20 * LiveRuns.speed());
                return;
            }
            if (ticks % 100 == 0) {
                // Nobody serves food here, and whoever has begun to look for it goes on until they are full, at 60.
                colony.getCitizenManager().getCitizens().forEach(one -> one.setSaturation(100));
            }
            if (ticks % EVERY != 0) {
                return;
            }
            int day = ticks / DAY;
            if (day >= DAYS) {
                tell();
                LiveRuns.done();
                return;
            }
            places.forEach((one, seen) -> {
                if (Colonies.awake(one)) {
                    BlockPos body = one.getEntity().orElseThrow().blockPosition();
                    boolean free = !errand.busy(one);
                    seen.stream().filter(place -> place.at.distSqr(body) <= place.reach * place.reach && (free || !place.free)).forEach(place -> place.days.get(day).add(ticks % DAY));
                }
            });
        }

        /** The mod's own word on who is busy; it keeps the class to itself. */
        private static Errand errand() {
            try {
                var made = Class.forName("me.bytefox.hearthvalley.calendar.WorldCandles").getDeclaredConstructor();
                made.setAccessible(true);
                return (Errand) made.newInstance();
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }

        /** Level ground under the sky, the nearest to the home, as a player would choose it. */
        static BlockPos outside(ServerLevel level, BlockPos home) {
            return BlockPos.betweenClosedStream(home.offset(-15, 0, -15), home.offset(15, 0, 15))
                    .map(at -> level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, at)).filter(at -> Math.abs(at.getY() - home.getY()) < 6)
                    .filter(at -> level.getBlockState(at.below()).isSolidRender(level, at.below()))
                    .filter(at -> BlockPos.betweenClosedStream(at.offset(-1, 0, -1), at.offset(1, 0, 1))
                            .allMatch(near -> level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, near).getY() == at.getY()))
                    .min(Comparator.comparingDouble(at -> at.distSqr(home))).orElse(home).immutable();
        }

        private void tell() {
            places.forEach((one, seen) -> seen.forEach(place -> {
                for (int day = 0; day < DAYS; day++) {
                    LiveRuns.report("day {} {} ({}), box {}: {} s, {}", day + 1, one.getName(), one.getJob() == null ? "no job" : one.getJob().getJobRegistryEntry().getKey().getPath(),
                            place.what, place.days.get(day).size() * EVERY / 20, spans(place.days.get(day)));
                }
            }));
            LiveRuns.report("PASS, {} grown-ups with a home watched for {} days", places.size(), DAYS);
        }

        /** From when to when they were there, in ticks of the day, a break of less than ten seconds left out. */
        private static List<String> spans(List<Integer> ticks) {
            List<String> spans = new ArrayList<>();
            int from = -1;
            for (int i = 0; i < ticks.size(); i++) {
                from = from < 0 ? ticks.get(i) : from;
                if (i + 1 == ticks.size() || ticks.get(i + 1) - ticks.get(i) > 200) {
                    spans.add(from + "-" + ticks.get(i));
                    from = -1;
                }
            }
            return spans;
        }
    }

    /**
     * {@code exchange-delete}: the colony is deleted while its mayor lies dead far away and nothing near the box is loaded.
     * The present has to lie there when the place is next read from the disk, and the box to be gone.
     */
    static final class Delete {
        private static final int FAR = 5000;
        private static final int PATIENCE = 4000;

        private final ServerPlayer player;
        private final ServerLevel level;
        private final IColony colony;
        private BlockPos box;
        private int step;
        private int ticks;
        private int waited;

        private Delete(ServerPlayer player, IColony colony) {
            this.player = player;
            this.level = player.serverLevel();
            this.colony = colony;
        }

        /** MineColonies keeps a colony's places in memory while its owner is in the game, wherever they are; a server may turn it off. */
        static void letGo() {
            com.minecolonies.core.MineColonies.getConfig().getServer().forceLoadColony.set(false);
        }

        static Runnable start(ServerPlayer player, IColony colony) {
            return new Delete(player, colony)::tick;
        }

        private void run(String command) {
            player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(4).withSuppressedOutput(), command);
        }

        private void next(String what) {
            LiveRuns.report("{} after {} ticks", what, waited);
            step++;
            waited = 0;
        }

        private void tick() {
            if (++ticks % 20 != 0) {
                return;
            }
            waited += 20;
            if (waited > PATIENCE) {
                LiveRuns.report("FAIL, step {} took too long", step);
                LiveRuns.done();
                return;
            }
            switch (step) {
                case 0 -> hide();
                case 1 -> {
                    if (!level.hasChunk(box.getX() >> 4, box.getZ() >> 4)) {
                        next("the box is out of memory");
                        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                        player.kill();
                        LiveRuns.report("the mayor is dead: {}", player.isDeadOrDying());
                        IColonyManager.getInstance().deleteColonyByDimension(colony.getID(), false, level.dimension());
                    }
                }
                case 2 -> {
                    if (waited >= 200 && !level.hasChunk(box.getX() >> 4, box.getZ() >> 4)) {
                        next("the place is out of memory again");
                        level.setChunkForced(box.getX() >> 4, box.getZ() >> 4, true);
                    }
                }
                default -> {
                    if (waited >= 200) {
                        boolean stands = level.getBlockState(box).getBlock() instanceof GiftBoxBlock;
                        List<ItemStack> lying = level.getEntitiesOfClass(ItemEntity.class, new AABB(box).inflate(4)).stream().map(ItemEntity::getItem).toList();
                        boolean good = !stands && lying.size() == 1 && lying.getFirst().is(Items.DIAMOND) && lying.getFirst().getCount() == 1;
                        LiveRuns.report("{}, the box stands: {}, there lies {}", good ? "PASS" : "FAIL", stands, lying);
                        LiveRuns.done();
                    }
                }
            }
        }

        private void hide() {
            player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            // The place the world starts at is always in memory.
            run("gamerule spawnChunkRadius 0");
            run("hvdebug holiday gift_exchange");
            run("hvdebug festival box");
            int slot = IntStream.range(0, 36).filter(at -> player.getInventory().getItem(at).getItem() instanceof GiftBoxBlock.Box).findFirst().orElseThrow();
            ItemStack stack = player.getInventory().getItem(slot);
            var to = me.bytefox.hearthvalley.calendar.HolidayItem.read(stack).orElseThrow().name("to");
            ICitizenData citizen = colony.getCitizenManager().getCitizens().stream().filter(one -> one.getName().equals(to)).findFirst().orElseThrow();
            citizen.getEntity().ifPresent(body -> body.teleportTo(body.getX() + 60, body.getY() + 20, body.getZ()));
            box = Day.outside(level, citizen.getHomeBuilding().getPosition());
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            BlockHitResult ground = new BlockHitResult(Vec3.atCenterOf(box.below()).add(0, 0.5, 0), Direction.UP, box.below(), false);
            LiveRuns.report("a box for {} at {}: {}", to, box, stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, ground)));
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND));
            level.getBlockState(box).useItemOn(player.getMainHandItem(), level, player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(box), Direction.UP, box, false));
            run("hvdebug festival");
            boolean full = level.getBlockState(box).toString().contains("full=true");
            player.getInventory().clearContent();
            if (!full) {
                LiveRuns.report("FAIL, it is not filled: {}", level.getBlockState(box));
                LiveRuns.done();
                return;
            }
            next("the present is hidden");
            player.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
            player.teleportTo(box.getX() + FAR, 200, box.getZ());
        }
    }
}
