package me.bytefox.hearthvalley.calendar;

import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.colony.Citizens;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * What {@link HolidayActivities} need of the world.
 *
 * @param here        whether the colonist is out in the world, to be met
 * @param inventories a player's things; null for one who isn't in the game
 */
public record HolidayWorld(Predicate<ICitizenData> here, Function<UUID, Inventory> inventories, Function<HolidayNote, ItemStack> bouquets,
                           Function<HolidayNote, ItemStack> ribbons, Function<HolidayNote, ItemStack> candles,
                           Function<HolidayNote, ItemStack> boxes, CandleWorld candleWorld, BoxWorld boxWorld) {
    /** The game's own. */
    public static HolidayWorld real(Function<UUID, Inventory> inventories) {
        return new HolidayWorld(Citizens::here, inventories, BouquetItem::stack, RibbonItem::stack, CandleBlock::stack, GiftBoxBlock::stack,
                new WorldCandles(), new WorldBoxes());
    }
}
