package me.bytefox.hearthvalley.api.event;

import me.bytefox.hearthvalley.api.FeedEntry;

/**
 * Something went into a colony's feed. When a player reaches the same level of friendship with several colonists on
 * one day, they share one entry: the first posts this event, the rest join it silently, and {@link FriendshipLevelReached}
 * tells of each. So do the children born, the newcomers and the buildings of one day. A second raid of a day posts again:
 * its entry, {@code raid.many} with how many there were, takes the first one's place.
 */
public record FeedEntryAdded(FeedEntry entry) {
}
