package me.bytefox.hearthvalley.parts;

import me.bytefox.hearthvalley.bonus.ColonyLife;
import me.bytefox.hearthvalley.calendar.CalendarBarks;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.growth.GrowingUp;
import me.bytefox.hearthvalley.mood.ColonyWatch;
import me.bytefox.hearthvalley.mood.MoodBarks;
import me.bytefox.hearthvalley.talk.TalkMenu;
import me.bytefox.hearthvalley.voice.Barks;
import me.bytefox.hearthvalley.voice.LineBook;

/** Talks with colonists and their words in passing, and what the mod looks after in the colony to have something to say. */
public final class TalkPart {
    public final GrowingUp growing;
    public final TalkMenu talk;
    public final ColonyWatch watch;
    /** What a word in passing is about, the calendar's part first, then the colony's mood. */
    public final CalendarBarks inPassing;
    public final Barks barks;
    /** Colony life in the work. */
    public final ColonyLife life;

    TalkPart(Outside outside, ModEvents events, FriendshipPart people, VoicePart voices, VillagePart village, CalendarPart feasts) {
        growing = new GrowingUp(people.friendship, village.feed, events, people.afterlife, outside::today);
        talk = new TalkMenu(people.friendship, people.gifts, village.bonds, village.feed, people.personalities, outside::today,
                colony -> village.moods.leading(colony).words(), village.research, village.grief, growing);
        watch = new ColonyWatch(village.moods, outside::moodTick, village.grief::mourners, village.feed);
        inPassing = new CalendarBarks(feasts.calendar, feasts.birthdays,
                new MoodBarks(village.moods, LineBook.bundled(), village.grief::grieving)::occasion);
        barks = new Barks(voices.speech, people.friendship, outside::barks, outside.tables()::catchphrases, inPassing::occasion);
        life = new ColonyLife(village.cohesion, village.research, people.friendship, outside::life);
    }
}
