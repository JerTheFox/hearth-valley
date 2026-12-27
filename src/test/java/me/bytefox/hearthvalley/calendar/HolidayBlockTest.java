package me.bytefox.hearthvalley.calendar;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.Test;

/** Who and what takes a holiday's block away; the same in a real world is the live run {@code block}. */
class HolidayBlockTest {
    private static final BlockPos POS = new BlockPos(1, 2, 3);
    private final UUID giver = UUID.randomUUID();
    private final HolidayBlock block = mock(HolidayBlock.class, CALLS_REAL_METHODS);
    private final Level level = mock(Level.class);
    private final BlockState state = mock(BlockState.class);
    private final HolidayBlockEntity signed = mock(HolidayBlockEntity.class);

    private Player player(UUID id) {
        Player player = mock(Player.class);
        when(player.getUUID()).thenReturn(id);
        when(player.getDigSpeed(any(), any())).thenReturn(1F);
        return player;
    }

    private boolean broken(Player player) {
        boolean starts = block.getDestroyProgress(state, player, level, POS) > 0;
        boolean goes = block.onDestroyedByPlayer(state, level, POS, player, false, Fluids.EMPTY.defaultFluidState());
        assertEquals(starts, goes, "creative and survival agree");
        return goes;
    }

    @Test
    void theBlockSaysWhoBreaksIt() {
        HolidayNote note = new HolidayNote(UUID.randomUUID(), "?", 1, 0, 1, 1, giver, Map.of());
        when(level.getBlockEntity(POS)).thenReturn(signed);
        when(signed.note()).thenReturn(Optional.of(note));
        when(state.getDestroySpeed(any(), any())).thenReturn(1F);
        when(level.setBlock(any(), any(), anyInt())).thenReturn(true);
        when(level.removeBlock(any(), anyBoolean())).thenReturn(true);
        assertTrue(broken(player(UUID.randomUUID())), "anyone, unless the block says otherwise");
        org.mockito.Mockito.doAnswer(call -> call.<Player>getArgument(0).getUUID().equals(call.<HolidayNote>getArgument(1).mayor()))
                .when(block).breaks(any(), any());
        assertFalse(broken(player(UUID.randomUUID())));
        assertTrue(broken(player(giver)));
        doReturn(Optional.empty()).when(signed).note();
        assertTrue(broken(player(UUID.randomUUID())), "nobody signed it");
    }

    @Test
    void nothingButAPlayerTakesItAway() {
        block.onExplosionHit(state, level, POS, mock(Explosion.class), (stack, pos) -> fail("dropped"));
        assertTrue(mockingDetails(level).getInvocations().isEmpty() && mockingDetails(state).getInvocations().isEmpty());
        assertFalse(block.canEntityDestroy(state, level, POS, mock(WitherBoss.class)));
        assertFalse(block.canPlaceLiquid(null, level, POS, state, Fluids.WATER));
        assertFalse(block.canBeReplaced(state, Fluids.LAVA));
    }
}
