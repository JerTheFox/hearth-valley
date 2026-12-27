package me.bytefox.hearthvalley.api.event;

import com.minecolonies.api.colony.ICitizenData;

/** Two colonists became friends, or fell out, from living and working together. */
public record ColonistBondTurned(ICitizenData first, ICitizenData second, boolean friends) {
}
