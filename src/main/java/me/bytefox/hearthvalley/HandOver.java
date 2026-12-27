package me.bytefox.hearthvalley;

import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;

/**
 * How the mod hands a thing to a player: the book, a bouquet, what came with a letter. What it leaves lying for a player only
 * players pick up: colonists and mobs gather whatever the game lets them, and never ask whose it is.
 */
public final class HandOver {
    /** On what lies at a player's feet because it didn't fit, and on what flew out of a gift box; a saved world keeps both. */
    private static final String LYING = "hearthvalley_handed_over";
    private static final String FLOWN = "hearthvalley_flown_out";
    /** Ticks before a player can pick it up: as anything a player drops, and while it is seen flying. */
    private static final int DROPPED = 40;
    private static final int FLIES = 20;

    private HandOver() {
    }

    static void register(IEventBus gameBus) {
        gameBus.addListener(HandOver::pickUp);
    }

    /** What flies out for any player. */
    public static void flies(ItemEntity thing) {
        keep(thing, FLOWN);
    }

    /** By the game's own rules nobody ever picks it up; {@link #pickUp} lets players do it. */
    private static void keep(ItemEntity thing, String tag) {
        thing.setNeverPickUp();
        thing.addTag(tag);
    }

    /**
     * The game's rules for a player: not at once, and somebody else's thing not at all. In creative mode a full inventory
     * would take it from the ground and lose it: it waits for a free slot.
     */
    static void pickUp(ItemEntityPickupEvent.Pre event) {
        ItemEntity thing = event.getItemEntity();
        boolean flown = thing.getTags().contains(FLOWN);
        if (!flown && !thing.getTags().contains(LYING) || event.canPickup().isFalse()) {
            return;
        }
        Player player = event.getPlayer();
        boolean theirs = thing.getTarget() == null || thing.getTarget().equals(player.getUUID());
        boolean fits = !player.hasInfiniteMaterials() || player.getInventory().getFreeSlot() >= 0;
        event.setCanPickup(theirs && fits && thing.getAge() >= (flown ? FLIES : DROPPED) ? TriState.TRUE : TriState.FALSE);
    }

    /** Puts the thing into the player's inventory, or what doesn't fit at their feet; whether all of it fit. */
    public static boolean give(Player player, ItemStack stack) {
        return give(player, stack, false);
    }

    /** The same, but what lies at their feet nobody else can pick up, for the five minutes the game lets a thing lie. */
    public static boolean giveOwn(Player player, ItemStack stack) {
        return give(player, stack, true);
    }

    private static boolean give(Player player, ItemStack stack, boolean own) {
        Inventory inventory = player.getInventory();
        // In creative mode an inventory swallows what doesn't fit and says it took it, so only a free slot will do.
        if ((!player.hasInfiniteMaterials() || inventory.getFreeSlot() >= 0) && inventory.add(stack)) {
            return true;
        }
        ItemEntity lying = player.drop(stack, false);
        if (lying != null) {
            // At the feet, not thrown ahead into whatever is there.
            lying.setDeltaMovement(Vec3.ZERO);
            keep(lying, LYING);
            if (own) {
                lying.setTarget(player.getUUID());
            }
        }
        return false;
    }
}
