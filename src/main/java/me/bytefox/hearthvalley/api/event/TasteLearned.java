package me.bytefox.hearthvalley.api.event;

import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.gifts.Taste;

/**
 * A player learned for the first time what a colonist thinks of an item: from a gift, their own words or a neighbour's
 * rumour. Experimental until 1.0.
 */
public record TasteLearned(ICitizenData citizen, UUID player, String item, Taste taste) {
}
