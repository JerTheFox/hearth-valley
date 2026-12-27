package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import me.bytefox.hearthvalley.calendar.HolidayBlock;
import me.bytefox.hearthvalley.calendar.HolidayBlockEntity;
import me.bytefox.hearthvalley.calendar.HolidayNote;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class BlockLabelTest {
    private static final BlockPos POS = new BlockPos(1, 2, 3);
    private static final BlockHitResult LOOKED = new BlockHitResult(Vec3.ZERO, Direction.UP, POS, false);

    @Test
    void theBlockItselfSaysWhatIsUnderTheCrosshair() {
        HolidayBlock block = mock(HolidayBlock.class);
        BlockState state = mock(BlockState.class);
        when(state.getBlock()).thenReturn(block);
        when(block.label(any(), any())).thenAnswer(call -> List.of(Component.literal(call.<HolidayNote>getArgument(1).name("name"))));
        HolidayBlockEntity signed = mock(HolidayBlockEntity.class);
        when(signed.note()).thenReturn(Optional.of(new HolidayNote(UUID.randomUUID(), "?", 1, 0, 1, 1, UUID.randomUUID(), Map.of("name", "Rowan Ellis"))));
        BlockGetter level = mock(BlockGetter.class);
        when(level.getBlockState(POS)).thenReturn(state);
        when(level.getBlockEntity(POS)).thenReturn(signed);
        assertEquals(List.of(Component.literal("Rowan Ellis")), BlockLabel.lines(level, LOOKED));
        assertEquals(List.of(), BlockLabel.lines(level, null));
        assertEquals(List.of(), BlockLabel.lines(level, BlockHitResult.miss(Vec3.ZERO, Direction.UP, POS)));
        when(signed.note()).thenReturn(Optional.empty());
        assertEquals(List.of(), BlockLabel.lines(level, LOOKED));
        when(level.getBlockState(POS)).thenReturn(Blocks.STONE.defaultBlockState());
        assertEquals(List.of(), BlockLabel.lines(level, LOOKED));
    }
}
