package me.bytefox.hearthvalley.dev;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import com.ldtteam.structurize.api.RotationMirror;
import com.ldtteam.structurize.blueprints.v1.Blueprint;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.workorders.WorkOrderType;
import com.minecolonies.core.colony.workorders.WorkOrderDecoration;
import me.bytefox.hearthvalley.box.PresentBoxBlock;
import me.bytefox.hearthvalley.box.PresentBoxEntity;
import me.bytefox.hearthvalley.calendar.CandleBlock;
import me.bytefox.hearthvalley.calendar.HolidayBlock;
import me.bytefox.hearthvalley.calendar.HolidayBlockEntity;
import me.bytefox.hearthvalley.calendar.HolidayItem;
import me.bytefox.hearthvalley.calendar.HolidayNote;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;

/**
 * HV-25, server side: a real builder puts up a pillar right over two of a holiday's blocks, one where the plan has a stone
 * and one where it has air, then takes it down again. Dirt beside them shows that the ground was cleared. Both blocks have
 * to stand, signed as they were, and the builder has to finish. Then what becomes of one that is broken, saved, or taken away.
 */
final class BuilderCheck {
    private static final String PACK = "Minecolonies Original";
    private static final String PILLAR = "decorations/statues/pillar.blueprint";
    /** Five times the game's speed: half an hour of it. */
    private static final int PATIENCE = 36000;

    private final ServerPlayer player;
    private final IColony colony;
    private final ServerLevel level;
    private final ICitizenData builder;
    private final List<String> failures = new ArrayList<>();
    private final Map<BlockPos, HolidayNote> signed = new LinkedHashMap<>();
    /** Where the plan has blocks, and what. */
    private final Map<BlockPos, BlockState> plan = new LinkedHashMap<>();
    private final BlockPos at;
    private BlockPos dirt;
    private WorkOrderDecoration order;
    private WorkOrderType work = WorkOrderType.BUILD;
    private int ticks;

