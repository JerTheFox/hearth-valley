package me.bytefox.hearthvalley.requests;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.SettingNames;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.TranslatableEnum;

/**
 * What requests are paid in. Every sum is reckoned in emeralds; with Create: Numismatics it is paid in its coins, the
 * biggest ones first. That mod isn't needed: its coins are found by their ids alone.
 */
public final class Payment {
    /** The server's choice. */
    public enum Currency implements TranslatableEnum {
        /** Coins if there are any, emeralds otherwise. */
        AUTO, EMERALD, NUMISMATICS;

        @Override
        public Component getTranslatedName() {
            return SettingNames.of("currency", this);
        }
    }

    /** @param spurs how many spurs, the smallest coin, an emerald is worth */
    public record Settings(Currency currency, int spurs) {
        /** As the settings have it: a bevel for an emerald. */
        public static final Settings DEFAULT = new Settings(Currency.AUTO, 8);
    }

    private static final String NUMISMATICS = "numismatics";
    private static final String SPUR = "spur";

    private record Coin(String id, int spurs) {
    }

    private static final List<Coin> COINS = List.of(new Coin("sun", 4096), new Coin("crown", 512), new Coin("cog", 64),
            new Coin("sprocket", 16), new Coin("bevel", 8), new Coin(SPUR, 1));

    private final Supplier<Settings> settings;
    private final Function<ResourceLocation, Optional<Item>> items;
    private boolean warned;

    Payment(Supplier<Settings> settings, Function<ResourceLocation, Optional<Item>> items) {
        this.settings = settings;
        this.items = items;
    }

    /** What the sum is in spurs if it is paid in coins now; 0 if in emeralds. */
    int spurs(int emeralds) {
        Settings now = settings.get();
        if (now.currency() == Currency.EMERALD) {
            return 0;
        }
        if (coin(SPUR).isPresent()) {
            return emeralds * now.spurs();
        }
        if (now.currency() == Currency.NUMISMATICS && !warned) {
            warned = true;
            HearthValley.LOGGER.warn("The currency is NUMISMATICS, but Create: Numismatics isn't installed: requests are paid in emeralds");
        }
        return 0;
    }

    /** The money itself: coins if it was reckoned in spurs and there still are any, emeralds otherwise. */
    List<ItemStack> stacks(int emeralds, int spurs) {
        List<ItemStack> stacks = new ArrayList<>();
        if (spurs <= 0 || coin(SPUR).isEmpty()) {
            add(stacks, Items.EMERALD, emeralds);
            return stacks;
        }
        int left = spurs;
        for (Coin coin : COINS) {
            Optional<Item> item = coin(coin.id());
            if (item.isPresent()) {
                add(stacks, item.get(), left / coin.spurs());
                left %= coin.spurs();
            }
        }
        return stacks;
    }

    private static void add(List<ItemStack> stacks, Item item, int count) {
        int most = new ItemStack(item).getMaxStackSize();
        for (int left = count; left > 0; left -= most) {
            stacks.add(new ItemStack(item, Math.min(left, most)));
        }
    }

    private Optional<Item> coin(String id) {
        return items.apply(ResourceLocation.fromNamespaceAndPath(NUMISMATICS, id));
    }
}
