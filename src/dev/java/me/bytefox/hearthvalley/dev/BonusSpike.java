package me.bytefox.hearthvalley.dev;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;

/**
 * Spike 006: colony bonuses without mixins. Speed, luck (fishing) and health are attribute modifiers that hold only
 * while the player is in the colony; a bigger harvest is a global loot modifier ({@link SpikeHarvest}).
 */
final class BonusSpike {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "spike_bonus");
    private static final int AWAY_AT = 100;
    private static final int BACK_AT = 200;

    private final ServerPlayer player;
    private final IColony colony;
    private final StringBuilder failures = new StringBuilder();
    private int ticks;

    BonusSpike(ServerPlayer player, IColony colony) {
        this.player = player;
        this.colony = colony;
    }

    void tick() {
        ticks++;
        // What the mod would do every second: bonuses on in the colony, off outside.
        boolean inColony = IColonyManager.getInstance().getColonyByPosFromWorld(player.level(), player.blockPosition()) != null;
        apply(Attributes.MOVEMENT_SPEED, 0.10, inColony);
        apply(Attributes.LUCK, 1.0, inColony);
        apply(Attributes.MAX_HEALTH, 4.0, inColony);
        if (ticks == 20) {
            check("in the colony", true);
            harvest();
        } else if (ticks == AWAY_AT) {
            var center = colony.getCenter();
            player.teleportTo(center.getX() + 3000.5, 200, center.getZ() + 0.5);
        } else if (ticks == AWAY_AT + 40) {
            check("3000 blocks away", false);
        } else if (ticks == BACK_AT) {
            var center = colony.getCenter();
            player.teleportTo(center.getX() + 0.5, center.getY() + 1, center.getZ() + 0.5);
        } else if (ticks == BACK_AT + 40) {
            check("back in the colony", true);
            LiveRuns.report(failures.isEmpty() ? "PASS, bonuses hold in the colony only" : "FAIL," + failures);
            LiveRuns.done();
        }
    }

    private void apply(Holder<Attribute> attribute, double amount, boolean on) {
        var instance = player.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        boolean has = instance.hasModifier(ID);
        if (on && !has) {
            var operation = attribute == Attributes.MOVEMENT_SPEED ? AttributeModifier.Operation.ADD_MULTIPLIED_BASE
                    : AttributeModifier.Operation.ADD_VALUE;
            instance.addTransientModifier(new AttributeModifier(ID, amount, operation));
        } else if (!on && has) {
            instance.removeModifier(ID);
        }
    }

    private void check(String where, boolean expected) {
        double speed = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
        double luck = player.getAttributeValue(Attributes.LUCK);
        double health = player.getAttributeValue(Attributes.MAX_HEALTH);
        boolean on = player.getAttribute(Attributes.MOVEMENT_SPEED).hasModifier(ID);
        LiveRuns.report("{}: speed {}, luck {}, max health {}, bonus {}", where, String.format("%.4f", speed), luck, health, on);
        if (on != expected || (expected && (luck < 1 || health < 24))) {
            failures.append(" ").append(where);
        }
    }

    /** Ripe wheat broken by the player: drops without and with the harvest modifier. */
    private void harvest() {
        var level = player.serverLevel();
        BlockPos pos = player.blockPosition();
        var ripe = Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, CropBlock.MAX_AGE);
        ItemStack hoe = new ItemStack(Items.IRON_HOE);
        SpikeHarvest.on = false;
        long plain = wheat(Block.getDrops(ripe, level, pos, null, player, hoe));
        SpikeHarvest.on = true;
        long bigger = wheat(Block.getDrops(ripe, level, pos, null, player, hoe));
        SpikeHarvest.on = false;
        LiveRuns.report("ripe wheat drops {} wheat, with the modifier {}; the modifier saw the player: {}", plain, bigger,
                SpikeHarvest.sawPlayer);
        if (bigger <= plain || !SpikeHarvest.sawPlayer) {
            failures.append(" harvest");
        }
    }

    private static long wheat(java.util.List<ItemStack> drops) {
        return drops.stream().filter(s -> s.is(Items.WHEAT)).mapToLong(ItemStack::getCount).sum();
    }
}
