package me.bytefox.hearthvalley.api;

import java.util.List;

import me.bytefox.hearthvalley.colony.ColonyKey;

/**
 * One thing that happened to a colony's people, in its feed: what ({@code kind}, as "milestone.friend" or
 * "bond.quarrel"), on which game day, who (colonists' ids while they live) and the names to tell it with, kept as they
 * were then.
 *
 * @param colony the colony with its dimension: MineColonies numbers the colonies of each dimension on their own
 * @param names the colonists' names first, then any others (a player's, a dead colonist's); for "building_built" and
 *              "building_upgraded" the building's translation key; for "birth.many", "newcomer.many", "building_built.many"
 *              and "building_upgraded.many" only how many there were that day
 */
public record FeedEntry(String kind, long day, ColonyKey colony, List<Integer> citizens, List<String> names) {
    public FeedEntry {
        citizens = List.copyOf(citizens);
        names = List.copyOf(names);
    }
}
