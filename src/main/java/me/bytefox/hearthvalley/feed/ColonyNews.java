package me.bytefox.hearthvalley.feed;

import java.util.List;
import java.util.Set;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.colony.ColonyKey;

/**
 * What MineColonies tells of a colony, as its feed keeps it: every death on its own; children born, newcomers and
 * buildings of one day in one entry with how many; a raid's beginning and end once a day. A building goes by its
 * translation key, for each player to read in their own language. Server thread only.
 */
public final class ColonyNews {
    private static final Set<String> KINDS = Set.of("death", "birth", "newcomer", "building_built", "building_upgraded", "raid", "raid_over");

    private final Feed feed;

    public ColonyNews(Feed feed) {
        this.feed = feed;
    }

    /** Whether news of this kind is one of these: colonists have no lines for them and speak of the village's mood instead. */
    public static boolean tells(String kind) {
        return KINDS.contains(Feed.one(kind));
    }

    public void died(IColony colony, String name) {
        feed.add(ColonyKey.of(colony), "death", List.of(), List.of(name));
    }

    public void born(IColony colony, String name) {
        List<ICitizenData> child = colony.getCitizenManager().getCitizens().stream().filter(citizen -> citizen.getName().equals(name)).limit(1).toList();
        feed.count(ColonyKey.of(colony), "birth", child, name);
    }

    public void arrived(ICitizenData citizen) {
        feed.count(ColonyKey.of(citizen.getColony()), "newcomer", List.of(citizen), citizen.getName());
    }

    /** @param kind {@code building_built} or {@code building_upgraded} */
    public void finished(IColony colony, String kind, String building) {
        feed.count(ColonyKey.of(colony), kind, List.of(), building);
    }

    /** @param kind {@code raid} or {@code raid_over} */
    public void raid(IColony colony, String kind) {
        feed.renew(ColonyKey.of(colony), kind);
    }
}
