package me.bytefox.hearthvalley.calendar;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/** {@link BoxWorld} in the game. */
final class WorldBoxes implements BoxWorld {
    private static ServerLevel level(GlobalPos at) {
        return ServerLifecycleHooks.getCurrentServer().getLevel(at.dimension());
    }

    @Override
    public void show(GlobalPos at, boolean full) {
        ServerLevel level = level(at);
        if (level != null && level.isLoaded(at.pos())) {
            GiftBoxBlock.show(level, at.pos(), full);
        }
    }

    @Override
    public void vanish(GlobalPos at) {
        ServerLevel level = level(at);
        if (level != null && level.isLoaded(at.pos()) && level.getBlockState(at.pos()).getBlock() instanceof GiftBoxBlock) {
            HolidayBlock.vanish(level, at.pos());
        }
    }

    @Override
    public void drop(GlobalPos at, ItemStack stack) {
        ServerLevel level = level(at);
        if (level == null) {
            level = ServerLifecycleHooks.getCurrentServer().overworld();
        }
        // Its place has to be there for the thing to be saved with it.
        level.getChunk(at.pos());
        ItemEntity lying = new ItemEntity(level, at.pos().getX() + 0.5, at.pos().getY() + 0.5, at.pos().getZ() + 0.5, stack, 0, 0, 0);
        lying.setUnlimitedLifetime();
        level.addFreshEntity(lying);
    }

    @Override
    public HolderLookup.Provider registries() {
        return ServerLifecycleHooks.getCurrentServer().registryAccess();
    }
}
