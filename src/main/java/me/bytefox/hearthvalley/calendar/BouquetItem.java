package me.bytefox.hearthvalley.calendar;

import java.util.List;
import java.util.function.Predicate;

import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The Flower Festival's bouquet in the mayor's hands: from whom, for whom and the day. {@link FlowerDay} tells which one
 * can still be brought; the rest are keepsakes.
 */
public final class BouquetItem extends Item implements HolidayItem {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(HearthValley.MODID);
    public static final DeferredItem<BouquetItem> BOUQUET = ITEMS.register("festival_bouquet",
            () -> new BouquetItem(new Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));
    /** Who sent it and for whom, in its {@link HolidayNote}. */
    static final String FROM = "from";
    static final String TO = "to";
    private static final String OVER = "over";
    /** How often the one a player has is looked at, in ticks. */
    private static final int CHECK = 20;

    /** Whether the festival a bouquet is from has passed; set by the mod at start. */
    private static Predicate<HolidayNote> passed = note -> false;

    private BouquetItem(Properties properties) {
        super(properties);
    }

    public static void register(IEventBus modBus, IEventBus gameBus, Predicate<HolidayNote> over) {
        passed = over;
        ITEMS.register(modBus);
        // One in a chest says so too once the chest is opened.
        gameBus.addListener((PlayerContainerEvent.Open event) -> event.getContainer().slots.forEach(slot -> {
            if (slot.getItem().getItem() instanceof BouquetItem && refresh(slot.getItem(), passed)) {
                slot.setChanged();
            }
        }));
    }

    static ItemStack stack(HolidayNote note) {
        return HolidayItem.write(new ItemStack(BOUQUET.get()), note);
    }

    /** Writes on the bouquet whether its festival has passed, for its tooltip; whether that is new. */
    static boolean refresh(ItemStack stack, Predicate<HolidayNote> passed) {
        HolidayNote note = HolidayItem.read(stack).orElse(null);
        if (note == null) {
            return false;
        }
        CompoundTag tag = HolidayItem.data(stack).orElseThrow();
        boolean over = passed.test(note);
        if (tag.getBoolean(OVER) == over) {
            return false;
        }
        tag.putBoolean(OVER, over);
        CustomData.update(DataComponents.CUSTOM_DATA, stack, data -> data.put(HolidayItem.TAG, tag));
        return true;
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!level.isClientSide() && level.getGameTime() % CHECK == 0) {
            refresh(stack, passed);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.addAll(words(stack));
    }

    static List<Component> words(ItemStack stack) {
        return HolidayItem.read(stack).map(note -> {
            List<Component> lines = new java.util.ArrayList<>(List.of(
                    Component.translatable("hearthvalley.bouquet.from", note.name(FROM)).withStyle(ChatFormatting.GRAY),
                    Component.translatable("hearthvalley.bouquet.to", note.name(TO)).withStyle(ChatFormatting.GRAY),
                    note.date().copy().withStyle(ChatFormatting.DARK_GRAY)));
            if (HolidayItem.data(stack).orElseThrow().getBoolean(OVER)) {
                lines.add(Component.translatable("hearthvalley.bouquet.over").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
            }
            return lines;
        }).orElse(List.of());
    }
}
