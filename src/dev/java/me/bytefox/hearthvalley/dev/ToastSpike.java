package me.bytefox.hearthvalley.dev;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Spike 004, client side: alerts as cards in the corner, the way advancements show. Four cards at once (more than
 * fit), then a vanilla advancement-style card from another source, to see the queue. Screenshots
 * {@code live-toast-*.png}.
 */
final class ToastSpike {
    private static final ResourceLocation BACKGROUND = ResourceLocation.withDefaultNamespace("toast/advancement");
    private static final long SHOWN_MS = 5000;

    private int ticks;

    /** One client tick; true when the scenario is over. */
    boolean tick(Minecraft minecraft) {
        ticks++;
        ToastComponent toasts = minecraft.getToasts();
        if (ticks == 1) {
            toasts.addToast(new Card(new ItemStack(Items.BREAD), "Thomas", "We're out of bread, mayor"));
            toasts.addToast(new Card(new ItemStack(Items.OAK_PLANKS), "Darcy", "No planks for the bakery"));
            toasts.addToast(new Card(new ItemStack(Items.CAKE), "Nils", "It's my birthday today"));
            toasts.addToast(new Card(new ItemStack(Items.IRON_SWORD), "Colony", "Raiders at the gate!"));
            toasts.addToast(new net.minecraft.client.gui.components.toasts.SystemToast(
                    net.minecraft.client.gui.components.toasts.SystemToast.SystemToastId.PERIODIC_NOTIFICATION,
                    Component.literal("Another mod"), Component.literal("its own card in the same corner")));
        } else if (ticks == 30) {
            LiveRunsClient.shot(minecraft, "live-toast-1");
        } else if (ticks == 140) {
            LiveRunsClient.shot(minecraft, "live-toast-2");
        } else if (ticks == 260) {
            LiveRunsClient.shot(minecraft, "live-toast-3");
            LiveRunsClient.report("PASS, cards shown: look at the screenshots for the queue and the layout");
            return true;
        }
        return false;
    }

    /** A card: an item icon, who says it and what. */
    private record Card(ItemStack icon, String who, String what) implements Toast {
        @Override
        public Visibility render(GuiGraphics graphics, ToastComponent toasts, long shownFor) {
            var font = toasts.getMinecraft().font;
            graphics.blitSprite(BACKGROUND, 0, 0, width(), height());
            graphics.renderFakeItem(icon, 8, 8);
            graphics.drawString(font, who, 30, 7, 0xFFFFFF00, false);
            graphics.drawString(font, what, 30, 18, 0xFFFFFFFF, false);
            return shownFor >= SHOWN_MS * toasts.getNotificationDisplayTimeMultiplier() ? Visibility.HIDE : Visibility.SHOW;
        }
    }
}
