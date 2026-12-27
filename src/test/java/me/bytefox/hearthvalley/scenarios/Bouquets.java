package me.bytefox.hearthvalley.scenarios;

import me.bytefox.hearthvalley.calendar.HolidayItem;
import me.bytefox.hearthvalley.calendar.HolidayNote;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Festival bouquets in tests: the mod's own item isn't registered there, so another that doesn't stack stands in. */
final class Bouquets {
    private Bouquets() {
    }

    static ItemStack stack(HolidayNote note) {
        return HolidayItem.write(new ItemStack(Items.SADDLE), note);
    }
}
