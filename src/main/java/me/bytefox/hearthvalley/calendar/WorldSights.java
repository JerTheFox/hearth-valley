package me.bytefox.hearthvalley.calendar;

import java.util.List;
import java.util.function.BiConsumer;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import it.unimi.dsi.fastutil.ints.IntList;
import me.bytefox.hearthvalley.box.GiftBoxes;
import me.bytefox.hearthvalley.voice.Pacer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * A holiday's sights, all of them only to look at. A rocket of the salute is gone the tick it appears, before the game
 * ever moves it: it hurts nobody, burns nothing and no creature hears it, and the players' games draw the burst.
 */
public final class WorldSights implements Celebrations.Sights {
    private static final int BURSTS = 5;
    private static final int BURST_GAP = Celebrations.SALUTE / BURSTS;
    /** How high over the roofs they burst, and how far over the colonist it still makes sense: not from a mine. */
    private static final int OVER_ROOFS = 9;
    private static final int HIGHEST = 40;
    private static final int[] COLORS = {0xE8B23A, 0xC0392B, 0x3F8F4F, 0x3A6EA5, 0xF4E3B2};
    private static final int BLOWS = 3;
    private static final int BLOW_GAP = 12;
    private static final int WAVES_OF_HAND = 3;
    private static final int HAND_GAP = 8;
    private static final int WAVES = 6;
    private static final int WAVE_GAP = 12;
    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(1, 0.78F, 0.2F), 1);
    private static final int BITES = 4;
    private static final int BITE_GAP = 10;
    private static final int TURN_GAP = 2;

    /** The ribbon's red and its buckle's gold. */
    private static final DustParticleOptions RIBBON = new DustParticleOptions(new Vector3f(0.75F, 0.12F, 0.12F), 1);
    private static final DustParticleOptions BUCKLE = new DustParticleOptions(new Vector3f(0.95F, 0.75F, 0.25F), 0.8F);
    private static final int FLASHES = 4;
    private static final int FLASH_GAP = 8;
    /** Heard for so many times sixteen blocks. */
    private static final float HORN_LOUD = 4;
    private static final int SWINGS = 4;
    private static final int SWING_GAP = 14;
    /** The big salute: how loud it is, in times sixteen blocks, from how far it shows, how long a rocket climbs and its spark's steps. */
    private static final float LOUD = 4;
    private static final int SEEN = 128;
    private static final int CLIMB = 12;
    private static final int CLIMB_STEP = 2;
    private static final int TOLLS = 3;
    private static final int TOLL_GAP = 16;
    private static final int GREETINGS = 3;
    private static final int GREETING_GAP = 14;

    /** The chime after the strike, and the lights that rise from a candle. */
    private static final int CHIME = 12;
    private static final int LIGHTS = 24;
    private static final int LIGHT_GAP = 5;
    /** From how near what came out of a box shows and is taken by whom it was for, how long they look at it first, and a shake of the head. */
    private static final int SHOWN = 48;
    private static final int REACH = 12;
    private static final int SURPRISE = 20;
    private static final int SHAKE = 8;

    private final Pacer pacer;

    public WorldSights(Pacer pacer) {
        this.pacer = pacer;
    }

    /**
     * Five bursts over the roofs above the colonist and the bell beside them. Indoors, where the sky doesn't show, sparks
     * around them as well; deep underground only those.
     */
    @Override
    public void salute(ICitizenData citizen) {
        for (int i = 0; i < BURSTS; i++) {
            int burst = i;
            later(i * BURST_GAP, citizen, (level, body) -> {
                shot(level, body.blockPosition(), burst);
                if (!level.canSeeSky(body.blockPosition().above(2))) {
                    level.sendParticles(ParticleTypes.FIREWORK, body.getX(), body.getY() + 2, body.getZ(), 25, 0.4, 0.3, 0.4, 0.08);
                    golden(level, body, 6);
                }
            });
        }
    }

    @Override
    public boolean salute(IColony colony, BlockPos at, int ticks) {
        if (!(colony.getWorld() instanceof ServerLevel level) || !level.isLoaded(at)) {
            return false;
        }
        for (int i = 0; i < TOLLS; i++) {
            pacer.after(i * TOLL_GAP, () -> level.playSound(null, at, SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, LOUD, 1));
        }
        for (GrandSalute.Burst burst : GrandSalute.of(ticks)) {
            // The spark of the rocket climbs, then it bursts: both only over a place somebody still has loaded.
            pacer.after(burst.tick() - CLIMB, () -> {
                if (level.isLoaded(at)) {
                    level.playSound(null, at, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.NEUTRAL, LOUD / 2, 0.9F + burst.up() % 4 * 0.1F);
                }
            });
            for (int tick = CLIMB; tick > 0; tick -= CLIMB_STEP) {
                int left = tick;
                pacer.after(burst.tick() - left, () -> climb(level, at, burst, 1 - (double) left / CLIMB));
            }
            pacer.after(burst.tick(), () -> {
                if (level.isLoaded(at)) {
                    Vec3 where = over(level, at, burst);
                    burst(level, where.x, where.y, where.z, new FireworkExplosion(burst.shape(), IntList.of(burst.color(), burst.other()),
                            IntList.of(burst.fade()), burst.trail(), burst.twinkle()));
                }
            });
        }
        return true;
    }

    /** Where the rocket bursts: over the roofs, or over the place itself where the roof of the world is above it. */
    private static Vec3 over(ServerLevel level, BlockPos at, GrandSalute.Burst burst) {
        int roofs = level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ());
        return new Vec3(at.getX() + 0.5 + burst.x(), (roofs - at.getY() > HIGHEST ? at.getY() : Math.max(at.getY(), roofs)) + burst.up(),
                at.getZ() + 0.5 + burst.z());
    }

    private static void climb(ServerLevel level, BlockPos at, GrandSalute.Burst burst, double way) {
        if (level.isLoaded(at)) {
            Vec3 where = over(level, at, burst);
            for (ServerPlayer player : level.players()) {
                if (player.blockPosition().closerThan(at, SEEN)) {
                    level.sendParticles(player, ParticleTypes.FIREWORK, true, where.x, where.y - burst.up() * (1 - way), where.z, 2, 0.05, 0.2, 0.05, 0.01);
                }
            }
        }
    }

    /** One burst over the roofs around the place, with the bell beside it first. */
    private static void shot(ServerLevel level, BlockPos at, int burst) {
        if (burst == 0) {
            level.playSound(null, at, SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 2, 1);
        }
        double x = at.getX() + 0.5 + Math.cos(burst * 2.4) * 4;
        double z = at.getZ() + 0.5 + Math.sin(burst * 2.4) * 4;
        double y = Math.max(at.getY(), level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z)))
                + OVER_ROOFS + burst % 3 * 2;
        if (y - at.getY() <= HIGHEST) {
            level.playSound(null, at, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.NEUTRAL, 1, 1);
            burst(level, x, y, z, burst);
        }
    }

    @Override
    public void craft(ICitizenData citizen) {
        for (int i = 1; i <= BLOWS; i++) {
            later(i * BLOW_GAP, citizen, (level, body) -> {
                level.playSound(null, body.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.NEUTRAL, 0.5F, 1.4F);
                golden(level, body, 20);
            });
        }
        for (int i = 0; i < WAVES_OF_HAND; i++) {
            later((BLOWS + 1) * BLOW_GAP + i * HAND_GAP, citizen, (level, body) -> body.swing(InteractionHand.MAIN_HAND, true));
        }
    }

    private static void golden(ServerLevel level, AbstractEntityCitizen body, int sparks) {
        level.sendParticles(ParticleTypes.WAX_ON, body.getX(), body.getY() + 1.4, body.getZ(), sparks, 0.5, 0.6, 0.5, 4);
    }

    private static void burst(ServerLevel level, double x, double y, double z, int number) {
        burst(level, x, y, z, new FireworkExplosion(number % 2 == 0 ? FireworkExplosion.Shape.LARGE_BALL : FireworkExplosion.Shape.STAR,
                IntList.of(COLORS[number % COLORS.length], COLORS[(number + 1) % COLORS.length]), IntList.of(COLORS[(number + 4) % COLORS.length]),
                false, number % 2 == 0));
    }

    private static void burst(ServerLevel level, double x, double y, double z, FireworkExplosion explosion) {
        ItemStack stack = new ItemStack(Items.FIREWORK_ROCKET);
        stack.set(DataComponents.FIREWORKS, new Fireworks(1, List.of(explosion)));
        FireworkRocketEntity rocket = new FireworkRocketEntity(level, x, y, z, stack);
        rocket.setSilent(true);
        if (level.addFreshEntity(rocket)) {
            level.broadcastEntityEvent(rocket, EntityEvent.FIREWORKS_EXPLODE);
            rocket.discard();
        }
    }

    @Override
    public void petals(ICitizenData citizen) {
        for (int i = 0; i < WAVES; i++) {
            later(i * WAVE_GAP, citizen, (level, body) -> {
                level.sendParticles(ParticleTypes.CHERRY_LEAVES, body.getX(), body.getY() + 2.8, body.getZ(), 10, 0.9, 0.3, 0.9, 0);
                level.sendParticles(ParticleTypes.HEART, body.getX(), body.getY() + 1.9, body.getZ(), 2, 0.5, 0.3, 0.5, 0);
            });
        }
    }

    @Override
    public void ribbon(ICitizenData citizen) {
        for (int i = 0; i < FLASHES; i++) {
            later(i * FLASH_GAP, citizen, (level, body) -> {
                level.sendParticles(RIBBON, body.getX(), body.getY() + 1.4, body.getZ(), 14, 0.3, 0.25, 0.3, 0);
                level.sendParticles(BUCKLE, body.getX(), body.getY() + 1.4, body.getZ(), 4, 0.3, 0.25, 0.3, 0);
            });
        }
        later(0, citizen, (level, body) -> {
            level.playSound(null, body.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 1, 1.2F);
            body.swing(InteractionHand.MAIN_HAND, true);
        });
    }

    @Override
    public void horn(ICitizenData citizen) {
        later(0, citizen, (level, body) -> level.playSound(null, body.blockPosition(), SoundEvents.GOAT_HORN_SOUND_VARIANTS.getFirst().value(),
                SoundSource.NEUTRAL, HORN_LOUD, 1.2F));
    }

    @Override
    public void triumph(ICitizenData citizen) {
        for (int i = 0; i < SWINGS; i++) {
            later(i * SWING_GAP, citizen, (level, body) -> {
                body.swing(InteractionHand.MAIN_HAND, true);
                level.playSound(null, body.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.NEUTRAL, 0.6F, 1.2F);
            });
        }
    }

    @Override
    public void crumbs(ICitizenData citizen, ItemStack food) {
        later(0, citizen, (level, body) -> bite(level, body, food));
    }

    /** They stand still for it, so that they stay turned to each other. */
    @Override
    public void share(ICitizenData one, ICitizenData other, ItemStack food) {
        waits(one, other, Celebrations.SHARE);
        waits(other, one, Celebrations.SHARE);
        for (int i = 1; i <= BITES; i++) {
            later(i * BITE_GAP, one, (level, body) -> bite(level, body, food));
            // Not quite together.
            later(i * BITE_GAP + BITE_GAP / 2, other, (level, body) -> bite(level, body, food));
        }
        for (int i = 0; i < 2; i++) {
            for (ICitizenData citizen : List.of(one, other)) {
                later((BITES + 1) * BITE_GAP + i * WAVE_GAP, citizen, (level, body) ->
                        level.sendParticles(ParticleTypes.HEART, body.getX(), body.getY() + 2.1, body.getZ(), 3, 0.4, 0.2, 0.4, 0));
            }
        }
    }

    @Override
    public void waits(ICitizenData citizen, ICitizenData other, int ticks) {
        for (int tick = 0; tick < ticks; tick += TURN_GAP) {
            later(tick, citizen, (level, body) -> other.getEntity().filter(AbstractEntityCitizen::isAlive).ifPresent(neighbor -> {
                body.getNavigation().stop();
                body.getLookControl().setLookAt(neighbor, 30, 30);
            }));
        }
    }

    private static void bite(ServerLevel level, AbstractEntityCitizen body, ItemStack food) {
        level.playSound(null, body.blockPosition(), food.getUseAnimation() == UseAnim.DRINK ? food.getDrinkingSound() : food.getEatingSound(),
                SoundSource.NEUTRAL, 0.6F, 1);
        Vec3 mouth = body.getEyePosition().add(body.getViewVector(1).scale(0.4)).subtract(0, 0.2, 0);
        level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, food), mouth.x, mouth.y, mouth.z, 8, 0.1, 0.1, 0.1, 0.05);
        body.swing(InteractionHand.MAIN_HAND, true);
    }

    @Override
    public void pollen(ICitizenData citizen) {
        for (int i = 0; i < WAVES; i++) {
            later(i * WAVE_GAP, citizen, (level, body) -> {
                level.sendParticles(GOLD, body.getX(), body.getY() + 2, body.getZ(), 15, 0.7, 0.5, 0.7, 0);
                golden(level, body, 4);
            });
        }
    }

    @Override
    public void sparks(ICitizenData citizen) {
        for (int i = 0; i < GREETINGS; i++) {
            later(i * GREETING_GAP, citizen, (level, body) -> level.sendParticles(ParticleTypes.HAPPY_VILLAGER, body.getX(), body.getY() + 1.3, body.getZ(),
                    12, 0.5, 0.6, 0.5, 0));
        }
    }

    /** The flame itself, and the few lights over it till dawn, are the candle's own. */
    @Override
    public void candle(Level world, BlockPos at) {
        if (!(world instanceof ServerLevel level)) {
            return;
        }
        level.playSound(null, at, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1, 1);
        pacer.after(CHIME, () -> level.playSound(null, at, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.5F, 0.8F));
        for (int i = 0; i < LIGHTS; i++) {
            double x = at.getX() + 0.5 + Math.cos(i * 2.4) * 0.45;
            double z = at.getZ() + 0.5 + Math.sin(i * 2.4) * 0.45;
            double up = 0.1 + i % 4 * 0.03;
            // Nothing thrown about, each on its own way up.
            pacer.after(CHIME + i * LIGHT_GAP, () -> level.sendParticles(ParticleTypes.END_ROD, x, at.getY() + 0.6, z, 0, 0, up, 0, 1));
        }
    }

    @Override
    public void greets(ICitizenData citizen) {
        sparks(citizen);
        for (int i = 0; i < GREETINGS; i++) {
            // Once they have turned to each other.
            later(HAND_GAP + i * GREETING_GAP, citizen, (level, body) -> body.swing(InteractionHand.MAIN_HAND, true));
        }
    }

    @Override
    public void vigil(ICitizenData citizen, BlockPos at, int ticks) {
        for (int tick = 0; tick < ticks; tick += TURN_GAP) {
            later(tick, citizen, (level, body) -> {
                body.getNavigation().stop();
                body.getLookControl().setLookAt(at.getX() + 0.5, at.getY() + 0.4, at.getZ() + 0.5, 30, 60);
            });
        }
    }

    /** What came out of the box is only shown, and only to those near: no such thing lies in the world to be picked up, lost or saved. */
    @Override
    public void unwrap(ICitizenData citizen, BlockPos at, ItemStack present, boolean glad) {
        if (!(citizen.getColony().getWorld() instanceof ServerLevel level) || !level.isLoaded(at)) {
            return;
        }
        Vec3 over = new Vec3(at.getX() + 0.5, at.getY() + 0.9, at.getZ() + 0.5);
        GiftBoxes.pop(level, at);
        ItemEntity shown = new ItemEntity(level, over.x, over.y, over.z, present.copy(), 0, 0, 0);
        shown.setNoGravity(true);
        List<ServerPlayer> near = level.players().stream().filter(player -> player.blockPosition().closerThan(at, SHOWN)).toList();
        near.forEach(player -> {
            player.connection.send(new ClientboundAddEntityPacket(shown.getId(), shown.getUUID(), over.x, over.y, over.z, 0, 0, shown.getType(), 0,
                    Vec3.ZERO, 0));
            player.connection.send(new ClientboundSetEntityDataPacket(shown.getId(), shown.getEntityData().getNonDefaultValues()));
        });
        pacer.after(Celebrations.UNWRAP - 5, () -> {
            // It flies to them as to anyone who picks a thing up, with the game's own quiet sound; a taker the player's game doesn't have would be the player.
            AbstractEntityCitizen taker = citizen.getEntity().filter(AbstractEntityCitizen::isAlive)
                    .filter(body -> body.level() == level && body.distanceToSqr(over) <= REACH * REACH).orElse(null);
            near.forEach(player -> player.connection.send(taker != null && player.level() == level && player.distanceToSqr(over) <= SHOWN * SHOWN
                    ? new ClientboundTakeItemEntityPacket(shown.getId(), taker.getId(), present.getCount())
                    : new ClientboundRemoveEntitiesPacket(shown.getId())));
        });
        for (int tick = 0; tick < Celebrations.UNWRAP; tick += TURN_GAP) {
            // At a loss they shake their head over it.
            double aside = glad || tick < SURPRISE ? 0 : Math.signum(Math.sin(tick * Math.PI / SHAKE)) * 1.5;
            later(tick, citizen, (world, body) -> {
                body.getNavigation().stop();
                Vec3 across = over.subtract(body.getEyePosition()).cross(new Vec3(0, 1, 0)).normalize().scale(aside);
                body.getLookControl().setLookAt(over.x + across.x, over.y + 0.3, over.z + across.z, 30, 60);
            });
        }
        for (int i = 0; i < GREETINGS; i++) {
            later(SURPRISE + i * GREETING_GAP, citizen, (world, body) -> {
                world.sendParticles(glad ? ParticleTypes.HEART : ParticleTypes.SMOKE, body.getX(), body.getY() + 2.1, body.getZ(), glad ? 3 : 5, 0.35, 0.15, 0.35, 0);
                if (glad) {
                    body.swing(InteractionHand.MAIN_HAND, true);
                }
            });
        }
    }

    /** Where the colonist is by then, if they are still there. */
    private void later(int ticks, ICitizenData citizen, BiConsumer<ServerLevel, AbstractEntityCitizen> show) {
        pacer.after(ticks, () -> citizen.getEntity().filter(AbstractEntityCitizen::isAlive).ifPresent(body -> {
            if (body.level() instanceof ServerLevel level) {
                show.accept(level, body);
            }
        }));
    }
}
