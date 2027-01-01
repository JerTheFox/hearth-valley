package me.bytefox.hearthvalley.book;

import java.util.Comparator;
import java.util.IntSummaryStatistics;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.chronicle.Entry;
import me.bytefox.hearthvalley.chronicle.Kind;
import me.bytefox.hearthvalley.chronicle.Person;
import me.bytefox.hearthvalley.chronicle.VillageChronicle;
import me.bytefox.hearthvalley.chronicle.VillageChronicle.Numbers;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;

/**
 * The chronicle as the mayor's book shows it, a page at a time as the player turns to it: a year of the village, those who
 * have died, the past of one colonist. For whoever has a place in the colony; what is between a colonist and one mayor is
 * in that mayor's pages alone. Names in the texts carry the number their past is asked for by. Server thread only.
 */
public final class ChroniclePages {
    /** What the book asks for, with a number. */
    public enum Ask {
        /** A year of the village, 0 for the one it is. */
        YEAR,
        /** Those who have died; no number. */
        FORMER,
        /** The past of the colonist with this number in the chronicle. */
        PAST,
        /** The player has read how this season ended, counted from the first spring: nothing to answer. */
        SEEN
    }

    /** An answer to one of them. */
    public sealed interface Page permits Year, Former, Past {
    }

    /**
     * A year of the village.
     *
     * @param first      the first year there is anything of
     * @param last       the last one: later than the one it is if the calendar went back, as with longer seasons
     * @param today      null before the calendar begins, and then there are no seasons
     * @param begins     when the chronicle was begun in a village older than it, null in one it was there from the start
     * @param chronicler who writes it now, null for nobody
     */
    public record Year(int year, int first, int last, MayorBook.Date today, MayorBook.Date begins, Name chronicler, List<Season> seasons) implements Page {
    }

    /** Somebody by their number in the chronicle. */
    public record Name(int number, String name) {
    }

    /** Where a season stands: before the chronicle, over, going on, or ahead; one passed over, with shorter seasons, is never more than that. */
    public enum State {
        BEFORE, OVER, NOW, AHEAD
    }

    /**
     * @param residents how many lived there as it ended, or live there now; -1 if nobody knows
     * @param lines     what there is room for, oldest first
     * @param left      how many more there were
     * @param end       the chronicler's last word on it, then what they remember of the year before; empty without. Of one lived
     *                  through again, of each time
     */
    public record Season(State state, Numbers numbers, int residents, List<Line> lines, int left, List<Component> end) {
    }

    /**
     * @param personal between this colonist and the reader: nobody else has the line
     * @param fact     what happened, in the book's own words
     * @param words    the chronicler's; empty if they have none, or the village's chronicle had no room for it
     */
    public record Line(MayorBook.Date date, Kind kind, boolean personal, Component fact, List<Component> words) {
        /**
         * Whether the words leave out a name only the fact has: the chronicler's own, in what they write of themselves and
         * in how they took the chronicle up. Once somebody else writes, nobody could tell whose words they were.
         */
        public boolean unnamed() {
            return !words.isEmpty() && (kind == Kind.HANDED || kind == Kind.SUCCESSOR
                    || words.stream().anyMatch(one -> one.getContents() instanceof TranslatableContents said && said.getKey().contains(".self.")));
        }
    }

    /** Those who have died, the last first. */
    public record Former(List<Departed> all) implements Page {
    }

    /**
     * @param job  the translation key of what they did, "" for nothing
     * @param died null if nobody knows the day
     */
    public record Departed(int number, String name, String job, MayorBook.Date died) {
    }

    /**
     * What happened to one colonist, oldest first.
     *
     * @param job  the translation key of a dead one's last job; "" for none and for the living
     * @param born the dead one's birthday, whose year means nothing; null for the living, and if nobody knows it
     * @param died null for the living, and if nobody knows the day
     */
    public record Past(int number, String name, boolean dead, String job, MayorBook.Date born, MayorBook.Date died, List<Line> lines) implements Page {
    }

    private final VillageChronicle chronicle;
    private final BookNews news;

    public ChroniclePages(VillageChronicle chronicle, BookNews news) {
        this.chronicle = chronicle;
        this.news = news;
    }

