package me.bytefox.hearthvalley.parts;

import me.bytefox.hearthvalley.book.Handover;
import me.bytefox.hearthvalley.care.Care;
import me.bytefox.hearthvalley.care.FriendCheer;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.needs.Needs;
import me.bytefox.hearthvalley.needs.facts.MineColoniesFacts;
import me.bytefox.hearthvalley.voice.LineBook;

/** What colonists do for the mayor, and who needs the mayor. */
public final class CarePart {
    public final Care care;
    /** What close friends give just because, after a talk. */
    public final FriendCheer cheer;
    public final Handover handover;
    /** Who in the colony needs the mayor, for the book's Village page. */
    public final Needs needs;

    CarePart(Outside outside, ModEvents events, FriendshipPart people, VoicePart voices, VillagePart village, CalendarPart feasts) {
        Tables tables = outside.tables();
        Care.Hands hands = outside.hands();
        care = new Care(tables::care, people.friendship, village.feed, voices.speech, events, outside::careOn, outside::gameTime,
                outside::nearby, hands);
        cheer = new FriendCheer(tables::care, people.friendship, voices.speech, events, outside::careOn, outside::today, hands);
        handover = new Handover(voices.speech, outside::handBook, events);
        needs = new Needs(tables::needs, LineBook.bundled(), people.personalities, people.friendship, village.loneliness, village.cohesion,
                village.bonds, village.grief, feasts.calendar, feasts.birthdays, MineColoniesFacts::read, outside::gameTime, outside::today, events);
    }
}
