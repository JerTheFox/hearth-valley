package me.bytefox.hearthvalley.calendar;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.stream.Stream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.entity.ai.statemachine.states.CitizenAIState;
import com.minecolonies.api.entity.ai.statemachine.states.IState;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.core.entity.ai.minimal.EntityAICitizenAvoidEntity;
import com.minecolonies.core.entity.ai.minimal.EntityAIEatTask;
import com.minecolonies.core.entity.ai.minimal.EntityAISickTask;
import com.minecolonies.core.entity.ai.minimal.EntityAISleep;
import com.minecolonies.core.entity.citizen.EntityCitizen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** {@link CandleWorld} in the game, and the way to a gift box. */
final class WorldCandles implements CandleWorld {
    /** A quiet step to a candle, and the one they go about their work with to a box, where somebody waits. */
    private static final double SPEED = 0.6;
    private static final double BRISK = 1;
    /** How near a colonist comes to a candle or a box, in blocks: it may stand on a wall or a table. */
    private static final double BY = 2.5;
    private static final int DUSK = 12000;

    /** Whose doings stand still, and how fast they went. Bodies that are gone need no letting go. */
    private final Map<EntityCitizen, Integer> held = new WeakHashMap<>();

    @Override
    public Candle look(IColony colony, BlockPos at) {
        Level level = colony.getWorld();
        if (level == null || !level.isLoaded(at)) {
            return Candle.FAR;
        }
        BlockState state = level.getBlockState(at);
        return !(state.getBlock() instanceof CandleBlock) ? Candle.GONE : state.getValue(CandleBlock.LIT) ? Candle.LIT : Candle.OUT;
    }

    @Override
    public void light(IColony colony, BlockPos at) {
        colony.getWorld().playSound(null, at, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1, 1);
        CandleBlock.light(colony.getWorld(), at);
    }

    @Override
    public boolean calm(IColony colony) {
        return Math.floorMod(colony.getWorld().getDayTime(), 24000L) < DUSK && !colony.getRaiderManager().isRaided();
    }

    @Override
    public boolean busy(ICitizenData citizen) {
        return citizen.getEntity().map(body -> {
            IState doing = doing(body);
            return body.isSleeping() || body.getLastHurtByMob() != null
                    || body instanceof EntityCitizen one && one.getThreatTable().getTargetMob() != null
                    || doing == CitizenAIState.FLEE || doing instanceof EntityAICitizenAvoidEntity.FleeStates
                    || doing == CitizenAIState.SICK || doing instanceof EntityAISickTask.DiseaseState
                    || doing == CitizenAIState.SLEEP || doing instanceof EntityAISleep.SleepState;
        }).orElse(true);
    }

    @Override
    public boolean eating(ICitizenData citizen) {
        return citizen.getEntity().map(WorldCandles::doing).filter(doing -> doing == CitizenAIState.EATING || doing instanceof EntityAIEatTask.EatingState).isPresent();
    }

    private static IState doing(AbstractEntityCitizen body) {
        return body instanceof EntityCitizen one ? one.getCitizenAI().getState() : null;
    }

    @Override
    public boolean walk(ICitizenData citizen, BlockPos at) {
        return citizen.getEntity().map(body -> go(body, by(body, at), at, SPEED)).orElse(false);
    }

    @Override
    public boolean approach(ICitizenData citizen, BlockPos box) {
        return citizen.getEntity().map(body -> go(body, by(body, box) && sees(body, box), before(body.level(), box), BRISK)).orElse(false);
    }

    private static boolean by(AbstractEntityCitizen body, BlockPos at) {
        return body.distanceToSqr(at.getX() + 0.5, at.getY(), at.getZ() + 0.5) <= BY * BY;
    }

    private static boolean go(AbstractEntityCitizen body, boolean there, BlockPos to, double speed) {
        if (there) {
            body.getNavigation().stop();
        } else {
            body.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, speed);
        }
        return there;
    }

    /** Whether nothing solid is between their eyes and the box. */
    private static boolean sees(AbstractEntityCitizen body, BlockPos box) {
        BlockHitResult hit = body.level().clip(new ClipContext(body.getEyePosition(), Vec3.atBottomCenterOf(box).add(0, 0.3, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, body));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(box);
    }

    /** Where there is room to stand by the box, before its front if it can be: the place nearest to the box itself may be behind a wall. */
    private static BlockPos before(Level level, BlockPos box) {
        BlockState state = level.getBlockState(box);
        Direction front = state.hasProperty(GiftBoxBlock.FACING) ? state.getValue(GiftBoxBlock.FACING) : Direction.NORTH;
        return Stream.of(front, front.getClockWise(), front.getCounterClockWise(), front.getOpposite()).map(box::relative)
                .filter(at -> empty(level, at) && empty(level, at.above()) && !empty(level, at.below())).findFirst().orElse(box);
    }

    private static boolean empty(Level level, BlockPos at) {
        return level.getBlockState(at).getCollisionShape(level, at).isEmpty();
    }

    @Override
    public boolean held(ICitizenData citizen) {
        return citizen.getEntity().filter(held::containsKey).isPresent();
    }

    @Override
    public void hold(ICitizenData citizen, boolean hold) {
        citizen.getEntity().filter(EntityCitizen.class::isInstance).map(EntityCitizen.class::cast).ifPresent(body -> {
            if (hold) {
                held.computeIfAbsent(body, one -> one.getCitizenAI().getTickRate());
                body.getCitizenAI().setTickRate(0);
            } else if (held.containsKey(body)) {
                body.getCitizenAI().setTickRate(held.remove(body));
            }
        });
    }
}
