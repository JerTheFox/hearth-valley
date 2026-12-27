package me.bytefox.hearthvalley.api;

import java.util.Optional;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import net.minecraft.network.chat.Component;

/**
 * What a colonist says to a player on an occasion ("gift.love", "greet", "milestone.friend"): set lines in the colonist's
 * voice. The mod uses it inside itself; {@link HearthValleyApi} neither hands it out nor takes another in its place. To hear
 * what was said, listen to {@link me.bytefox.hearthvalley.api.event.ColonistSpoke}. Server thread only.
 */
public interface ColonistVoice {
    /** The line, as a component each player reads in their language; empty if there is nothing to say. */
    Optional<Component> line(ICitizenData citizen, UUID listener, String occasion, Object... args);
}
