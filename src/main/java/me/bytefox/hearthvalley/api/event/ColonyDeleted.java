package me.bytefox.hearthvalley.api.event;

import me.bytefox.hearthvalley.colony.ColonyKey;

/**
 * MineColonies deleted a colony. Its id may go to a new colony, so whatever was kept for the old one under that
 * key is dropped. Experimental until 1.0.
 */
public record ColonyDeleted(ColonyKey colony) {
}
