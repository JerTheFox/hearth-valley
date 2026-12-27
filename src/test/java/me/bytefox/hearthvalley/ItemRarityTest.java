package me.bytefox.hearthvalley;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.Map;
import java.util.TreeMap;

import me.bytefox.hearthvalley.book.BookBinding;
import me.bytefox.hearthvalley.calendar.HolidayItem;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import org.junit.jupiter.api.Test;

/** The color of each item's name. Epic is left for the souvenirs to come. */
class ItemRarityTest {
    private static final RegistryAccess REGISTRIES = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    private static final Map<String, Rarity> RARITIES = new TreeMap<>(Map.of(
            "mayor_book", Rarity.UNCOMMON,
            "festival_bouquet", Rarity.UNCOMMON,
            "remembrance_candle", Rarity.UNCOMMON,
            "gift_box", Rarity.UNCOMMON,
            "tournament_ribbon", Rarity.RARE,
            "present_box", Rarity.COMMON));

    @Test
    void everyItemOfTheModHasTheRarityChosenForIt() {
        Map<String, Rarity> found = new TreeMap<>();
        BuiltInRegistries.ITEM.entrySet().stream().filter(entry -> entry.getKey().location().getNamespace().equals(HearthValley.MODID))
                .forEach(entry -> found.put(entry.getKey().location().getPath(), new ItemStack(entry.getValue()).getRarity()));
        assertEquals(RARITIES, found);
    }

    /** An item as a world saved before has it: it knows nothing of rarity. */
    private static ItemStack saved(String item, String data) throws Exception {
        CompoundTag tag = TagParser.parseTag("{id: \"hearthvalley:" + item + "\", count: 1, components: {\"minecraft:custom_data\": " + data + "}}");
        return ItemStack.parse(REGISTRIES, tag).orElseThrow();
    }

    @Test
    void anItemSavedBeforeGetsItsRarityAndKeepsWhatIsWrittenOnIt() throws Exception {
        for (String item : new String[] {"festival_bouquet", "remembrance_candle", "gift_box", "tournament_ribbon"}) {
            ItemStack old = saved(item, "{hearthvalley_holiday: {id: [I; 1, 2, 3, 4], mayor: [I; 5, 6, 7, 8], colony: \"minecraft:overworld/1\","
                    + " day: 30, season: 1, dayOfSeason: 2, year: 3, from: \"Darcy Abbott\"}}");
            assertEquals(RARITIES.get(item), old.getRarity(), item);
            assertEquals("Darcy Abbott", HolidayItem.read(old).orElseThrow().name("from"), item);
            CompoundTag again = (CompoundTag) old.save(REGISTRIES);
            assertFalse(again.getCompound("components").contains("minecraft:rarity"), "nothing new is written to the world: " + again);
            assertEquals(old.get(DataComponents.CUSTOM_DATA), ItemStack.parse(REGISTRIES, again).orElseThrow().get(DataComponents.CUSTOM_DATA), item);
        }
    }

    @Test
    void aBookSavedBeforeStillKnowsItsColony() throws Exception {
        ItemStack old = saved("mayor_book", "{hearthvalley_colony: 7, hearthvalley_colony_dimension: \"minecraft:overworld\","
                + " hearthvalley_colony_name: \"Bytefox\"}");
        assertEquals(Rarity.UNCOMMON, old.getRarity());
        assertEquals(7, BookBinding.colony(old).orElseThrow());
        assertEquals("Bytefox", BookBinding.name(old));
    }
}
