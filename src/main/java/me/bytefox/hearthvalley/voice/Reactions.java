package me.bytefox.hearthvalley.voice;

import java.util.Locale;

import me.bytefox.hearthvalley.api.event.FriendshipLevelReached;
import me.bytefox.hearthvalley.api.event.GiftGiven;
import me.bytefox.hearthvalley.events.ModEvents;

/** Colonists answer what happens between them and a player: a gift, a new level of friendship. */
public final class Reactions {
    private Reactions() {
    }

    public static void register(ModEvents events, Speech speech) {
        // On a birthday a liked gift is thanked for as a birthday gift.
        events.on(GiftGiven.class, gift -> speech.say(gift.citizen(), gift.player(),
                gift.birthday() && (gift.taste() == me.bytefox.hearthvalley.gifts.Taste.LOVE || gift.taste() == me.bytefox.hearthvalley.gifts.Taste.LIKE)
                        ? "birthday.gift" : "gift." + gift.taste().name().toLowerCase(Locale.ROOT)));
        events.on(me.bytefox.hearthvalley.api.event.GiftMissed.class, missed -> speech.say(missed.citizen(), missed.player(), "gift.miss"));
        events.on(FriendshipLevelReached.class, reached -> speech.say(reached.citizen(), reached.player(), "milestone." + reached.level()));
    }
}
