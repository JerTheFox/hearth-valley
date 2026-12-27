package me.bytefox.hearthvalley.admin;

import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.gifts.GiftService;
import me.bytefox.hearthvalley.personality.PersonalityService;

/** What the commands set in the colony's social life, without the dice and the waiting. Server thread only. */
public record Hands(PersonalityService personalities, FriendshipService friendship, GiftService gifts) {
    public void setRapport(ICitizenData citizen, UUID player, int value) {
        friendship.change(citizen, player, value - friendship.rapport(citizen, player));
    }

    public void setCharacter(ICitizenData citizen, String character) {
        personalities.setArchetype(citizen, character);
    }

    /** The player learns every taste the colonist would tell; how many they know of them now. */
    public int learnAll(ICitizenData citizen, UUID player) {
        while (gifts.tellLike(citizen, player).isPresent()) {
            // One more learned.
        }
        return gifts.likes(citizen).size();
    }

    /** The week's counted gifts are forgotten: the next two count again. */
    public void resetWeek(ICitizenData citizen, UUID player) {
        gifts.resetWeek(citizen, player);
    }
}
