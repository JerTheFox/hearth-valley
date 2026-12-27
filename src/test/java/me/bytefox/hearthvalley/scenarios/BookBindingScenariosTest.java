package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.minecolonies.api.colony.permissions.IPermissions;
import me.bytefox.hearthvalley.book.BookBinding;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The mayor's book belongs to a colony, as MineColonies' clipboard: it remembers which, opens for it while the player
 * has a place there, and a book with none binds itself only when the player has a single colony.
 */
class BookBindingScenariosTest {
    private Stage stage;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott");
        when(stage.colony.getDimension()).thenReturn(Level.OVERWORLD);
        when(stage.colony.getName()).thenReturn("Blackwood");
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    @Test
    void aBoundBookRemembersItsColonyAndOpensForIt() {
        ItemStack book = new ItemStack(Items.BOOK);
        assertTrue(BookBinding.colony(book).isEmpty());
        BookBinding.bind(book, stage.colony);
        assertEquals(Stage.COLONY_ID, BookBinding.colony(book).getAsInt());
        assertEquals("Blackwood", BookBinding.name(book), "for the tooltip");
        assertEquals(stage.colony, BookBinding.open(stage.player, book).orElseThrow());
    }

    @Test
    void aBookWithNoColonyBindsToThePlayersOnlyColony() {
        ItemStack book = new ItemStack(Items.BOOK);
        assertEquals(stage.colony, BookBinding.open(stage.player, book).orElseThrow());
        assertEquals(Stage.COLONY_ID, BookBinding.colony(book).getAsInt(), "bound now");
    }

    @Test
    void withoutAPlaceInTheColonyTheBookSaysSo() {
        ItemStack book = new ItemStack(Items.BOOK);
        BookBinding.bind(book, stage.colony);
        stage.rank(IPermissions.NEUTRAL_RANK_ID);
        assertTrue(BookBinding.open(stage.player, book).isEmpty());
        verify(stage.player).displayClientMessage(any(Component.class), eq(true));
    }

    @Test
    void theBookShowsOnlyItsColonysLetters() {
        stage.calendar.next(stage.colony);
        stage.friendship.change(stage.citizens.get(0), stage.player.getUUID(), 65);
        stage.letters.writeNow(stage.citizens.get(0), stage.player.getUUID(), "common");
        assertEquals(1, stage.book.contents(stage.player, stage.colony).letters().size());
    }

    @Test
    void aBookHandedOverWithNoRoomLiesAtTheFeetInCreativeToo() {
        var pockets = new net.minecraft.world.entity.player.Inventory(stage.player);
        java.util.stream.IntStream.range(0, 36).forEach(slot -> pockets.setItem(slot, new ItemStack(Items.DIRT, 64)));
        when(stage.player.getInventory()).thenReturn(pockets);
        var lying = org.mockito.Mockito.mock(net.minecraft.world.entity.item.ItemEntity.class);
        when(stage.player.drop(any(ItemStack.class), eq(false))).thenReturn(lying);
        for (boolean creative : new boolean[] {false, true}) {
            when(stage.player.hasInfiniteMaterials()).thenReturn(creative);
            me.bytefox.hearthvalley.book.MayorBookItem.handTo(stage.player, stage.colony);
        }
        verify(stage.player, org.mockito.Mockito.times(2)).drop(any(ItemStack.class), eq(false));
        verify(lying, org.mockito.Mockito.times(2)).setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
    }
}
