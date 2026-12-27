package me.bytefox.hearthvalley.parts;

import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.afterlife.Afterlife;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.friendship.Occasions;
import me.bytefox.hearthvalley.friendship.Presence;
import me.bytefox.hearthvalley.gifts.GiftService;
import me.bytefox.hearthvalley.personality.PersonalityService;

/** Colonists and the player: characters, friendship, gifts, what to thank for. */
public final class FriendshipPart {
    public final Afterlife afterlife;
    public final PersonalityService personalities;
    /** Who has been in the game today: days a player or a colony's mayors weren't don't count against them. */
    public final Presence presence = new Presence();
    public final FriendshipService friendship;
    /** What players can thank colonists for. */
    public final Occasions occasions;
    public final GiftService gifts;

    FriendshipPart(Outside outside, ModEvents events) {
        Tables tables = outside.tables();
        afterlife = new Afterlife(events);
        personalities = new PersonalityService(tables::archetypes, Dice.random(), events, afterlife);
        friendship = new FriendshipService(tables::friendship, outside::today, events, afterlife, presence::present);
        occasions = new Occasions(tables::friendship, outside::today, events, afterlife);
        gifts = new GiftService(tables::tastes, outside::today, personalities, friendship, events, afterlife);
    }
}
