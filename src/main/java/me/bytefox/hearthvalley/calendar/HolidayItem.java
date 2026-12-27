package me.bytefox.hearthvalley.calendar;

import java.util.Optional;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IItemExtension;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;

/**
 * An item a holiday hands a mayor, signed with a {@link HolidayNote}. It can't be a gift, and colonists and mobs don't pick it up.
 * Register it with {@code stacksTo(1)}, and in no tag, so nothing in the colony asks for it.
 */
public interface HolidayItem extends IItemExtension {
    /** Where the note is in the item's custom data; bouquets had the older one. */
    String TAG = "hearthvalley_holiday";
    String BOUQUET = "hearthvalley_bouquet";
    /** How long, in ticks, a dropped one can't be picked up. */
    int DROPPED = 40;

    /** What all of them share in the world. */
    static void register(IEventBus gameBus) {
        gameBus.addListener((ItemEntityPickupEvent.Pre event) -> {
            if (is(event.getItemEntity().getItem())) {
                // A full inventory in creative would take it and lose it.
                event.setCanPickup(event.getItemEntity().getAge() >= DROPPED && event.getPlayer().getInventory().getFreeSlot() >= 0
                        ? TriState.TRUE : TriState.FALSE);
            }
        });
    }

    /** Whether it is a holiday's item, a blank one from a command too. */
    static boolean is(ItemStack stack) {
        return stack.getItem() instanceof HolidayItem || data(stack).isPresent();
    }

    static ItemStack write(ItemStack stack, HolidayNote note) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, data -> data.put(TAG, note.save()));
        return stack;
    }

    static Optional<HolidayNote> read(ItemStack stack) {
        return data(stack).flatMap(HolidayNote::load);
    }

    /** The note as it is saved, with what an item keeps beside it. */
    static Optional<CompoundTag> data(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data == null || !data.contains(TAG) && !data.contains(BOUQUET) ? Optional.empty()
                : Optional.of(data.copyTag().getCompound(data.contains(TAG) ? TAG : BOUQUET));
    }

    /** Colonists gather whatever lies by them and can be picked up; this is only for a player, who is let by the event. */
    @Override
    default boolean onEntityItemUpdate(ItemStack stack, ItemEntity entity) {
        if (!entity.level().isClientSide()) {
            entity.setNeverPickUp();
        }
        return false;
    }
}
