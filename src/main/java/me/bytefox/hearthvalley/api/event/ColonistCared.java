package me.bytefox.hearthvalley.api.event;

import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;

/**
 * A colonist looked after a player who is their friend and came through trouble: cure (poison or wither), bandage, heal,
 * potion, food, repair, boost (an effect after a fight) or sympathy (words alone); or a guard went for whoever hurt them:
 * {@link #DEFEND}, once a fight.
 * Experimental until 1.0.
 */
public record ColonistCared(ICitizenData citizen, UUID player, String kind) {
    public static final String DEFEND = "defend";
}
