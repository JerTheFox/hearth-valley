package me.bytefox.hearthvalley.parts;

import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.bonds.Drift;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.feed.Feed;
import me.bytefox.hearthvalley.grief.Grief;
import me.bytefox.hearthvalley.mood.ColonyMoods;
import me.bytefox.hearthvalley.research.Research;
import me.bytefox.hearthvalley.village.Cohesion;
import me.bytefox.hearthvalley.village.Loneliness;
import me.bytefox.hearthvalley.village.MayorTalks;

/** The colony's own life: colonists among themselves, its mood, grief and news. */
public final class VillagePart {
    public final Feed feed;
    /** How far each colony has researched the mod's branch of MineColonies' research tree. */
    public final Research research = new Research();
    public final ColonistBonds bonds;
    public final Loneliness loneliness;
    /** The mayors' talks with each colony's people over the last weeks. */
    public final MayorTalks mayorTalks;
    public final Cohesion cohesion;
    public final ColonyMoods moods;
    public final Grief grief;

    VillagePart(Outside outside, ModEvents events, FriendshipPart people) {
        Tables tables = outside.tables();
        feed = new Feed(outside::today, events);
        bonds = new ColonistBonds(people.personalities, feed, events, people.afterlife, Drift::chemistry, research);
        loneliness = new Loneliness(people.friendship, bonds, feed, outside::today, events, people.afterlife);
        mayorTalks = new MayorTalks(tables::cohesion);
        cohesion = new Cohesion(tables::cohesion, bonds, people.friendship, loneliness, outside::today, people.presence, mayorTalks);
        moods = new ColonyMoods(tables::moods, outside::moodTick, events);
        grief = new Grief(bonds, events, people.afterlife, outside::today);
    }
}
