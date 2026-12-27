package me.bytefox.hearthvalley.requests;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import me.bytefox.hearthvalley.requests.Payment.Currency;
import me.bytefox.hearthvalley.requests.Payment.Settings;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

/** Requests are paid in emeralds or, with Create: Numismatics, in its coins (balance.md, "Currency"). Other things stand in for the coins. */
class PaymentTest {
    private static final Map<String, Item> COINS = Map.of("numismatics:spur", Items.IRON_NUGGET, "numismatics:bevel", Items.GOLD_NUGGET,
            "numismatics:sprocket", Items.COPPER_INGOT, "numismatics:cog", Items.IRON_INGOT, "numismatics:crown", Items.GOLD_INGOT,
            "numismatics:sun", Items.NETHERITE_INGOT);

    private static Payment payment(Currency currency, int spurs, boolean installed) {
        return new Payment(() -> new Settings(currency, spurs), id -> installed ? Optional.ofNullable(COINS.get(id.toString())) : Optional.empty());
    }

    private static String paid(Payment payment, int emeralds) {
        return shown(payment.stacks(emeralds, payment.spurs(emeralds)));
    }

    private static String shown(List<ItemStack> stacks) {
        return stacks.stream().map(stack -> stack.getCount() + " " + COINS.entrySet().stream().filter(coin -> stack.is(coin.getValue()))
                .map(coin -> coin.getKey().replace("numismatics:", "")).findFirst().orElse(stack.is(Items.EMERALD) ? "emerald" : "?"))
                .reduce((a, b) -> a + ", " + b).orElse("");
    }

    @Test
    void theBiggestCoinsComeAsTheTableOfBalanceSays() {
        Payment payment = payment(Currency.AUTO, 8, true);
        Map.of(1, "1 bevel", 3, "1 sprocket, 1 bevel", 6, "3 sprocket", 8, "1 cog", 14, "1 cog, 3 sprocket", 20, "2 cog, 2 sprocket", 32, "4 cog")
                .forEach((emeralds, coins) -> assertEquals(coins, paid(payment, emeralds)));
        assertEquals("", paid(payment, 0));
    }

    @Test
    void anotherRateIsPaidToTheSpur() {
        assertEquals("1 sprocket, 1 bevel, 6 spur", paid(payment(Currency.NUMISMATICS, 10, true), 3));
        assertEquals("32 sun", paid(payment(Currency.AUTO, 4096, true), 32));
    }

    @Test
    void theServerChoosesAndWithoutTheModItIsEmeralds() {
        assertEquals("14 emerald", paid(payment(Currency.AUTO, 8, false), 14));
        assertEquals("14 emerald", paid(payment(Currency.NUMISMATICS, 8, false), 14));
        assertEquals("14 emerald", paid(payment(Currency.EMERALD, 8, true), 14));
        assertEquals("1 cog, 3 sprocket", paid(payment(Currency.NUMISMATICS, 8, true), 14));
    }

    @Test
    void aBigSumIsInStacksAnInventoryTakes() {
        assertEquals("64 emerald, 36 emerald", paid(payment(Currency.EMERALD, 8, false), 100));
    }

    @Test
    void coinsPromisedAreEmeraldsOnceTheModIsGone() {
        assertEquals("6 emerald", shown(payment(Currency.AUTO, 8, false).stacks(6, 48)));
    }
}
