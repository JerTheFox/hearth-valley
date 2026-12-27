package me.bytefox.hearthvalley.dev;

import me.bytefox.hearthvalley.client.GiftScreen;
import me.bytefox.hearthvalley.gifts.GiftMenu;
import me.bytefox.hearthvalley.gifts.GiftService;
import me.bytefox.hearthvalley.talk.TalkMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

import com.minecolonies.api.colony.IColonyManager;
import me.bytefox.hearthvalley.client.ClientSettings;
import me.bytefox.hearthvalley.client.TalkMenuScreen;
import me.bytefox.hearthvalley.network.TalkMenuChoice;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Task 115 check, client side: Shift and right click opens the talk menu and a plain click MineColonies' window; the
 * answers come into the menu; with the click swapped in the settings, a plain click opens the menu.
 * Praise is grey without a reason and for a week after; the gift button after the day's gift and the week's two; the
 * same thing twice in a week stays with the player. Screenshots {@code live-talk-*.png}.
 */
class TalkCheck {
    /** Long enough for an answer to come after its half second of dots. */
    private static final int STEP = 40;
    /** The mod looks for a new day every five seconds. */
    private static final int NEW_DAY = 120;

    private final int colonyId;
    final int citizenId;
    final List<String> failures = new ArrayList<>();
    private int ticks = -NEW_DAY;

    TalkCheck(int colonyId, int citizenId) {
        this.colonyId = colonyId;
        this.citizenId = citizenId;
    }

