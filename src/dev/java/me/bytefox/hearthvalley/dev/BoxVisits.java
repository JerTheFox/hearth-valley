package me.bytefox.hearthvalley.dev;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.core.entity.citizen.EntityCitizen;
import me.bytefox.hearthvalley.calendar.GiftBoxBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * {@code exchange-visits}: ordinary days in which no colonist is moved. Again and again the mayor hides a present at the home
 * of somebody who is elsewhere, the next calendar day begins, and the mayor walks up to the box and waits: how long until it
 * is opened before their eyes, in the morning, at midday and in the evening.
 */
final class BoxVisits {
    private static final int DAY = 24000;
    /** From 60 on a colonist stops eating. */
    private static final int FULL = 100;
    private static final int DAYS = Integer.getInteger("hearthvalley.liveRun.days", 4);
    /** When the mayor comes to a box, in ticks of the day. */
    private static final int[] TIMES = {500, 2000, 3500, 5000, 6500, 8000, 9500, 10800};
    /** How long they wait. */
    private static final int PATIENCE = 1180;

    /** What came of one box. */
    private record Seen(String when, boolean worker, int seconds) {
    }

    private final ServerPlayer player;
    private final ServerLevel level;
    private final IColony colony;
    private final Set<String> had = new HashSet<>();
    private final List<Seen> seen = new ArrayList<>();
    private long began = -1;
    private int next;
    private BlockPos box;
    private ICitizenData whom;
    private int since;
    private int from;
    private int ticks;

    private BoxVisits(ServerPlayer player, IColony colony) {
        this.player = player;
        this.level = player.serverLevel();
        this.colony = colony;
    }

    static Runnable start(ServerPlayer player, IColony colony) {
        return new BoxVisits(player, colony)::tick;
    }

    private void run(String command) {
        player.server.getCommands().performPrefixedCommand(player.createCommandSourceStack().withPermission(4).withSuppressedOutput(), command);
    }

    private void tick() {
        if (began < 0) {
            run("difficulty peaceful");
            run("weather clear 1000000");
            run("gamerule doDaylightCycle true");
            run("time add " + (DAY - level.getDayTime() % DAY));
            player.setGameMode(GameType.CREATIVE);
            began = level.getDayTime();
            player.server.tickRateManager().setTickRate(20 * LiveRuns.speed());
            return;
        }
        if (++ticks % 100 == 0) {
            // Nobody serves food here, and whoever has begun to look for it goes on until they are full.
            colony.getCitizenManager().getCitizens().forEach(one -> one.setSaturation(FULL));
        }
        if (box != null) {
            waits();
            return;
        }
        long now = level.getDayTime() - began;
        if (next >= DAYS * TIMES.length) {
            tell();
            LiveRuns.done();
        } else if (now >= (long) next / TIMES.length * DAY + TIMES[next % TIMES.length]) {
            hide(TIMES[next % TIMES.length]);
            next++;
        }
    }

    private static String when(int time) {
        return time < 4500 ? "morning" : time < 9000 ? "midday" : "evening";
    }

    private static boolean works(ICitizenData one) {
        return one.getJob() != null;
    }

    private static BlockPos body(ICitizenData one) {
        return one.getEntity().orElseThrow().blockPosition();
    }

    /** For one who hasn't had a box at this time of the day yet and is away from home, workers first. */
    private void hide(int time) {
        String when = when(time);
        List<ICitizenData> people = colony.getCitizenManager().getCitizens().stream().filter(one -> !one.isChild() && one.getHomeBuilding() != null
                && one.getEntity().isPresent() && body(one).distSqr(BoxCheck.Day.outside(level, one.getHomeBuilding().getPosition())) > 10 * 10).toList();
        whom = people.stream().min(Comparator.comparing((ICitizenData one) -> had.contains(when + one.getId())).thenComparing(one -> !works(one))
                .thenComparing(ICitizenData::getId)).orElse(null);
        if (whom == null) {
            LiveRuns.report("{}: everybody is at home", when);
            return;
        }
        had.add(when + whom.getId());
        run("hvdebug festival reset");
        run("hvdebug holiday gift_exchange");
        run("hvdebug festival box " + whom.getName());
        box = BoxCheck.Day.outside(level, whom.getHomeBuilding().getPosition());
        int slot = IntStream.range(0, 36).filter(at -> player.getInventory().getItem(at).getItem() instanceof GiftBoxBlock.Box).findFirst().orElse(-1);
        ItemStack stack = slot < 0 ? ItemStack.EMPTY : player.getInventory().getItem(slot).copy();
        player.getInventory().clearContent();
        player.teleportTo(box.getX() + 40.5, box.getY() + 20, box.getZ() + 0.5);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(box.below()).add(0, 0.5, 0), Direction.UP, box.below(), false)));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND));
        level.getBlockState(box).useItemOn(player.getMainHandItem(), level, player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(box), Direction.UP, box, false));
        player.getInventory().clearContent();
        if (!full()) {
            LiveRuns.report("FAIL, no box for {} at {}: {}", whom.getName(), box, level.getBlockState(box));
            LiveRuns.done();
            return;
        }
        run("hvdebug calendar next");
        player.teleportTo(level, box.getX() + 0.5, box.getY(), box.getZ() + 4.5, 180, 20);
        since = 0;
        from = (int) Math.sqrt(body(whom).distSqr(box));
    }

    private boolean full() {
        return level.getBlockState(box).toString().contains("full=true");
    }

    private void waits() {
        since++;
        boolean opened = !full();
        if (!opened && since < PATIENCE) {
            return;
        }
        long time = (level.getDayTime() - began) % DAY;
        BlockPos body = whom.getEntity().isPresent() ? body(whom) : null;
        LiveRuns.report("{} {} ({}), set out {} blocks off: {} after {} s, now {} blocks off, {}", when((int) time - since), whom.getName(),
                works(whom) ? whom.getJob().getJobRegistryEntry().getKey().getPath() : "no job", from, opened ? "opened" : "NOT opened", since / 20,
                body == null ? "?" : (int) Math.sqrt(body.distSqr(box)),
                whom.getEntity().filter(EntityCitizen.class::isInstance).map(one -> "" + ((EntityCitizen) one).getCitizenAI().getState()).orElse("no body"));
        seen.add(new Seen(when((int) time - since), works(whom), opened ? since / 20 : -1));
        if (!opened) {
            run("hvdebug festival reset");
        }
        box = null;
    }

    private void tell() {
        for (String when : List.of("morning", "midday", "evening")) {
            for (boolean worker : new boolean[]{true, false}) {
                List<Seen> those = seen.stream().filter(one -> one.when().equals(when) && one.worker() == worker).toList();
                List<Integer> seconds = those.stream().map(Seen::seconds).filter(one -> one >= 0).sorted().toList();
                LiveRuns.report("{}, {}: {} of {} opened, seconds {}", when, worker ? "workers" : "no job", seconds.size(), those.size(), seconds);
            }
        }
        LiveRuns.report("PASS, {} of {} opened before the mayor's eyes", seen.stream().filter(one -> one.seconds() >= 0).count(), seen.size());
    }
}
