package me.bytefox.hearthvalley.api.event;

import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;

/**
 * A player brought a colonist something that means nothing to them: not a gift, given back, and it took one of the
 * week's gifts if {@code counted}. Experimental until 1.0.
 */
public record GiftMissed(ICitizenData citizen, UUID player, boolean counted) {
}
