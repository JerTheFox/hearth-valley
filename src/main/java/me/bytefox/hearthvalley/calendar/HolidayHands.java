package me.bytefox.hearthvalley.calendar;

import java.util.UUID;
import java.util.function.Function;

import me.bytefox.hearthvalley.HandOver;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** The holidays' signed items players have in their inventories, by the id of the one handed out. */
public final class HolidayHands {
    private final Function<UUID, Inventory> inventories;
    private final Function<HolidayNote, ItemStack> stacks;

    /**
     * @param inventories a player's inventory, null for one who isn't in the game
     * @param stacks      the item with this note on it
     */
    public HolidayHands(Function<UUID, Inventory> inventories, Function<HolidayNote, ItemStack> stacks) {
        this.inventories = inventories;
        this.stacks = stacks;
    }

    boolean hold(UUID player, UUID id) {
        return find(inventories.apply(player), id) >= 0;
    }

    /** Hands the player the item, or drops it by them if there is no room; whether they have it. */
    boolean give(UUID player, HolidayNote note) {
        Inventory inventory = inventories.apply(player);
        if (inventory == null) {
            return false;
        }
        return HandOver.give(inventory.player, stacks.apply(note));
    }

    /** Takes one such item from the player; whether they had it. */
    boolean take(UUID player, UUID id) {
        Inventory inventory = inventories.apply(player);
        int slot = find(inventory, id);
        if (slot >= 0) {
            inventory.setItem(slot, ItemStack.EMPTY);
        }
        return slot >= 0;
    }

    /** Takes every such item from the player: a copy made in creative goes too. */
    void takeAll(UUID player, UUID id) {
        while (take(player, id)) {
            // One more.
        }
    }

    private static int find(Inventory inventory, UUID id) {
        for (int slot = 0; inventory != null && slot < inventory.getContainerSize(); slot++) {
            if (HolidayItem.read(inventory.getItem(slot)).filter(note -> note.id().equals(id)).isPresent()) {
                return slot;
            }
        }
        return -1;
    }
}
