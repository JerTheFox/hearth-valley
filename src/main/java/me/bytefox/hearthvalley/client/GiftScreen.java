package me.bytefox.hearthvalley.client;

import java.util.List;

import me.bytefox.hearthvalley.gifts.GiftMenu;
import me.bytefox.hearthvalley.gifts.GiftService;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.Inventory;

/** The gift window, on the same sheet of paper as the talk menu: the gift slot, Give and Cancel, the player's inventory. */
public final class GiftScreen extends AbstractContainerScreen<GiftMenu> {
    private ParchmentButton give;

    public GiftScreen(GiftMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 176;
        imageHeight = GiftMenu.INVENTORY_Y + 58 + 25;
    }

    @Override
    protected void init() {
        super.init();
        // Each button as wide as its word, right of the gift slot: a long translation isn't cut short.
        int y = topPos + GiftMenu.GIFT_Y;
        Component giveLabel = Component.translatable("hearthvalley.gift.give");
        Component cancelLabel = Component.translatable("hearthvalley.gift.cancel");
        int giveWidth = Math.max(46, font.width(giveLabel) + 14);
        int cancelWidth = Math.max(46, font.width(cancelLabel) + 14);
        int x = leftPos + GiftMenu.GIFT_X + 26;
        give = addRenderableWidget(new ParchmentButton(x, y, giveWidth, giveLabel, button -> press(GiftMenu.GIVE)));
        addRenderableWidget(new ParchmentButton(x + giveWidth + 4, y, cancelWidth, cancelLabel, button -> press(GiftMenu.CANCEL)));
    }

    private void press(int button) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        GiftService.Hint hint = menu.getSlot(0).hasItem() ? menu.hint() : GiftService.Hint.UNKNOWN;
        give.active = menu.getSlot(0).hasItem() && GiftMenu.useful(hint);
        super.render(graphics, mouseX, mouseY, partialTick);
        if (hint != GiftService.Hint.UNKNOWN) {
            // Left of the slot: the mark of what is known, its words under the mouse.
            int x = leftPos + GiftMenu.GIFT_X - BookStyle.MARK_WIDTH - 3;
            int y = topPos + GiftMenu.GIFT_Y + 4;
            BookStyle.tasteMark(graphics, hint == GiftService.Hint.FAVOURED || hint == GiftService.Hint.BIRTHDAY_CAKE ? "LIKE" : hint.name(), x, y);
            if (mouseX >= x - 2 && mouseX < x + BookStyle.MARK_WIDTH + 2 && mouseY >= y - 3 && mouseY < y + 11) {
                Component known = Component.translatable("hearthvalley.gift.hint." + hint.name().toLowerCase(java.util.Locale.ROOT));
                graphics.renderComponentTooltip(font, hint == GiftService.Hint.FAVOURED && menu.header().birthday()
                        ? List.of(known, treats().withStyle(ChatFormatting.GRAY)) : List.of(known), mouseX, mouseY);
            }
        }
        renderTooltip(graphics, mouseX, mouseY);
        // The line about the birthday or the holiday is short; under the mouse it says the rest.
        int lineY = topPos + 7 + BookStyle.HEADER_HEIGHT;
        if ((menu.header().birthday() || menu.header().treats() >= 0) && mouseX >= leftPos + 8 && mouseX < leftPos + imageWidth - 8 && mouseY >= lineY - 1 && mouseY < lineY + 9) {
            graphics.renderComponentTooltip(font, menu.header().birthday() ? List.of(Component.translatable("hearthvalley.gift.birthday.tooltip"))
                    : List.of(Component.translatable("hearthvalley.gift.treats.tooltip"), week().withStyle(ChatFormatting.GRAY)), mouseX, mouseY);
        }
    }

    private MutableComponent week() {
        return Component.translatable("hearthvalley.gift.week", menu.header().given(), menu.header().perWeek());
    }

    private MutableComponent treats() {
        return Component.translatable("hearthvalley.gift.treats", menu.header().treats());
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        BookStyle.paper(graphics, leftPos, topPos, imageWidth, imageHeight, 3);
        menu.slots.forEach(slot -> BookStyle.sunkenSlot(graphics, leftPos + slot.x - 1, topPos + slot.y - 1));
        // The gift above, the player's things below: a rule between them.
        graphics.fill(leftPos + 8, topPos + GiftMenu.INVENTORY_Y - 7, leftPos + imageWidth - 8, topPos + GiftMenu.INVENTORY_Y - 6, BookStyle.RULE);
    }

    /** The header, as in the talk menu: their name, their job and hearts, and this week's gifts so far. */
    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        GiftMenu.Header header = menu.header();
        BookStyle.header(graphics, font, title.getString(), header.jobKey(), header.halfHearts(), 8, 7, imageWidth - 16);
        // On a birthday the gift waiting counts beyond the week's two, twice over: that is the line to see. On a holiday
        // with treats it is how many of them are left.
        graphics.drawString(font, header.birthday() ? Component.translatable("hearthvalley.gift.birthday") : header.treats() >= 0 ? treats() : week(), 8,
                7 + BookStyle.HEADER_HEIGHT, header.birthday() || header.treats() > 0 ? BookStyle.TITLE : BookStyle.FADED, false);
    }
}
