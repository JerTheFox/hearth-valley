package me.bytefox.hearthvalley.parts;

import me.bytefox.hearthvalley.advancements.Achievements;
import me.bytefox.hearthvalley.advancements.PastDeeds;
import me.bytefox.hearthvalley.calendar.HolidayDeeds;
import me.bytefox.hearthvalley.events.ModEvents;

/** The mod's advancements: who gets them, and for what. */
public final class AdvancementPart {
    public final Achievements achievements;

    AdvancementPart(Outside outside, ModEvents events, FriendshipPart people, VillagePart village, CalendarPart feasts, BookPart books, CarePart care) {
        PastDeeds past = new PastDeeds(care.handover, people.friendship, people.gifts, books.letters, feasts.birthdays,
                new HolidayDeeds(feasts.calendar), village.feed);
        achievements = new Achievements(outside::awards, outside::players, past::of, colony -> village.cohesion.score(colony).value(),
                people.friendship::atLeast, events);
    }
}
