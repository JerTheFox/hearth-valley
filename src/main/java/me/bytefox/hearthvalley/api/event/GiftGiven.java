package me.bytefox.hearthvalley.api.event;

import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.gifts.Taste;

/**
 * A player gave a colonist something.
 *
 * @param taste     how the colonist takes the gift as a whole: a holiday's treat they'd dislike on another day is NEUTRAL
 * @param counted   whether it moved their friendship: only two gifts a week do, and a trifle never does
 * @param overLimit whether it didn't count for being one gift too many this week
 * @param birthday  whether it was the player's gift on the colonist's birthday: beyond the week's two, and warmer
 */
public record GiftGiven(ICitizenData citizen, UUID player, Taste taste, boolean counted, boolean overLimit, boolean birthday) {
}