    /** One client tick; true when the check is over. */
    boolean tick(Minecraft minecraft) {
        if (ticks == -NEW_DAY) {
            // The world was saved on a day this colonist had been praised: a week on, praise counts again.
            command(minecraft, "time add " + 7 * 24000);
        }
        ticks++;
        if (ticks <= 0 || ticks % STEP != 0) {
            return false;
        }
        switch (ticks / STEP) {
            case 1 -> {
                // Whatever a manual game left in the settings, the check starts with the default click.
                ClientSettings.SWAP_TALK_CLICK.set(false);
                click(minecraft, true);
            }
            case 2 -> expect(minecraft, "shift click", true, "live-talk-1-menu");
            case 3 -> {
                // Nothing to praise a colonist for yet: the button is grey and says what will do.
                hover(minecraft, "praise");
                choose("how");
            }
            case 4 -> answer(minecraft, "how", "live-talk-2-how");
            case 5 -> {
                greyed(minecraft, "praise without a reason", TalkMenu.PRAISE_NONE, "live-talk-2b-praise-none");
                choose("likes");
            }
            case 6 -> answer(minecraft, "likes", "live-talk-3-likes");
            case 7 -> {
                choose("bye");
                minecraft.setScreen(null);
            }
            case 8 -> click(minecraft, false);
            case 9 -> {
                expect(minecraft, "plain click", false, "live-talk-4-minecolonies");
                minecraft.setScreen(null);
                ClientSettings.SWAP_TALK_CLICK.set(true);
            }
            case 10 -> click(minecraft, false);
            case 11 -> {
                expect(minecraft, "plain click, swapped", true, "live-talk-5-swapped");
                minecraft.setScreen(null);
            }
            case 12 -> click(minecraft, true);
            case 13 -> {
                expect(minecraft, "shift click, swapped", false, "live-talk-6-swapped-shift");
                minecraft.setScreen(null);
                ClientSettings.SWAP_TALK_CLICK.set(false);
                // A friend now: the menu grows "what do you think of…".
                minecraft.player.connection.sendCommand("hvdebug friendship " + citizenId + " 25");
                // And in grief: the menu grows "my condolences" after "how are you".
                minecraft.player.connection.sendCommand("hvdebug grief " + citizenId + " start");
                // No gifts this week yet, whatever earlier runs gave; two cakes, one more than will be taken.
                minecraft.player.connection.sendCommand("hvdebug gifts reset " + citizenId);
                minecraft.player.connection.sendCommand("give @s minecraft:cake 2");
            }
            case 14 -> click(minecraft, true);
            case 15 -> {
                expect(minecraft, "shift click, a friend", true, "live-talk-7-friend");
                press(minecraft, "news");
            }
            case 16 -> {
                LiveRunsClient.shot(minecraft, "live-talk-8-news");
                List<String> options = options(minecraft);
                LiveRunsClient.report("a friend's menu: {}", options);
                if (!options.contains("think") || !options.contains("news")) {
                    failures.add(" no news or think for a friend: " + options);
                }
                press(minecraft, "think");
            }
            case 17 -> {
                LiveRunsClient.shot(minecraft, "live-talk-9-who");
                List<String> options = options(minecraft);
                LiveRunsClient.report("neighbours: {}", options);
                String neighbour = options.stream().filter(option -> option.startsWith("think:")).findFirst().orElse(null);
                if (neighbour == null || !options.contains("back")) {
                    failures.add(" no neighbours to pick: " + options);
                } else {
                    press(minecraft, neighbour);
                }
            }
            case 18 -> {
                LiveRunsClient.shot(minecraft, "live-talk-10-think");
                List<String> options = options(minecraft);
                if (!options.contains("think") || options.contains("back")) {
                    failures.add(" the menu didn't come back after the answer: " + options);
                }
                if (!options.contains("comfort")) {
                    failures.add(" no condolences for someone in grief: " + options);
                }
                press(minecraft, "comfort");
            }
            case 19 -> {
                LiveRunsClient.shot(minecraft, "live-talk-11-comfort");
                press(minecraft, "gift");
            }
            case 20 -> {
                if (!(minecraft.screen instanceof GiftScreen)) {
                    failures.add(" \"A gift…\" opened no gift window: " + minecraft.screen);
                }
                LiveRunsClient.shot(minecraft, "live-talk-12-gift");
                minecraft.gameMode.handleInventoryButtonClick(minecraft.player.containerMenu.containerId, GiftMenu.CANCEL);
            }
            case 21 -> {
                // Cancel goes back to the talk with the colonist; then the gift window again.
                if (!(minecraft.screen instanceof TalkMenuScreen)) {
                    failures.add(" Cancel didn't go back to the talk menu: " + minecraft.screen);
                }
                LiveRunsClient.shot(minecraft, "live-talk-12-gift-cancel");
                press(minecraft, "gift");
            }
            // A while later the colonist still waits, the window still open: a cake in, given.
            case 22 -> {
                if (!(minecraft.screen instanceof GiftScreen)) {
                    failures.add(" the gift window closed by itself");
                }
                itemIn(minecraft, Items.CAKE);
            }
            case 23, 37 -> give(minecraft);
            case 24, 38 -> click(minecraft, true);
            case 25, 39 -> hover(minecraft, "gift");
            case 26 -> {
                greyed(minecraft, "a second gift the same day", TalkMenu.GIFT_TOMORROW, "live-talk-13-gift-tomorrow");
                minecraft.setScreen(null);
                command(minecraft, "time add 24000");
            }
            // The mod looks for a new day every five seconds.
            case 29 -> click(minecraft, true);
            case 30 -> press(minecraft, "gift");
            case 31 -> itemIn(minecraft, Items.CAKE);
            case 32 -> {
                // The next day a gift counts again, but not the same thing: it stays with the player.
                hint(minecraft, GiftService.Hint.AGAIN, "live-talk-14-gift-again");
                give(minecraft);
            }
            case 33 -> {
                if (!(minecraft.screen instanceof GiftScreen)) {
                    failures.add(" the same cake was taken: " + minecraft.screen);
                }
                minecraft.gameMode.handleInventoryButtonClick(minecraft.player.containerMenu.containerId, GiftMenu.CANCEL);
                // Food is the Harvest Festival's treat.
                command(minecraft, "hvdebug holiday harvest");
                command(minecraft, "give @s minecraft:bread 1");
            }
            case 34 -> press(minecraft, "gift");
            case 35 -> itemIn(minecraft, Items.BREAD);
            case 36 -> hint(minecraft, GiftService.Hint.FAVOURED, "live-talk-15-gift-treat");
            case 40 -> {
                greyed(minecraft, "a third gift this week", TalkMenu.WAIT, "live-talk-16-gift-week");
                if (minecraft.player.getInventory().countItem(Items.CAKE) != 1 || minecraft.player.getInventory().countItem(Items.BREAD) != 0) {
                    failures.add(" with the player: " + minecraft.player.getInventory().countItem(Items.CAKE) + " cakes, "
                            + minecraft.player.getInventory().countItem(Items.BREAD) + " bread");
                }
            }
            // Praise: getting well is a reason and has an answer of its own; once thanked for, the button waits a week.
            case 41 -> {
                minecraft.setScreen(null);
                command(minecraft, "hvdebug occasions " + citizenId + " well");
            }
            case 42 -> click(minecraft, true);
            case 43 -> hover(minecraft, "praise");
            case 44 -> {
                List<String> options = options(minecraft);
                LiveRunsClient.report("praise with a reason: {}", options);
                LiveRunsClient.shot(minecraft, "live-talk-17-praise-reason");
                if (!options.contains(TalkMenu.PRAISE + "well") || !active(minecraft, "praise")) {
                    failures.add(" praise isn't offered for getting well: " + options);
                }
                press(minecraft, TalkMenu.PRAISE + "well");
            }
            case 45 -> hover(minecraft, "praise");
            case 46 -> {
                greyed(minecraft, "praise again", TalkMenu.PRAISE_WAIT + "7", "live-talk-18-praise-wait");
                if (!key(minecraft).startsWith("hearthvalley.line.praise.well.")) {
                    failures.add(" praise for getting well is answered with " + key(minecraft));
                }
                press(minecraft, "bye");
                minecraft.setScreen(null);
                LiveRunsClient.report(failures.isEmpty() ? "PASS, the menu opens by the chosen click and answers; praise takes a reason; gifts through the gift window"
                        : "FAIL," + String.join(";", failures));
                return true;
            }
            default -> {
            }
        }
        return false;
    }

