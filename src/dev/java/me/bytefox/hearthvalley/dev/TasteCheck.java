package me.bytefox.hearthvalley.dev;

import me.bytefox.hearthvalley.client.GiftScreen;
import me.bytefox.hearthvalley.client.TalkMenuScreen;
import me.bytefox.hearthvalley.gifts.GiftMenu;
import me.bytefox.hearthvalley.gifts.GiftService;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Tastes (HV-12) with a grumbler: asked what they like, a friend who told all they will yet names what they can't stand;
 * a full shulker box doesn't go into the gift slot and an empty one does; a fair guess is taken and "will do" the week
 * after; a cake is welcome on their birthday. Screenshots {@code live-tastes-*.png}.
 */
final class TasteCheck extends TalkCheck {
    private static final int STEP = 40;
    static String guess = "";

    private int ticks;

    TasteCheck(int colonyId, int citizenId) {
        super(colonyId, citizenId);
    }

    @Override
    boolean tick(Minecraft minecraft) {
        if (++ticks % STEP != 0) {
            return false;
        }
        Item thing = BuiltInRegistries.ITEM.get(ResourceLocation.parse(guess));
        switch (ticks / STEP) {
            case 1 -> {
                command(minecraft, "hvdebug gifts reset " + citizenId);
                command(minecraft, "hvdebug birthday " + citizenId + " learn");
                command(minecraft, "hvdebug friendship " + citizenId + " 25");
                for (int i = 0; i < 4; i++) {
                    command(minecraft, "hvdebug learn " + citizenId);
                }
                command(minecraft, "give @s minecraft:shulker_box[minecraft:container=[{slot:0,item:{id:\"minecraft:diamond\",count:3}}]]");
                command(minecraft, "give @s minecraft:white_shulker_box");
                command(minecraft, "give @s minecraft:cake");
            }
            case 2 -> click(minecraft, true);
            case 3 -> press(minecraft, "likes");
            case 5 -> {
                LiveRunsClient.shot(minecraft, "live-tastes-1-cant-stand");
                said(minecraft);
                press(minecraft, "gift");
            }
            case 6 -> itemIn(minecraft, Items.SHULKER_BOX);
            case 7 -> {
                LiveRunsClient.shot(minecraft, "live-tastes-2-full-box");
                inSlot(minecraft, "a full shulker box", Items.AIR);
                itemIn(minecraft, Items.WHITE_SHULKER_BOX);
            }
            case 8 -> {
                LiveRunsClient.shot(minecraft, "live-tastes-3-empty-box");
                inSlot(minecraft, "an empty shulker box", Items.WHITE_SHULKER_BOX);
                // Back out of the slot, and the guess in.
                minecraft.gameMode.handleInventoryMouseClick(minecraft.player.containerMenu.containerId, 0, 0,
                        net.minecraft.world.inventory.ClickType.QUICK_MOVE, minecraft.player);
            }
            case 9 -> itemIn(minecraft, thing);
            case 10 -> {
                hint(minecraft, GiftService.Hint.UNKNOWN, "live-tastes-4-guess");
                give(minecraft);
            }
            case 11 -> {
                LiveRunsClient.shot(minecraft, "live-tastes-5-thanks");
                if (minecraft.screen instanceof GiftScreen) {
                    failures.add(" the guess wasn't taken");
                }
                minecraft.setScreen(null);
                command(minecraft, "time add " + 7 * 24000);
            }
            // The mod looks for a new day every five seconds.
            case 15, 19 -> click(minecraft, true);
            case 16, 20 -> press(minecraft, "gift");
            case 17 -> itemIn(minecraft, thing);
            case 18 -> {
                hint(minecraft, GiftService.Hint.NEUTRAL, "live-tastes-6-will-do");
                minecraft.gameMode.handleInventoryButtonClick(minecraft.player.containerMenu.containerId, GiftMenu.CANCEL);
                command(minecraft, "hvdebug friendship " + citizenId + " 10");
                // The new day may not have begun in the colony yet.
                command(minecraft, "hvdebug calendar next");
                command(minecraft, "hvdebug birthday " + citizenId + " today");
            }
            case 21 -> itemIn(minecraft, Items.CAKE);
            case 22 -> {
                hint(minecraft, GiftService.Hint.BIRTHDAY_CAKE, "live-tastes-7-birthday-cake");
                give(minecraft);
            }
            case 23 -> {
                // The rapport, 8 up for the cake, is in the chat of the log.
                command(minecraft, "hvdebug friendship " + citizenId);
                command(minecraft, "hvdebug tastes " + citizenId);
            }
            case 24 -> {
                LiveRunsClient.shot(minecraft, "live-tastes-8-after");
                LiveRunsClient.report(failures.isEmpty() ? "PASS, told what they can't stand; a full box is no gift; a guess will do; a birthday cake is welcome"
                        : "FAIL," + String.join(";", failures));
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    private void inSlot(Minecraft minecraft, String what, Item expected) {
        ItemStack there = minecraft.player.containerMenu.getSlot(0).getItem();
        LiveRunsClient.report("{}: in the gift slot {}", what, there);
        if (!(minecraft.screen instanceof GiftScreen) || !there.is(expected) && !(there.isEmpty() && expected == Items.AIR)) {
            failures.add(" " + what + " left " + there + " in the slot of " + minecraft.screen);
        }
    }

    /** The words are the plain ones while the voices have no lines, theirs once they do. */
    private void said(Minecraft minecraft) {
        try {
            var field = TalkMenuScreen.class.getDeclaredField("line");
            field.setAccessible(true);
            Component line = (Component) field.get(minecraft.screen);
            LiveRunsClient.report("likes: {}", line.getString());
            if (!(line.getContents() instanceof TranslatableContents words) || !words.getKey().contains("likes.hate") || line.getString().contains("hearthvalley.")) {
                failures.add(" not told what they can't stand: " + line);
            }
        } catch (ReflectiveOperationException | IllegalArgumentException e) {
            failures.add(" can't read the menu: " + e);
        }
    }
}
