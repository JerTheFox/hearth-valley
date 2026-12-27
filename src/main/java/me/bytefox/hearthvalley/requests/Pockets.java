package me.bytefox.hearthvalley.requests;

import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.IntStream;

import me.bytefox.hearthvalley.HandOver;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** What a player carries for a request: in the bag and in either hand, but not what they wear. */
final class Pockets {
    private Pockets() {
    }

    /** The slots a thing may be taken from. */
    private static IntStream slots(Inventory inventory) {
        return IntStream.concat(IntStream.range(0, inventory.items.size()), IntStream.of(Inventory.SLOT_OFFHAND));
    }

    static int count(ServerPlayer player, Predicate<ItemStack> fits) {
        Inventory inventory = player.getInventory();
        return slots(inventory).mapToObj(inventory::getItem).filter(stack -> !stack.isEmpty() && fits.test(stack)).mapToInt(ItemStack::getCount).sum();
    }

    /** Takes so many, plain ones before those somebody made theirs; false and nothing taken if there are fewer. */
    static boolean take(ServerPlayer player, Predicate<ItemStack> fits, int count) {
        if (count(player, fits) < count) {
            return false;
        }
        Inventory inventory = player.getInventory();
        List<Integer> from = slots(inventory).boxed().filter(slot -> !inventory.getItem(slot).isEmpty() && fits.test(inventory.getItem(slot)))
                .sorted(Comparator.comparing(slot -> own(inventory.getItem(slot)))).toList();
        int left = count;
        for (int slot : from) {
            if (left == 0) {
                break;
            }
            left -= inventory.removeItem(slot, left).getCount();
        }
        return true;
    }

    /** Whether somebody made it theirs: enchanted, named, written in, bound to a place, painted. Wear alone doesn't. */
    private static boolean own(ItemStack stack) {
        return stack.getComponentsPatch().entrySet().stream().anyMatch(component -> component.getKey() != DataComponents.DAMAGE);
    }

    /** More than half worn: nobody takes such a thing. */
    static boolean worn(ItemStack stack) {
        return stack.isDamageableItem() && stack.getDamageValue() * 2 > stack.getMaxDamage();
    }

    /** Whether so many would fit into the bag. */
    static boolean room(ServerPlayer player, Item item, int count) {
        ItemStack thing = new ItemStack(item);
        int room = 0;
        for (ItemStack stack : player.getInventory().items) {
            room += stack.isEmpty() ? thing.getMaxStackSize()
                    : ItemStack.isSameItemSameComponents(stack, thing) ? Math.max(0, stack.getMaxStackSize() - stack.getCount()) : 0;
        }
        return room >= count;
    }

    static void give(ServerPlayer player, Item item, int count) {
        int most = new ItemStack(item).getMaxStackSize();
        for (int left = count; left > 0; left -= most) {
            HandOver.giveOwn(player, new ItemStack(item, Math.min(left, most)));
        }
    }
}
