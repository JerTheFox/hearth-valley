package me.bytefox.hearthvalley.dev;

import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;

/**
 * {@code rarity} (HV-71): the name of each item of the mod over the hotbar and in its tooltip, in the color of its rarity.
 * They come from a command as a world saved before has them, with their notes and no rarity of their own.
 */
final class RarityCheck {
    private static final String NOTE = "{hearthvalley_holiday:{id:[I;1,2,3,4],mayor:[I;5,6,7,8],colony:\"\",day:30,season:1,dayOfSeason:2,year:3,";

    private final Minecraft minecraft = Minecraft.getInstance();
    private final Scenes steps = new Scenes(10, 60, () -> { });

    RarityCheck() {
        scene("mayor_book", Rarity.UNCOMMON, "{hearthvalley_colony:1,hearthvalley_colony_dimension:\"minecraft:overworld\",hearthvalley_colony_name:\"Bytefox\"}");
        scene("festival_bouquet", Rarity.UNCOMMON, NOTE + "from:\"Darcy Abbott\",to:\"Hunter Casey\"}}");
        scene("remembrance_candle", Rarity.UNCOMMON, NOTE + "name:\"Darcy Abbott\",job:\"com.minecolonies.job.baker\",born:\"0:5\",died:\"2:7:2\"}}");
        // One with a note of no holiday on now would vanish: exchange:hide has its tooltip.
        scene("gift_box", Rarity.UNCOMMON, "");
        scene("tournament_ribbon", Rarity.RARE, NOTE + "worn:\"Darcy Abbott\",giver:\"Dev\",outcome:\"won\"}}");
        scene("present_box", Rarity.COMMON, "");
    }

    private void scene(String item, Rarity rarity, String data) {
        String id = HearthValley.MODID + ":" + item;
        steps.scene(item, () -> {
            steps.add(() -> {
                minecraft.player.connection.sendCommand("gamemode survival");
                minecraft.player.connection.sendCommand("clear @s");
                minecraft.player.connection.sendCommand("item replace entity @s hotbar.0 with " + id
                        + (data.isEmpty() ? "" : "[minecraft:custom_data=" + data + "]"));
                minecraft.player.getInventory().selected = 0;
                return true;
            });
            steps.add(() -> BuiltInRegistries.ITEM.getKey(held().getItem()).toString().equals(id));
            steps.add(() -> {
                if (held().getRarity() != rarity) {
                    steps.fail("is " + held().getRarity());
                }
                if (held().has(DataComponents.CUSTOM_DATA) == data.isEmpty()) {
                    steps.fail("has " + held().getComponentsPatch() + " written on it");
                }
                minecraft.gui.getChat().clearMessages(false);
                return true;
            });
            steps.shot("name", () -> {
                var timer = Gui.class.getDeclaredField("toolHighlightTimer");
                timer.setAccessible(true);
                timer.setInt(minecraft.gui, 40);
                return true;
            });
            steps.shot("tooltip", () -> {
                if (!(minecraft.screen instanceof InventoryScreen)) {
                    minecraft.setScreen(new InventoryScreen(minecraft.player));
                }
                InventoryScreen screen = (InventoryScreen) minecraft.screen;
                var slot = screen.getMenu().getSlot(36);
                BookDriver.point(minecraft, screen.getGuiLeft() + slot.x + 8, screen.getGuiTop() + slot.y + 8);
                return true;
            });
        });
    }

    private ItemStack held() {
        return minecraft.player.getMainHandItem();
    }

    boolean tick() {
        return steps.tick();
    }
}
