package me.bytefox.hearthvalley.box;

import java.util.EnumMap;
import java.util.Map;

import me.bytefox.hearthvalley.voice.Pacer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** What every gift box has in common, whatever it is for: a small box of cardboard, its lid beside it until it is tied up. */
public final class GiftBoxes {
    public static final BooleanProperty FULL = BooleanProperty.create("full");
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    /** Ticks from one sound to the next, so that both are heard. */
    private static final int NEXT = 6;
    private static final int[] SPARKS = {0xE8B23A, 0xC0392B, 0x3F8F4F, 0x3A6EA5, 0xF4E3B2};

    /** Cardboard: softer than wood, and quieter. */
    private static final SoundType CARDBOARD = new SoundType(0.4F, 1, SoundEvents.ITEM_FRAME_BREAK, SoundEvents.WOOL_STEP, SoundEvents.BOOK_PUT,
            SoundEvents.WOOL_HIT, SoundEvents.WOOL_FALL);

    private static final VoxelShape CLOSED = Shapes.or(Block.box(3, 0, 3, 13, 6, 13), Block.box(2, 6, 2, 14, 8, 14));
    private static final Map<Direction, VoxelShape> OPEN = new EnumMap<>(Map.of(
            Direction.NORTH, open(Block.box(2, 0, 13, 14, 12, 15)),
            Direction.EAST, open(Block.box(1, 0, 2, 3, 12, 14)),
            Direction.SOUTH, open(Block.box(2, 0, 1, 14, 12, 3)),
            Direction.WEST, open(Block.box(13, 0, 2, 15, 12, 14))));

    private static Pacer pacer;

    private GiftBoxes() {
    }

    public static void register(Pacer later) {
        pacer = later;
    }

    private static VoxelShape open(VoxelShape lid) {
        return Shapes.or(Block.box(3, 0, 3, 13, 6, 13), lid);
    }

    /** As the model is, but for the bow. */
    public static VoxelShape shape(Direction facing, boolean full) {
        return full ? CLOSED : OPEN.get(facing);
    }

    public static BlockBehaviour.Properties properties() {
        return BlockBehaviour.Properties.of().noOcclusion().strength(0.3F).sound(CARDBOARD);
    }

    /** Something went in, and the ribbon is tied. */
    public static void tied(Level level, BlockPos at) {
        sound(level, at, SoundEvents.BUNDLE_INSERT, 0.8F, 1);
        then(level, at, SoundEvents.LEASH_KNOT_PLACE, 0.6F, 1.2F);
    }

    /** The ribbon is undone and the thing taken out, with no pop. */
    public static void untied(Level level, BlockPos at) {
        sound(level, at, SoundEvents.LEASH_KNOT_BREAK, 0.6F, 1.2F);
        then(level, at, SoundEvents.BUNDLE_REMOVE_ONE, 0.8F, 1);
    }

    /** It is opened: a pop, a handful of sparks over it, and the paper settles. */
    public static void pop(ServerLevel level, BlockPos at) {
        sound(level, at, SoundEvents.FIREWORK_ROCKET_BLAST, 0.8F, 1.2F);
        then(level, at, SoundEvents.BOOK_PAGE_TURN, 0.6F, 0.8F);
        Vec3 over = Vec3.atBottomCenterOf(at).add(0, 1.1, 0);
        level.sendParticles(ParticleTypes.POOF, over.x, over.y - 0.5, over.z, 3, 0.15, 0.05, 0.15, 0.02);
        for (int color : SPARKS) {
            level.sendParticles(new DustParticleOptions(Vec3.fromRGB24(color).toVector3f(), 1), over.x, over.y, over.z, 6, 0.3, 0.3, 0.3, 0);
        }
    }

    private static void sound(Level level, BlockPos at, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, at, sound, SoundSource.BLOCKS, volume, pitch);
    }

    private static void then(Level level, BlockPos at, SoundEvent sound, float volume, float pitch) {
        BlockPos there = at.immutable();
        pacer.after(NEXT, () -> sound(level, there, sound, volume, pitch));
    }
}
