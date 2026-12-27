package me.bytefox.hearthvalley.dev;

import java.util.List;

import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.jobs.IJob;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;

/** The server's part of {@link PresentCheck}: a colonist of any trade writes, and what came is put to use. */
final class PresentSetup {
    /** What the client asks for in the chat, in words. */
    static final String ASK = "[live run] present ";
    /** What the server answers. */
    static final String ANSWER = "[live run] present: ";

    private static ServerPlayer player;
    private static IColony colony;
    private static ICitizenData writer;

    private PresentSetup() {
    }

    static void start(ServerPlayer who, IColony where) {
        player = who;
        colony = where;
        writer = colony.getCitizenManager().getCitizens().stream().filter(c -> !c.isChild() && c.getJob() != null && !c.getJob().isGuard())
                .min(java.util.Comparator.comparingInt(ICitizenData::getId)).orElseThrow();
        for (String command : List.of("difficulty peaceful", "gamerule doDaylightCycle false", "time set day", "hvdebug friendship " + writer.getId() + " 100")) {
            EffectsCheck.command(player, command);
        }
        player.setGameMode(GameType.SURVIVAL);
        player.sendSystemMessage(Component.literal(RefuseSpike.COLONIST + writer.getId()));
    }

    static void asked(String words) {
        String[] what = words.split(" ");
        String answer = switch (what[0]) {
            case "write" -> write(what[1], what[2]);
            case "fill" -> fill();
            case "empty" -> EffectsCheck.command(player, "clear @s minecraft:dirt");
            case "feet" -> "" + player.serverLevel().getEntitiesOfClass(ItemEntity.class, new AABB(player.blockPosition()).inflate(4)).stream()
                    .map(item -> item.getItem().toString()).toList();
            case "use" -> use();
            case "hand" -> what[1].equals("book") ? EffectsCheck.command(player, "hvdebug book give")
                    : "all in the inventory: " + me.bytefox.hearthvalley.HandOver.give(player,
                            new ItemStack(me.bytefox.hearthvalley.calendar.BouquetItem.BOUQUET.get()));
            case "mode" -> mode(GameType.byName(what[1]));
            default -> "?";
        };
        LiveRuns.report("{}: {}", words, answer);
        player.sendSystemMessage(Component.literal(ANSWER + words + ": " + answer));
    }

    /** The colonist writes as one of this trade, or of none: the job is theirs for this one command, MineColonies doesn't notice. */
    private static String write(String job, String tier) {
        IJob<?> own = writer.getJob();
        try {
            play(job.equals("none") ? null : IMinecoloniesAPI.getInstance().getJobRegistry().get(ResourceLocation.fromNamespaceAndPath("minecolonies", job)).produceJob(writer));
            return EffectsCheck.command(player, "hvdebug letter " + writer.getId() + " " + tier);
        } finally {
            play(own);
        }
    }

    private static void play(IJob<?> job) {
        try {
            var field = com.minecolonies.core.colony.CitizenData.class.getDeclaredField("job");
            field.setAccessible(true);
            field.set(writer, job);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String mode(GameType mode) {
        player.setGameMode(mode);
        return mode.getName();
    }

    private static String fill() {
        while (player.getInventory().getFreeSlot() >= 0) {
            player.getInventory().setItem(player.getInventory().getFreeSlot(), new ItemStack(Items.DIRT, 64));
        }
        return "no room left";
    }

    /** The banner and the hive from the letters are put up as a player would; the compass is asked where it points. */
    private static String use() {
        StringBuilder said = new StringBuilder();
        BlockPos at = player.blockPosition().relative(player.getDirection(), 2);
        var level = player.serverLevel();
        for (ItemStack stack : List.copyOf(player.getInventory().items)) {
            if (stack.is(Items.COMPASS) && stack.has(DataComponents.LODESTONE_TRACKER)) {
                var points = stack.get(DataComponents.LODESTONE_TRACKER).target().orElseThrow().pos();
                var hall = colony.getServerBuildingManager().getTownHall().getPosition();
                said.append(points.equals(hall) ? "compass right; " : "compass WRONG " + points + ", the hall is at " + hall + "; ");
            } else if (stack.is(Items.PINK_BANNER) || stack.is(Items.BEEHIVE)) {
                boolean banner = stack.is(Items.PINK_BANNER);
                BlockPos spot = banner ? at : at.relative(player.getDirection().getClockWise());
                level.setBlockAndUpdate(spot.below(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                level.removeBlock(spot, false);
                Component name = stack.getHoverName();
                var hit = new BlockHitResult(spot.below().getCenter().add(0, 0.5, 0), net.minecraft.core.Direction.UP, spot.below(), false);
                stack.copy().useOn(new net.minecraft.world.item.context.UseOnContext(level, player, InteractionHand.MAIN_HAND, stack.copy(), hit));
                if (banner) {
                    var drops = net.minecraft.world.level.block.Block.getDrops(level.getBlockState(spot), level, spot, level.getBlockEntity(spot));
                    ItemStack back = drops.isEmpty() ? ItemStack.EMPTY : drops.get(0);
                    said.append(back.getHoverName().equals(name) ? "banner keeps its name; " : "banner is WRONG, " + back + "; ");
                } else {
                    int bees = level.getBlockEntity(spot) instanceof BeehiveBlockEntity hive ? hive.getOccupantCount() : -1;
                    said.append(bees == 3 ? "hive has 3 bees; " : "hive is WRONG, " + bees + " bees; ");
                }
            }
        }
        return said.toString();
    }
}
