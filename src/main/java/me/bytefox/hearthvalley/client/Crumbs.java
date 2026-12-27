package me.bytefox.hearthvalley.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.extensions.common.IClientBlockExtensions;

/**
 * What flies off a small block that breaks. The game throws crumbs for every box its outline is cut into, so a gift box
 * would make as many as a whole block of stone; this is one handful, spread over it.
 */
final class Crumbs implements IClientBlockExtensions {
    private static final int SIDE = 3;

    @Override
    public boolean addDestroyEffects(BlockState state, Level level, BlockPos at, ParticleEngine engine) {
        AABB box = state.getShape(level, at).bounds();
        for (int i = 0; i < SIDE * SIDE * SIDE; i++) {
            double x = (i % SIDE + 0.5) / SIDE;
            double y = (i / SIDE % SIDE + 0.5) / SIDE;
            double z = (i / (SIDE * SIDE) + 0.5) / SIDE;
            engine.add(new TerrainParticle((ClientLevel) level, at.getX() + box.minX + x * box.getXsize(), at.getY() + box.minY + y * box.getYsize(),
                    at.getZ() + box.minZ + z * box.getZsize(), x - 0.5, y - 0.5, z - 0.5, state, at).updateSprite(state, at));
        }
        return true;
    }
}