    /** A shift click on the thing in the player's inventory moves one into the gift slot. */
    void itemIn(Minecraft minecraft, net.minecraft.world.item.Item item) {
        if (minecraft.screen instanceof GiftScreen screen) {
            point(minecraft, screen.getGuiLeft() + GiftMenu.GIFT_X - 6, screen.getGuiTop() + GiftMenu.GIFT_Y + 8);
        }
        var menu = minecraft.player.containerMenu;
        for (int i = 1; i < menu.slots.size(); i++) {
            if (menu.getSlot(i).getItem().is(item)) {
                minecraft.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.QUICK_MOVE, minecraft.player);
                return;
            }
        }
        failures.add(" no " + item + " to give");
    }

    static void command(Minecraft minecraft, String command) {
        minecraft.player.connection.sendCommand(command);
    }

    static void give(Minecraft minecraft) {
        minecraft.gameMode.handleInventoryButtonClick(minecraft.player.containerMenu.containerId, GiftMenu.GIVE);
    }

    /** What the gift window knows of the thing in the slot; {@link #itemIn} left the mouse where its words show. */
    void hint(Minecraft minecraft, GiftService.Hint expected, String shot) {
        LiveRunsClient.shot(minecraft, shot);
        GiftService.Hint hint = minecraft.player.containerMenu instanceof GiftMenu menu ? menu.hint() : null;
        LiveRunsClient.report("the gift window knows: {}", hint);
        if (hint != expected) {
            failures.add(" the gift window knows " + hint + ", not " + expected);
        }
    }

    /** The button of the first choice beginning so; null without one. */
    private AbstractWidget button(Minecraft minecraft, String option) {
        List<String> options = options(minecraft);
        for (int i = 0; i < options.size(); i++) {
            if (options.get(i).startsWith(option) && minecraft.screen.children().get(i) instanceof AbstractWidget button) {
                return button;
            }
        }
        return null;
    }

    private boolean active(Minecraft minecraft, String option) {
        AbstractWidget button = button(minecraft, option);
        return button != null && button.active;
    }

    /** The mouse over a choice, for the screenshot of its words. */
    private void hover(Minecraft minecraft, String option) {
        AbstractWidget button = button(minecraft, option);
        if (button == null) {
            failures.add(" no " + option + " in the menu: " + options(minecraft));
            return;
        }
        point(minecraft, button.getX() + 8, button.getY() + 6);
    }

    private void point(Minecraft minecraft, int x, int y) {
        try {
            BookDriver.point(minecraft, x, y);
        } catch (ReflectiveOperationException e) {
            failures.add(" can't move the mouse: " + e);
        }
    }

    /** The choice is there, greyed; the mouse is over it since the step before. */
    private void greyed(Minecraft minecraft, String what, String option, String shot) {
        LiveRunsClient.shot(minecraft, shot);
        List<String> options = options(minecraft);
        LiveRunsClient.report("{}: {}, active {}", what, options, active(minecraft, option));
        if (options.stream().noneMatch(o -> o.startsWith(option)) || active(minecraft, option)) {
            failures.add(" " + what + " isn't greyed: " + options);
        }
    }

    /** A choice in the open menu, as a click on its button. */
    void press(Minecraft minecraft, String option) {
        try {
            var choose = TalkMenuScreen.class.getDeclaredMethod("choose", String.class);
            choose.setAccessible(true);
            choose.invoke(minecraft.screen, option);
        } catch (ReflectiveOperationException | ClassCastException | IllegalArgumentException e) {
            failures.add(" can't press " + option + ": " + e);
        }
    }

    @SuppressWarnings("unchecked")
    private List<String> options(Minecraft minecraft) {
        try {
            var field = TalkMenuScreen.class.getDeclaredField("options");
            field.setAccessible(true);
            return (List<String>) field.get(minecraft.screen);
        } catch (ReflectiveOperationException | IllegalArgumentException e) {
            return List.of();
        }
    }

    void click(Minecraft minecraft, boolean shift) {
        var colony = IColonyManager.getInstance().getColonyView(colonyId, minecraft.level.dimension());
        var view = colony == null ? null : colony.getCitizen(citizenId);
        var body = view == null ? null : minecraft.level.getEntity(view.getEntityId());
        if (body == null) {
            failures.add(" the colonist isn't loaded");
            return;
        }
        // The local player's Shift is read from the keyboard input, not from the entity's flag.
        minecraft.player.input.shiftKeyDown = shift;
        minecraft.gameMode.interact(minecraft.player, body, InteractionHand.MAIN_HAND);
        minecraft.player.input.shiftKeyDown = false;
    }

    private void expect(Minecraft minecraft, String what, boolean menu, String shot) {
        String screen = minecraft.screen == null ? "none" : minecraft.screen.getClass().getSimpleName();
        LiveRunsClient.report("{}: screen {}", what, screen);
        LiveRunsClient.shot(minecraft, shot);
        boolean ours = minecraft.screen instanceof TalkMenuScreen;
        // Not the menu means MineColonies' colonist window (a BlockUI screen), not their inventory.
        boolean right = menu ? ours : screen.equals("BOScreen");
        if (!right) {
            failures.add(" " + what + " opened " + screen);
        }
    }

    private void choose(String option) {
        PacketDistributor.sendToServer(new TalkMenuChoice(colonyId, citizenId, option));
    }

    /** The key of the line in the open menu; "" without one. */
    private static String key(Minecraft minecraft) {
        try {
            var field = TalkMenuScreen.class.getDeclaredField("line");
            field.setAccessible(true);
            return ((Component) field.get(minecraft.screen)).getContents() instanceof TranslatableContents words ? words.getKey() : "";
        } catch (ReflectiveOperationException | IllegalArgumentException e) {
            return "";
        }
    }

    private void answer(Minecraft minecraft, String option, String shot) {
        LiveRunsClient.shot(minecraft, shot);
        if (!(minecraft.screen instanceof TalkMenuScreen)) {
            failures.add(" the menu closed before " + option);
            return;
        }
        try {
            var field = TalkMenuScreen.class.getDeclaredField("line");
            field.setAccessible(true);
            String line = ((Component) field.get(minecraft.screen)).getString();
            LiveRunsClient.report("{}: {}", option, line);
            if (line.equals("...") || line.isBlank()) {
                failures.add(" no line for " + option);
            }
        } catch (ReflectiveOperationException e) {
            failures.add(" can't read the menu: " + e);
        }
    }
}
