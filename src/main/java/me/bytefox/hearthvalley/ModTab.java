package me.bytefox.hearthvalley;

import me.bytefox.hearthvalley.book.MayorBookItem;
import me.bytefox.hearthvalley.box.PresentBoxBlock;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The mod's own tab of the creative inventory, under the Mayor's Book. */
final class ModTab {
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, HearthValley.MODID);

    static {
        TABS.register(HearthValley.MODID, () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup." + HearthValley.MODID))
                .icon(() -> new ItemStack(MayorBookItem.BOOK.get()))
                .displayItems((parameters, output) -> {
                    output.accept(MayorBookItem.BOOK.get());
                    output.accept(PresentBoxBlock.ITEM.get());
                })
                .build());
    }

    private ModTab() {
    }

    static void register(IEventBus modBus) {
        TABS.register(modBus);
    }
}
