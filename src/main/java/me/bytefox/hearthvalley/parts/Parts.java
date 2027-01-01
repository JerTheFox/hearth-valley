package me.bytefox.hearthvalley.parts;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.api.event.ColonyDeleted;
import me.bytefox.hearthvalley.bonds.BondsData;
import me.bytefox.hearthvalley.book.BookNewsData;
import me.bytefox.hearthvalley.book.BookRequests;
import me.bytefox.hearthvalley.book.HandoverData;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.CalendarData;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.care.CareData;
import me.bytefox.hearthvalley.chronicle.ChronicleData;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.feed.FeedData;
import me.bytefox.hearthvalley.friendship.OccasionData;
import me.bytefox.hearthvalley.gifts.GiftData;
import me.bytefox.hearthvalley.grief.GriefData;
import me.bytefox.hearthvalley.growth.GrowthData;
import me.bytefox.hearthvalley.letters.LetterData;
import me.bytefox.hearthvalley.memory.HelpMemoryData;
import me.bytefox.hearthvalley.needs.NeedsData;
import me.bytefox.hearthvalley.personality.PersonalityData;
import me.bytefox.hearthvalley.recollection.RecollectionData;
import me.bytefox.hearthvalley.requests.RequestData;
import me.bytefox.hearthvalley.talk.TalkData;
import me.bytefox.hearthvalley.village.VillageData;
import me.bytefox.hearthvalley.voice.Reactions;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * All of the mod's parts, made and joined: in the game and on the tests' stage by this same code, over their own
 * {@link Outside}. A new system goes into the part it belongs to, or makes one of its own here, and is joined to the
 * others in {@link #join}.
 *
 * <p>The order matters: a part takes those before it, and whoever is made first hears an event first.</p>
 */
public final class Parts {
    /** Where the parts' saved data comes from. */
    @FunctionalInterface
    public interface Files {
        <T extends SavedData> T open(SavedData.Factory<T> factory, String name);
    }

    public final FriendshipPart people;
    public final VoicePart voices;
    public final VillagePart village;
    public final CalendarPart feasts;
    public final TalkPart talks;
    public final BookPart books;
    public final CarePart care;
    public final RequestPart requests;
    public final ChroniclePart chronicles;
    public final RecollectionPart past;
    public final AdvancementPart advancements;
    private final Outside outside;

    public Parts(Outside outside, ModEvents events) {
        this.outside = outside;
        people = new FriendshipPart(outside, events);
        voices = new VoicePart(outside, events, people);
        village = new VillagePart(outside, events, people);
        feasts = new CalendarPart(outside, events, people, voices, village);
        talks = new TalkPart(outside, events, people, voices, village, feasts);
        books = new BookPart(outside, events, people, voices, village, feasts, talks);
        care = new CarePart(outside, events, people, voices, village, feasts);
        requests = new RequestPart(outside, events, people, village);
        chronicles = new ChroniclePart(events, people, village, talks, feasts, books, requests);
        past = new RecollectionPart(outside, events, people, village, feasts, requests, chronicles);
        advancements = new AdvancementPart(outside, events, people, village, feasts, books, care);
        join(events);
    }

    /** What the parts need of those made after them. */
    private void join(ModEvents events) {
        // Birthdays and holidays make some gifts and talks special.
        people.gifts.occasions(feasts.birthdays::today, feasts.holidays, () -> outside.tables().calendar().birthdayGift());
        feasts.holidays.on(outside::holidaysOn);
        feasts.customs.on(outside::holidaysOn);
        feasts.calendar.festive(outside::holidaysOn);
        feasts.honors.on(outside::holidaysOn);
        feasts.activities.titles(talks.life);
        talks.barks.hush(feasts.activities.remembrance()::hushed);
        feasts.morning.on(outside::holidaysOn);
        books.letters.on(outside::lettersOn);
        talks.talk.calendar(feasts.talk);
        talks.talk.grudge(village.cohesion::grudge);
        talks.talk.occasions(people.occasions);
        talks.talk.remember(events, people.afterlife);
        talks.talk.help(requests.memory::recall);
        talks.talk.past(past::inTalk);
        talks.barks.past(past::inPassing);
        talks.watch.occasions(people.occasions::happened);
        books.letters.lately(people.occasions::lately);
        feasts.activities.exchange().post(books.letters::back);
        village.loneliness.birthdays(feasts.birthdays::today);
        village.mayorTalks.listen(events);
        village.cohesion.requests(colony -> requests.requests.lately(ColonyKey.of(colony)));
        // Each on its own, so one that fails doesn't keep the others from forgetting.
        List.<Consumer<ColonyKey>>of(village.loneliness::forget, village.moods::forget, talks.watch::forget, talks.life::forget)
                .forEach(forget -> events.on(ColonyDeleted.class, deleted -> forget.accept(deleted.colony())));
        books.book.calendar(feasts.pages::page, feasts.pages::birthday, feasts.pages::birthdayToday,
                (player, colonies) -> books.letters.inBook(player, colonies).stream()
                        .map(l -> new MayorBook.Letter(l.id(), l.author(), l.key(), l.holiday(), books.letters.brief(l), l.read(), l.taken(),
                                letterDate(l.calendarDay()), l.colony().id())).toList());
        books.book.praise((citizen, player) -> people.occasions.reason(citizen, player).orElse(""));
        books.book.characters(citizen -> people.personalities.archetype(citizen).id());
        books.book.requests(new BookRequests(requests.requests, requests.rewards, outside.tables()::requests, outside::today)::board);
        books.book.chronicle(chronicles.pages::unread);
        books.village.needed(care.needs::page);
        care.care.follow(people.afterlife);
        Reactions.register(events, voices.speech);
    }

    /** The calendar day a letter was written on, as the book shows it. */
    private MayorBook.Date letterDate(int calendarDay) {
        CalendarDate date = feasts.date(calendarDay);
        return new MayorBook.Date(date.season(), date.dayOfSeason(), date.year());
    }

    /** The world is there: every part gets what is saved of it. Graves, the day count and friendships come with their own hooks. */
    public void attach(Files files) {
        village.bonds.attach(files.open(BondsData.factory(), BondsData.NAME));
        VillageData shared = files.open(VillageData.factory(), VillageData.NAME);
        books.village.attach(shared);
        village.loneliness.attach(shared);
        village.mayorTalks.attach(shared);
        feasts.calendar.attach(files.open(CalendarData.factory(), CalendarData.NAME));
        care.needs.attach(files.open(NeedsData.factory(), NeedsData.NAME));
        books.letters.attach(files.open(LetterData.factory(), LetterData.NAME));
        talks.growing.attach(files.open(GrowthData.factory(), GrowthData.NAME));
        people.occasions.attach(files.open(OccasionData.factory(), OccasionData.NAME));
        talks.talk.attach(files.open(TalkData.factory(), TalkData.NAME));
        village.grief.attach(files.open(GriefData.factory(), GriefData.NAME));
        village.feed.attach(files.open(FeedData.factory(), FeedData.NAME));
        books.news.attach(files.open(BookNewsData.factory(), BookNewsData.NAME));
        care.handover.attach(files.open(HandoverData.factory(), HandoverData.NAME));
        people.personalities.attach(files.open(PersonalityData.factory(), PersonalityData.NAME));
        people.gifts.attach(files.open(GiftData.factory(), GiftData.NAME));
        CareData cared = files.open(CareData.factory(), CareData.NAME);
        care.care.attach(cared);
        care.cheer.attach(cared);
        requests.requests.attach(files.open(RequestData.factory(), RequestData.NAME));
        requests.memory.attach(files.open(HelpMemoryData.factory(), HelpMemoryData.NAME));
        chronicles.attach(files.open(ChronicleData.factory(), ChronicleData.NAME));
        past.recollections.attach(files.open(RecollectionData.factory(), RecollectionData.NAME));
        requests.days.begin();
    }

    /** What a new game day does after friendships cool, in order, by what the log calls it. */
    public Map<String, Runnable> newDay() {
        Predicate<IColony> played = colony -> Colonies.mayors(colony).stream().anyMatch(people.presence::present);
        Map<String, Runnable> parts = new LinkedHashMap<>();
        parts.put("The feed's new day", village.feed::newDay);
        parts.put("The colonists' bonds", () -> village.bonds.newDay(played));
        parts.put("Loneliness", village.loneliness::newDay);
        parts.put("The mayors' talks", () -> village.mayorTalks.newDay(played));
        parts.put("What to thank for", () -> people.occasions.newDay(played));
        parts.put("The colonies' cohesion", books.village::newDay);
        parts.put("Grief", village.grief::newDay);
        parts.put("Who needs the mayor", care.needs::newDay);
        parts.put("Requests", requests.days::newDay);
        parts.put("What help is remembered", requests.memory::newDay);
        parts.put("What is new in the books", () -> books.news.newDay(people.presence::present));
        return parts;
    }

    /** The server stopped: what isn't saved is let go. */
    public void clear() {
        voices.pacer.clear();
        talks.barks.clear();
        voices.speech.clear();
        village.moods.clear();
        talks.watch.clear();
        talks.life.clear();
        talks.growing.clear();
        village.loneliness.clear();
        people.presence.clear();
        care.care.clear();
        care.cheer.clear();
        feasts.celebrations.clear();
        feasts.activities.visits().clear();
        feasts.activities.exchange().clear();
        village.research.clear();
        books.open.clear();
        advancements.achievements.clear();
    }
}
