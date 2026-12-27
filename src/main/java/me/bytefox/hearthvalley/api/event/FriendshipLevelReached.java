package me.bytefox.hearthvalley.api.event;

import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;

/** A colonist reached a warm friendship level with a player for the first time: an occasion, said once. */
public record FriendshipLevelReached(ICitizenData citizen, UUID player, String level) {
}
