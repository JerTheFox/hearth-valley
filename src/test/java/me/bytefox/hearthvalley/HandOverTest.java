package me.bytefox.hearthvalley;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import org.junit.jupiter.api.Test;

/** What the mod hands over in creative mode isn't lost at the player's feet either. */
class HandOverTest {
    private final Player player = mock(Player.class);
    private final Inventory pockets = new Inventory(player);
    private final ItemEntity lying = mock(ItemEntity.class);

    private TriState pickUp(ItemEntity thing) {
        var event = new ItemEntityPickupEvent.Pre(player, thing);
        HandOver.pickUp(event);
        return event.canPickup();
    }

    @Test
    void inCreativeModeItWaitsOnTheGroundForAFreeSlot() {
        when(player.hasInfiniteMaterials()).thenReturn(true);
        ItemEntity thing = laid(false);
        OnTheGround.pass(thing, 100);
        assertEquals(TriState.DEFAULT, pickUp(OnTheGround.dropped(new ItemStack(Items.CLOCK))), "someone else's thing is the game's own business");
        assertEquals(TriState.FALSE, pickUp(thing));
        pockets.setItem(7, ItemStack.EMPTY);
        assertEquals(TriState.TRUE, pickUp(thing));
    }

    @Test
    void aRewardThatDoesntFitIsItsOwnersAloneAndTheRestIsAnyones() {
        UUID id = new UUID(0, 5);
        when(player.getUUID()).thenReturn(id);
        when(player.getInventory()).thenReturn(pockets);
        when(player.drop(any(ItemStack.class), eq(false))).thenReturn(lying);
        IntStream.range(0, 36).forEach(slot -> pockets.setItem(slot, new ItemStack(Items.DIRT, 64)));
        pockets.setItem(3, new ItemStack(Items.EMERALD, 60));
        ItemStack pay = new ItemStack(Items.EMERALD, 10);
        assertFalse(HandOver.giveOwn(player, pay));
        assertEquals(64, pockets.countItem(Items.EMERALD));
        assertEquals(6, pay.getCount(), "the rest of it lies there");
        verify(lying).setTarget(id);

        HandOver.give(player, new ItemStack(Items.CLOCK));
        verify(lying, times(1)).setTarget(any());
    }

    @Test
    void aColonistBesideThePlayerLeavesItAndThePlayerTakesIt() {
        ItemEntity thing = laid(false);
        assertFalse(takes(player, thing), "not before it has fallen");
        OnTheGround.pass(thing, 39);
        assertFalse(takes(player, thing));
        OnTheGround.pass(thing, 1);
        assertTrue(takes(player, thing));
        assertTrue(takes(another(), thing), "whoever plays may take it");
        assertFalse(OnTheGround.colonistTakes(thing));
        OnTheGround.pass(thing, 5000);
        assertFalse(OnTheGround.colonistTakes(thing));
        assertTrue(takes(player, thing));
    }

    @Test
    void aRewardWaitsForItsOwnerAloneAndOutlivesARestart() {
        ItemEntity pay = laid(true);
        OnTheGround.pass(pay, 100);
        for (ItemEntity one : List.of(pay, OnTheGround.reloaded(pay))) {
            assertFalse(OnTheGround.colonistTakes(one));
            assertFalse(takes(another(), one), "somebody else's pay");
            assertTrue(takes(player, one));
        }
    }

    @Test
    void whoeverForbidsThePickingUpIsObeyed() {
        ItemEntity thing = laid(false);
        OnTheGround.pass(thing, 100);
        var event = new ItemEntityPickupEvent.Pre(player, thing);
        event.setCanPickup(TriState.FALSE);
        HandOver.pickUp(event);
        assertEquals(TriState.FALSE, event.canPickup());
    }

    /** What lies there as nothing more fitted. */
    private ItemEntity laid(boolean own) {
        when(player.getUUID()).thenReturn(new UUID(0, 5));
        when(player.getInventory()).thenReturn(pockets);
        IntStream.range(0, 36).forEach(slot -> pockets.setItem(slot, new ItemStack(Items.DIRT, 64)));
        ItemEntity thing = OnTheGround.dropped(new ItemStack(Items.CLOCK));
        when(player.drop(any(ItemStack.class), eq(false))).thenReturn(thing);
        assertFalse(own ? HandOver.giveOwn(player, new ItemStack(Items.CLOCK)) : HandOver.give(player, new ItemStack(Items.CLOCK)));
        return thing;
    }

    private static Player another() {
        Player other = mock(Player.class);
        Inventory empty = new Inventory(other);
        when(other.getUUID()).thenReturn(new UUID(0, 6));
        when(other.getInventory()).thenReturn(empty);
        return other;
    }

    private static boolean takes(Player player, ItemEntity thing) {
        return OnTheGround.playerTakes(player, thing);
    }
}
