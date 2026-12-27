package me.bytefox.hearthvalley.client;

import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.core.entity.visitor.VisitorCitizen;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.network.TalkMenuOpen;
import me.bytefox.hearthvalley.talk.TalkClick;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The click that opens the talk menu, decided on the client by the player's own settings: that click doesn't reach
 * MineColonies, and the server is asked to open the menu instead. Every other click is MineColonies' as usual, and every
 * click on a guest of the tavern: there is no talking with them.
 */
@EventBusSubscriber(modid = HearthValley.MODID, value = Dist.CLIENT)
public final class TalkClickHandler {
    private TalkClickHandler() {
    }

    /** A click passed on to MineColonies by this handler itself, not to be caught again. */
    private static boolean passing;

    @SubscribeEvent
    public static void interact(PlayerInteractEvent.EntityInteract event) {
        if (passing || !event.getLevel().isClientSide() || event.getHand() != InteractionHand.MAIN_HAND
                || !(event.getTarget() instanceof AbstractEntityCitizen citizen) || citizen instanceof VisitorCitizen) {
            return;
        }
        boolean shift = event.getEntity().isShiftKeyDown();
        boolean swapped = ClientSettings.SWAP_TALK_CLICK.get();
        if (TalkClick.opensMenu(shift, swapped)) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            PacketDistributor.sendToServer(new TalkMenuOpen(citizen.getCitizenColonyHandler().getColonyId(), citizen.getCivilianID()));
        } else if (swapped && shift) {
            // MineColonies opens the colonist's window on a plain click only (Shift + click is their inventory): with the
            // clicks swapped, Shift + click goes to MineColonies as a plain one.
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            passPlain(citizen, event.getHand());
        }
    }

    private static void passPlain(AbstractEntityCitizen citizen, InteractionHand hand) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.gameMode == null) {
            return;
        }
        boolean held = minecraft.player.input.shiftKeyDown;
        passing = true;
        try {
            minecraft.player.input.shiftKeyDown = false;
            minecraft.player.setShiftKeyDown(false);
            minecraft.gameMode.interact(minecraft.player, citizen, hand);
        } finally {
            passing = false;
            minecraft.player.input.shiftKeyDown = held;
            minecraft.player.setShiftKeyDown(held);
        }
    }
}