    /** The page the player asked for; null if there is none, or not for them. {@code colony} is null for one that is gone. */
    public Page page(IColony colony, ServerPlayer player, Ask what, int number) {
        if (colony == null || Colonies.role(player, colony) == Colonies.Role.OTHER) {
            return null;
        }
        ColonyKey key = ColonyKey.of(colony);
        return switch (what) {
            case YEAR -> year(key, number);
            case FORMER -> new Former(chronicle.dead(key).stream()
                    .map(one -> new Departed(one.number(), one.name(), one.job(), died(one))).toList());
            case PAST -> chronicle.person(key, number).filter(person -> !person.nameOnly()).map(person -> past(key, person, player.getUUID())).orElse(null);
            case SEEN -> {
                // Never more than there is: the next one would have no star.
                List<Entry> ended = chronicle.ended(key);
                ended.stream().filter(one -> one.date().seasons() == number).findFirst()
                        .or(() -> ended.stream().filter(one -> one.date().seasons() < number).findFirst())
                        .ifPresent(one -> news.read(key, player.getUUID(), one.day()));
                yield null;
            }
        };
    }

    /** The last season whose end the player hasn't read of, counted from the first spring; -1 for none. */
    public int unread(IColony colony, UUID player) {
        ColonyKey key = ColonyKey.of(colony);
        return chronicle.ended(key).stream().findFirst().filter(one -> one.day() > news.read(key, player)).map(one -> one.date().seasons()).orElse(-1);
    }

    /** A year of the village, 0 for the one it is; null if there is none. */
    public Year year(ColonyKey colony, int asked) {
        CalendarDate today = chronicle.date(colony).orElse(null);
        Name chronicler = chronicle.chronicler(colony).map(one -> new Name(one.number(), one.name())).orElse(null);
        if (today == null) {
            return new Year(1, 1, 1, null, null, chronicler, List.of());
        }
        int year = asked == 0 ? today.year() : asked;
        IntSummaryStatistics years = chronicle.years(colony);
        // The chronicle may have begun in a later year than it is now.
        int first = Math.min(years.getMin(), today.year());
        int last = Math.max(years.getMax(), today.year());
        if (year < first || year > last) {
            return null;
        }
        MayorBook.Date begins = chronicle.begins(colony).filter(java.util.Map.Entry::getValue).map(begun -> date(begun.getKey())).orElse(null);
        return new Year(year, first, last, date(today), begins, chronicler,
                IntStream.range(0, 4).mapToObj(season -> season(colony, year, season, today)).toList());
    }

    private Season season(ColonyKey colony, int year, int season, CalendarDate today) {
        VillageChronicle.Season told = chronicle.season(colony, year, season);
        int at = (year - 1) * 4 + season;
        int now = today.seasons();
        int since = chronicle.begins(colony).map(begun -> begun.getKey().seasons()).orElse(0);
        State state = at == now ? State.NOW : at < since && told.entries().isEmpty() && told.ends().isEmpty() ? State.BEFORE
                : told.lived() ? State.OVER : State.AHEAD;
        return new Season(state, told.numbers(), state == State.AHEAD ? -1 : chronicle.residents(colony, told.last()).orElse(-1),
                told.entries().stream().map(entry -> new Line(date(entry.date()), entry.kind(), false,
                        ChronicleFacts.ofVillage(entry, number -> name(colony, number)), chronicle.text(colony, entry, ChronicleFacts::name))).toList(),
                told.left(), told.ends().stream().flatMap(end -> chronicle.text(colony, end, ChronicleFacts::name).stream()).toList());
    }

    /** @param reader the player who sees what is between them and this colonist; null for nobody */
    public Past past(ColonyKey colony, Person person, UUID reader) {
        return new Past(person.number(), person.name(), person.dead(), person.job(), person.birthday().map(ChroniclePages::date).orElse(null), died(person),
                chronicle.past(colony, person.number(), reader).stream().sorted(Comparator.comparingInt(past -> past.entry().day())).map(past -> {
                    Entry entry = past.entry();
                    return new Line(date(entry.date()), entry.kind(), entry.kind().personal(),
                            ChronicleFacts.ofPerson(entry, person.number(), number -> name(colony, number)),
                            past.village() ? chronicle.text(colony, entry, ChronicleFacts::name) : List.of());
                }).toList());
    }

    /** The day they died; null for the living, and if nobody knows it. */
    private MayorBook.Date died(Person person) {
        return person.dead() && person.dayKnown() ? date(person.death()) : null;
    }

    private Component name(ColonyKey colony, int number) {
        return chronicle.person(colony, number).map(ChronicleFacts::name).orElseThrow();
    }

    private static MayorBook.Date date(CalendarDate date) {
        return new MayorBook.Date(date.season(), date.dayOfSeason(), date.year());
    }
}