    private BuilderCheck(ServerPlayer player, IColony colony, ICitizenData builder) {
        this.player = player;
        this.colony = colony;
        this.level = (ServerLevel) colony.getWorld();
        this.builder = builder;
        BlockPos hut = builder.getWorkBuilding().getPosition();
        BlockPos free = hut.offset(18, 0, 18);
        at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, free);
        BlockPos.betweenClosed(at.offset(-9, -1, -5), at.offset(9, 6, 5)).forEach(pos -> level.setBlockAndUpdate(pos,
                pos.getY() < at.getY() ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState()));
    }

    static Runnable start(ServerPlayer player, IColony colony) {
        ICitizenData builder = colony.getCitizenManager().getCitizens().stream().filter(one -> one.getJob() != null && one.getWorkBuilding() != null
                && one.getJob().getJobRegistryEntry().getKey().getPath().equals("builder") && one.getEntity().isPresent()).findFirst().orElse(null);
        if (builder == null) {
            LiveRuns.report("FAIL, no builder");
            return () -> { };
        }
        return new BuilderCheck(player, colony, builder)::tick;
    }

    private void tick() {
        if (ticks++ == 0) {
            level.setDayTime(level.getDayTime() / 24000 * 24000 + 24000 + 1000);
            player.teleportTo(at.getX(), at.getY() + 3, at.getZ() + 6);
            order();
        }
        if (ticks % 200 == 0) {
            supply();
            if (ticks % 2000 == 0) {
                LiveRuns.report("{} at {}, {}", work, order.getStage(), builder.getEntity().map(body -> body.blockPosition()).orElse(null));
            }
        }
        if (ticks > PATIENCE) {
            failures.add("the builder never finished: " + order.getWorkOrderType() + " at " + order.getStage() + ", " + builder.getStatus());
            finish();
        } else if (ticks % 20 == 0 && order.getBlueprint() != null && plan.isEmpty()) {
            prepare(order.getBlueprint());
        } else if (ticks % 20 == 0 && !plan.isEmpty() && colony.getWorkManager().getWorkOrder(order.getID()) == null) {
            done();
        }
    }

    private void order() {
        order = WorkOrderDecoration.create(work, PACK, PILLAR, "Pillar", at, RotationMirror.NONE, 0);
        order.setColony(colony);
        order.loadBlueprint(level, plan -> LiveRuns.report("plan {}", plan));
    }

    /** The two blocks where the pillar goes, and the order for it. */
    private void prepare(Blueprint blueprint) {
        BlockPos corner = at.subtract(blueprint.getPrimaryBlockOffset());
        BlockPos solid = null;
        BlockPos empty = null;
        for (int y = 0; y < blueprint.getSizeY(); y++) {
            for (int x = 0; x < blueprint.getSizeX(); x++) {
                for (int z = 0; z < blueprint.getSizeZ(); z++) {
                    BlockState state = blueprint.getBlockState(new BlockPos(x, y, z));
                    BlockPos pos = corner.offset(x, y, z);
                    if (state.isAir()) {
                        dirt = empty != null && dirt == null ? pos : dirt;
                        empty = empty == null ? pos : empty;
                    } else {
                        plan.put(pos, state);
                        solid = y == 1 && solid == null ? pos : solid;
                    }
                }
            }
        }
        LiveRuns.report("a pillar of {} blocks at {}, signed blocks at {} (stone in the plan) and {} (air), dirt at {}", plan.size(), at, solid, empty, dirt);
        level.setBlockAndUpdate(dirt, Blocks.DIRT.defaultBlockState());
        sign(solid);
        sign(empty);
        supply();
        send();
    }

    private void send() {
        colony.getWorkManager().addWorkOrder(order, false);
        order.setClaimedBy(builder.getWorkBuilding().getPosition());
    }

    private static boolean presents() {
        return LiveRuns.run().equals("builder-present");
    }

    /** HV-29: the same with a gift box for any day, a diamond in it. */
    private void fill(BlockPos pos) {
        level.setBlockAndUpdate(pos, PresentBoxBlock.BOX.get().defaultBlockState());
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND));
        player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND, new BlockHitResult(pos.getCenter(), Direction.UP, pos, false));
    }

    private boolean full(BlockPos pos) {
        return level.getBlockEntity(pos) instanceof PresentBoxEntity box && box.present().is(Items.DIAMOND);
    }

    private void sign(BlockPos pos) {
        HolidayNote note = new HolidayNote(UUID.randomUUID(), "?", 5, 0, 6, 1, player.getUUID(), Map.of("name", "Rowan Ellis"));
        if (presents()) {
            fill(pos);
            signed.put(pos, note);
            return;
        }
        // The Night of Remembrance's own, or the one that has only what all of them share.
        HolidayBlock block = LiveRuns.run().equals("builder-candle") ? CandleBlock.CANDLE.get() : SignedBlock.block;
        level.setBlockAndUpdate(pos, block.defaultBlockState());
        block.setPlacedBy(level, pos, level.getBlockState(pos), player, HolidayItem.write(new ItemStack(block), note));
        signed.put(pos, note);
    }

    /** The builder has tools and whatever the plan takes, and isn't hungry. */
    private void supply() {
        builder.setSaturation(20);
        builder.getInventory();
        Stream.concat(Stream.of(Items.WOODEN_SHOVEL, Items.WOODEN_PICKAXE, Items.WOODEN_AXE).map(ItemStack::new),
                plan.values().stream().map(BlockState::getBlock).distinct().map(block -> new ItemStack(block, 32))).forEach(given -> {
            ItemStack stack = given;
            var inventory = builder.getInventory();
            for (int slot = 0; slot < inventory.getSlots(); slot++) {
                if (inventory.getStackInSlot(slot).is(stack.getItem())) {
                    return;
                }
            }
            for (int slot = 0; slot < inventory.getSlots() && !stack.isEmpty(); slot++) {
                stack = inventory.insertItem(slot, stack, false);
            }
        });
    }

    private void done() {
        String when = work + ": ";
        check(when + "dirt is still there", !level.getBlockState(dirt).is(Blocks.DIRT));
        long built = plan.entrySet().stream().filter(one -> !signed.containsKey(one.getKey()) && level.getBlockState(one.getKey()).is(one.getValue().getBlock())).count();
        long gone = plan.keySet().stream().filter(pos -> !signed.containsKey(pos) && level.getBlockState(pos).isAir()).count();
        LiveRuns.report("{}: after {} ticks {} of {} stones stand, {} places are empty", work, ticks, built, plan.size() - 1, gone);
        check(when + built + " stones built, " + gone + " taken down", (work == WorkOrderType.BUILD ? built : gone) == plan.size() - 1);
        signed.forEach((pos, note) -> check(when + "the block at " + pos + " is " + level.getBlockState(pos) + " " + level.getBlockEntity(pos),
                presents() ? full(pos) : level.getBlockEntity(pos) instanceof HolidayBlockEntity block && block.note().filter(note::equals).isPresent()));
        if (work == WorkOrderType.BUILD && failures.isEmpty()) {
            work = WorkOrderType.REMOVE;
            order();
            send();
            return;
        }
        if (!presents()) {
            broken();
        }
        finish();
    }

    /** One is broken and drops signed, one is saved and read, and taken away without a trace. */
    private void broken() {
        List<BlockPos> places = List.copyOf(signed.keySet());
        BlockPos first = places.get(0);
        level.destroyBlock(first, true);
        List<HolidayNote> dropped = dropped(first);
        check("broken, it dropped " + dropped, dropped.equals(List.of(signed.get(first))));
        BlockPos last = places.get(1);
        BlockEntity again = BlockEntity.loadStatic(last, level.getBlockState(last), level.getBlockEntity(last).saveWithFullMetadata(level.registryAccess()),
                level.registryAccess());
        check("read again it is " + again, again instanceof HolidayBlockEntity block && block.note().filter(signed.get(last)::equals).isPresent());
        try {
            var vanish = HolidayBlock.class.getDeclaredMethod("vanish", Level.class, BlockPos.class);
            vanish.setAccessible(true);
            vanish.invoke(null, level, last);
        } catch (ReflectiveOperationException e) {
            failures.add(e.toString());
        }
        check("taken away it left " + level.getBlockState(last) + " " + dropped(last), level.getBlockState(last).isAir() && dropped(last).isEmpty());
    }

    private List<HolidayNote> dropped(BlockPos pos) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1.2), item -> HolidayItem.is(item.getItem())
                && HolidayItem.read(item.getItem()).filter(signed.get(pos)::equals).isPresent()).stream().map(item -> HolidayItem.read(item.getItem()).orElseThrow()).toList();
    }

    private void check(String what, boolean good) {
        if (!good) {
            failures.add(what);
        }
    }

    private void finish() {
        LiveRuns.report(failures.isEmpty() ? "PASS, the builder built and took down around the signed blocks" : "FAIL, " + String.join("; ", failures));
        LiveRuns.done();
    }
}
