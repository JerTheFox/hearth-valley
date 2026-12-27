package me.bytefox.hearthvalley.api.event;

import java.util.List;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import net.minecraft.network.chat.Component;

/**
 * A colonist said a line to players: over their head and, as each player chose, in the chat.
 *
 * @param players  who heard it
 * @param personal said to the player (thanks, a milestone), not in passing
 */
public record ColonistSpoke(ICitizenData citizen, List<UUID> players, Component line, boolean personal) {
}
