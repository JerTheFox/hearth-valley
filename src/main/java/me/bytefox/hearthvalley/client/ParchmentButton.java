package me.bytefox.hearthvalley.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * A button in MineColonies' look: their parchment button from the building windows, used by reference from their jar
 * (never copied), stretched by its two ends, a wide one with the middle of the texture between them. Dark ink, no shadow; greyed out when inactive.
 */
public final class ParchmentButton extends Button {
    public static final int HEIGHT = 17;
    private static final int TEXTURE_WIDTH = 86;
    /** The texture's ends with their rounded corners, never drawn inside a button. */
    private static final int END = 6;
    private static final ResourceLocation NORMAL = ResourceLocation.fromNamespaceAndPath("minecolonies",
            "textures/gui/builderhut/builder_button_medium.png");
    private static final ResourceLocation INACTIVE = ResourceLocation.fromNamespaceAndPath("minecolonies",
            "textures/gui/builderhut/builder_button_medium_disabled.png");

    public ParchmentButton(int x, int y, int width, Component message, OnPress onPress) {
        super(x, y, width, HEIGHT, message, onPress, DEFAULT_NARRATION);
    }

    @Override
    protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        draw(graphics, Minecraft.getInstance().font, getMessage(), getX(), getY(), width, active, isHoveredOrFocused());
    }

    /** How wide a button is for its words, with a little room around them. */
    static int width(Font font, Component message) {
        return font.width(message) + 14;
    }

    /** The button alone, for windows that keep no widgets. */
    static void draw(GuiGraphics graphics, Font font, Component message, int x, int y, int width, boolean active, boolean over) {
        ResourceLocation texture = active ? NORMAL : INACTIVE;
        int left = Math.min(width / 2, TEXTURE_WIDTH / 2);
        // The right part is the whole texture at most, but for its left end.
        int right = Math.min(width - left, TEXTURE_WIDTH - END);
        int middle = TEXTURE_WIDTH - 2 * END;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.blit(texture, x, y, 0, 0, left, HEIGHT, TEXTURE_WIDTH, HEIGHT);
        for (int at = left; at < width - right; at += middle) {
            graphics.blit(texture, x + at, y, END, 0, Math.min(middle, width - right - at), HEIGHT, TEXTURE_WIDTH, HEIGHT);
        }
        graphics.blit(texture, x + width - right, y, TEXTURE_WIDTH - right, 0, right, HEIGHT, TEXTURE_WIDTH, HEIGHT);
        RenderSystem.disableBlend();
        if (active && over) {
            graphics.fill(x + 2, y + 2, x + width - 2, y + HEIGHT - 2, 0x20FFFFFF);
        }
        int ink = !active ? BookStyle.INACTIVE : over ? BookStyle.TITLE : BookStyle.INK;
        graphics.drawString(font, message, x + (width - font.width(message)) / 2, y + (HEIGHT - font.lineHeight) / 2 + 1, ink, false);
    }
}
