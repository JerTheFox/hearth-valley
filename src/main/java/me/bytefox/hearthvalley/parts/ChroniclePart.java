package me.bytefox.hearthvalley.parts;

import java.util.List;
import java.util.Objects;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.api.event.RequestDone;
import me.bytefox.hearthvalley.book.BookNews;
import me.bytefox.hearthvalley.book.ChroniclePages;
import me.bytefox.hearthvalley.book.Chroniclers;
import me.bytefox.hearthvalley.calendar.CalendarData;
import me.bytefox.hearthvalley.calendar.ColonyCalendar;
import me.bytefox.hearthvalley.chronicle.ChronicleData;
import me.bytefox.hearthvalley.chronicle.Happenings;
import me.bytefox.hearthvalley.chronicle.VillageChronicle;
import me.bytefox.hearthvalley.data.DataVersions;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.personality.Archetype;
import me.bytefox.hearthvalley.requests.Errand;
import me.bytefox.hearthvalley.requests.Request;
import me.bytefox.hearthvalley.voice.LineBook;
import me.bytefox.hearthvalley.voice.Voice;

/** What each village keeps of its past, and of everyone who lived there. */
public final class ChroniclePart {
    public final VillageChronicle chronicle;
    /** It as the mayor's book shows it. */
    public final ChroniclePages pages;
    private final ColonyCalendar calendar;
    private final BookNews news;
    /** Whom it could be handed to. */
    public final Chroniclers chroniclers;

    ChroniclePart(ModEvents events, FriendshipPart people, VillagePart village, TalkPart talks, CalendarPart feasts, BookPart books, RequestPart requests) {
        LineBook lines = LineBook.bundled();
        calendar = feasts.calendar;
        news = books.news;
        chronicle = new VillageChronicle(feasts.calendar, citizen -> voice(people.personalities.archetype(citizen), citizen, lines),
                village.loneliness::since, lines, events, people.afterlife);
        talks.watch.births((colony, name) -> {
            people.afterlife.born(colony, name);
            chronicle.born(colony, name);
        });
        pages = new ChroniclePages(chronicle, books.news);
        chroniclers = new Chroniclers(chronicle, citizen -> people.personalities.archetype(citizen).id());
        books.book.numbers(chronicle::numbers);
        new Happenings(chronicle, done -> sides(done, requests), events, feasts.activities.remembrance());
    }

    /**
     * With the calendar left unread the chronicle isn't touched either: an old village's past would be taken for unknown, once and for all.
     * With a calendar that couldn't be read and was begun anew, a chronicle there isn't yet waits in the same way for the next start,
     * as the old calendar may be put back; one already begun has its past and goes on. So does one that doesn't know how long its
     * seasons were, while calendar.json can't be read: the mod's guess would put what is written on pages it was never on.
     */
    public void attach(ChronicleData file) {
        boolean waits = DataVersions.unread(CalendarData.NAME) || DataVersions.lost(CalendarData.NAME) && !file.begun()
                || !calendar.table().known() && !file.knowsLength();
        chronicle.attach(waits ? new ChronicleData() : file);
        if (!waits) {
            news.seasonDays(calendar.table().known() ? calendar.table().seasonDays() : file.seasonDays());
        }
    }

    /** A character of the server's own has no words for the chronicle: they write as the one that stands for its family. */
    private static String voice(Archetype character, ICitizenData citizen, LineBook lines) {
        return lines.speaker("chronicle.sample", Voice.of(citizen, character)).orElse(character.id());
    }

    private static List<ICitizenData> sides(RequestDone done, RequestPart requests) {
        Request request = requests.requests.get(done.request());
        return request == null ? List.of() : requests.requests.errand(request).people(request).stream()
                .map(side -> done.citizen().getColony().getCitizenManager().getCivilian(side.getInt(Errand.CITIZEN)))
                .filter(Objects::nonNull).toList();
    }
}
