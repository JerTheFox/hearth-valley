package me.bytefox.hearthvalley.api.event;

import com.minecolonies.api.colony.ICitizenData;

/** A child of the colony grew up: the same colonist, a grown-up now. Experimental until 1.0. */
public record ColonistGrewUp(ICitizenData citizen) {
}
