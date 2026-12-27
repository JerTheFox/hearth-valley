package me.bytefox.hearthvalley.calendar;

import java.util.List;
import java.util.function.Predicate;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** What only the calendar's package may do with a bouquet, for the scenarios. */
public final class BouquetNotes {
    private BouquetNotes() {
    }

    public static boolean refresh(ItemStack stack, Predicate<HolidayNote> passed) {
        return BouquetItem.refresh(stack, passed);
    }

    /** A colonist's calendar data goes to another number, as when they are brought back. */
    public static void move(CalendarData data, String from, String to) {
        data.move(from, to);
    }

    public static List<Component> words(ItemStack stack) {
        return BouquetItem.words(stack);
    }
}
