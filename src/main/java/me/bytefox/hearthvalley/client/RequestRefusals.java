package me.bytefox.hearthvalley.client;

import com.minecolonies.api.colony.ICitizenDataView;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.Action;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;

/**
 * MineColonies' window tells the server that it closed, and to a friend of the colony the server answers in the chat that
 * they may not. One closed window with a request takes one such line away; any other line stays. The server answers in the
 * order it was asked, so of a line of ours and a real one exactly one is left.
 */
final class RequestRefusals {
    private static final String REFUSED = "com.minecolonies.coremod.item.permissionscepter.permission.deny";
    /** Milliseconds a line is waited for: without one, a later line is a real one. */
    private static final long WAIT = 3000;

    private static int expected;
    private static long until;

    private RequestRefusals() {
    }

    /** A window with a request closes, and MineColonies is about to tell the server. */
    static void closing(ICitizenDataView citizen) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }
        var colony = IColonyManager.getInstance().getColonyView(citizen.getColonyId(), minecraft.level.dimension());
        if (colony != null && !colony.getPermissions().hasPermission(minecraft.player, Action.MANAGE_HUTS)) {
            expected = waiting() + 1;
            until = System.currentTimeMillis() + WAIT;
        }
    }

    private static int waiting() {
        return System.currentTimeMillis() < until ? expected : 0;
    }

    static void chat(ClientChatReceivedEvent.System event) {
        if (event.getMessage().getContents() instanceof TranslatableContents words && words.getKey().equals(REFUSED) && waiting() > 0) {
            expected--;
            event.setCanceled(true);
        }
    }
}
