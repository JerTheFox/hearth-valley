package me.bytefox.hearthvalley.parts;

import java.util.List;

import me.bytefox.hearthvalley.book.BookNews;
import me.bytefox.hearthvalley.book.BookPeople;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.book.OpenBooks;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.letters.LetterPresents;
import me.bytefox.hearthvalley.letters.Letters;
import me.bytefox.hearthvalley.village.VillageReport;

/** The mayor's book and the letters in it. */
public final class BookPart {
    public final VillageReport village;
    /** What a player hasn't looked at yet in their book. */
    public final BookNews news;
    /** Letters from close friends, waiting in the mayor's book. */
    public final Letters letters;
    public final MayorBook book;
    public final OpenBooks open = new OpenBooks();

    BookPart(Outside outside, ModEvents events, FriendshipPart people, VoicePart voices, VillagePart colony, CalendarPart feasts, TalkPart talks) {
        village = new VillageReport(colony.cohesion, colony.loneliness, colony.bonds, colony.feed, people.friendship, colony.moods, talks.life,
                outside::today, feasts.calendar::date);
        news = new BookNews(events, people.afterlife);
        letters = new Letters(feasts.calendar, people.friendship, people.gifts, voices.voice,
                new LetterPresents(outside.tables()::calendar, outside.presents(), citizen -> people.personalities.archetype(citizen).id(),
                        outside::registries), events, people.afterlife, outside::players);
        book = new MayorBook(people.friendship, people.gifts, village::report, news,
                new BookPeople(colony.bonds, colony.loneliness::isLonely, colony.grief::grieving), outside::today);
    }
}
