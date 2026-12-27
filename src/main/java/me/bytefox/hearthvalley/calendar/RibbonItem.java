package me.bytefox.hearthvalley.calendar;

import java.util.List;

import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** A mayor's ribbon from the Guards' Tournament, a keepsake: who wore it, whose it is, the day and how they did. */
public final class RibbonItem extends Item implements HolidayItem {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(HearthValley.MODID);
    public static final DeferredItem<RibbonItem> RIBBON = ITEMS.register("tournament_ribbon",
            () -> new RibbonItem(new Properties().stacksTo(1).rarity(Rarity.RARE)));
    /** Who wore it, the mayor who gave it and how the day went ({@link TournamentDay#WON} and the others), in its {@link HolidayNote}. */
    static final String WORN = "worn";
    static final String MAYOR = "giver";
    static final String OUTCOME = "outcome";

    private RibbonItem(Properties properties) {
        super(properties);
    }

    static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }

    static ItemStack stack(HolidayNote note) {
        return HolidayItem.write(new ItemStack(RIBBON.get()), note);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.addAll(words(stack));
    }

    static List<Component> words(ItemStack stack) {
        return HolidayItem.read(stack).map(note -> List.<Component>of(
                Component.translatable("hearthvalley.ribbon.worn", note.name(WORN)).withStyle(ChatFormatting.GRAY),
                Component.translatable("hearthvalley.ribbon.outcome." + note.name(OUTCOME))
                        .withStyle(note.name(OUTCOME).equals(TournamentDay.WON) ? ChatFormatting.GOLD : ChatFormatting.GRAY),
                Component.translatable("hearthvalley.ribbon.mayor", note.name(MAYOR)).withStyle(ChatFormatting.GRAY),
                note.date().copy().withStyle(ChatFormatting.DARK_GRAY))).orElse(List.of());
    }
}
