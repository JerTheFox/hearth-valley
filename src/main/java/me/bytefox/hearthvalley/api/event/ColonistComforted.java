package me.bytefox.hearthvalley.api.event;

import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;

/**
 * A player comforted a colonist in mourning, which works once a day for each colonist. A colonist who looks after a player
 * is {@link ColonistCared}. Experimental until 1.0.
 *
 * @param deceased the name of the one they mourn
 */
public record ColonistComforted(ICitizenData citizen, UUID player, String deceased) {
}
