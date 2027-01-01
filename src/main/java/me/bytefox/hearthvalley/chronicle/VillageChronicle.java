package me.bytefox.hearthvalley.chronicle;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.IntSummaryStatistics;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;
import java.util.function.ToLongFunction;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenAddedModEvent.CitizenAddedSource;
import com.minecolonies.api.util.Tuple;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.afterlife.Afterlife;
import me.bytefox.hearthvalley.api.event.CalendarDayStarted;
import me.bytefox.hearthvalley.api.event.ChroniclerChanged;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.ColonistDied;
import me.bytefox.hearthvalley.api.event.ColonistGrewUp;
import me.bytefox.hearthvalley.api.event.ColonyDeleted;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.calendar.ColonyCalendar;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.Guarded;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.voice.LineBook;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.server.level.ServerPlayer;

/**
 * The history of each village and of everyone who lives or lived in it. What happens is written down once, by the
 * colony's calendar, and never changes or grows old. It is read by the season, where a village has room for
 * {@link #ROOM} entries besides deaths, returns and new chroniclers, or by the colonist, where a mayor sees what is
 * between them and that colonist and nobody else does. What the mod itself makes happen comes from {@link Happenings}.
 * Server thread only.
 */
public final class VillageChronicle {
    /** How often the colonies are looked at, in server ticks: five seconds. */
    public static final int CHECK_TICKS = 100;
    /** Entries a season of the village has room for. */
    public static final int ROOM = 6;
    /** So many colonists for the first time are worth an entry. */
    static final List<Integer> MILESTONES = List.of(25, 50, 100);
    /** How many ways a chronicler has to remember what was a year ago. */
    private static final int AGO_VARIANTS = 2;
    /** How often the chronicler does, if there is anything: about every other season. */
    private static final double AGO_CHANCE = 0.5;
    /** Calendar days in which those who fall in a raid are still told of together: one begins in the evening and may last the night. */
    private static final int RAID_DAYS = 2;

    /** What a season came to. */
    public record Numbers(int arrived, int born, int grownUp, int died, int returned) {
    }

    /**
     * A season as the village's chronicle has it.
     *
     * @param entries what there is room for, oldest first
     * @param left    how many more there were
     * @param ends    how it ended, oldest first: once, or none while it goes on or if nobody was there to see it end; more than
     *                once if the calendar came back to it, as it does when its seasons are made longer
     * @param last    the last of its days, {@link Integer#MAX_VALUE} while it goes on
     * @param lived   whether the village lived through any of it, as far as the chronicle knows
     * @param whole   whether the chronicle was there from its first day, so that the numbers are all of it
     */
    public record Season(int year, int season, Numbers numbers, List<Entry> entries, int left, List<Entry> ends, int last, boolean lived, boolean whole) {
        /** How it ended last, null for not yet. */
        public Entry end() {
            return ends.isEmpty() ? null : ends.getLast();
        }
    }

    /** One line of a colonist's past. {@code village}: the village's chronicle has it too, with the chronicler's words. */
    public record Past(Entry entry, boolean village) {
    }

    private final ColonyCalendar calendar;
    private final Function<ICitizenData, String> voices;
    private final ToLongFunction<ICitizenData> since;
    private final LineBook lines;
    private final ModEvents events;
    private final Afterlife afterlife;
    private final Guarded guarded = new Guarded("The chronicle");
    private ChronicleData data = new ChronicleData();
    /** The colonies looked at since the file was opened: until then the mod may have been away for years. */
    private final Set<ColonyKey> met = new HashSet<>();

    /** Who a raider has just struck down, and in which raid. */
    private record Struck(String citizen, int raid) {
    }

    private Struck struck;

    /** What came of handing the chronicle to somebody. */
    public enum Handed {
        DONE,
        /** They write it already. */
        ALREADY,
        /** Only the owner and the officers may. */
        NOT_ALLOWED,
        CHILD,
        /** They don't live in this colony, or no longer do. */
        NOT_HERE
    }

    /**
     * @param voices the character a colonist writes as
     * @param since  the day a colonist was first seen in the colony, for those who were there before the chronicle
     */
    public VillageChronicle(ColonyCalendar calendar, Function<ICitizenData, String> voices, ToLongFunction<ICitizenData> since, LineBook lines,
                            ModEvents events, Afterlife afterlife) {
        this.calendar = calendar;
        this.voices = voices;
        this.since = since;
        this.lines = lines;
        this.events = events;
        this.afterlife = afterlife;
        events.on(CalendarDayStarted.class, started -> newDay(started.colony(), started.date()));
        events.on(ColonistDied.class, died -> died(died.citizen(), died.job()));
        events.on(CitizenCameBack.class, this::cameBack);
        events.on(ColonistGrewUp.class, grown -> grew(grown.citizen().getColony(), person(grown.citizen())));
        events.on(ColonyDeleted.class, deleted -> {
            met.remove(deleted.colony());
            if (data.books.remove(deleted.colony()) != null) {
                data.setDirty();
            }
        });
        afterlife.onPark(this::park);
        afterlife.onForget(this::forget);
    }

    public void attach(ChronicleData data) {
        this.data = data;
        met.clear();
        // Nothing may be read by a length that isn't there yet.
        seasonDays();
    }

    // Who is who

    /** The colony's chronicle. A colony met without one was there before it: whoever lives in it came nobody knows when. */
    private Book book(IColony colony) {
        ColonyKey key = ColonyKey.of(colony);
        Book book = data.books.get(key);
        if (met.add(key) && book != null) {
            replaced(colony, book);
        }
        if (book == null) {
            book = begin(key, true);
            book.most = reached(colony);
            // Whoever has lived here longest gets the lowest number, as those who come later get higher ones: see #eldest.
            for (ICitizenData citizen : colony.getCitizenManager().getCitizens().stream()
                    .sorted(Comparator.comparingLong(since).thenComparingInt(ICitizenData::getId)).toList()) {
                stranger(book, citizen);
            }
            restore(colony, book);
            keep(colony, book);
        } else if (book.old && !book.restored) {
            restore(colony, book);
        }
        return book;
    }

    /**
     * Since the mod was last there, somebody may have died unseen and a newcomer have got their number. A new name is taken for
     * that: one given under the mod's eyes is written down by the time the server stops.
     */
    private void replaced(IColony colony, Book book) {
        Map<String, Person> living = book.living();
        for (ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
            Person had = living.get(Citizens.key(citizen));
            if (had != null && !had.name.equals(citizen.getName())) {
                replaced(book, had, citizen);
            }
        }
    }

    /** Another one has their number, and nobody told of a death. */
    private void replaced(Book book, Person had, ICitizenData by) {
        book.left(had);
        data.setDirty();
        afterlife.replaced(had.name, by);
    }

    /** What the calendar knew of an old village, and the introduction to what comes after it; once, saved together. */
    private void restore(IColony colony, Book book) {
        book.restored = true;
        data.setDirty();
        Restoration.into(book, calendar.knownPast(ColonyKey.of(colony)), now(ColonyKey.of(colony)));
        write(colony, Kind.OLD_VILLAGE, List.of(), null, 0);
    }

    private Book begin(ColonyKey colony, boolean old) {
        Book book = new Book(old, now(colony));
        data.books.put(colony, book);
        data.setDirty();
        return book;
    }

    /** The colony's date as a day; before its calendar begins, the first one. */
    private int today(ColonyKey colony) {
        return calendar.date(colony).map(CalendarDate::day).orElse(0);
    }

    /** Today's date in the colony by the length its seasons have here, see {@link #seasonDays}; empty before its calendar begins. */
    public Optional<CalendarDate> date(ColonyKey colony) {
        return calendar.date(colony).map(date -> new CalendarDate(date.day(), seasonDays()));
    }

    private CalendarDate now(ColonyKey colony) {
        return new CalendarDate(today(colony), seasonDays());
    }

    /** The most of {@link #MILESTONES} the colony has now, 0 for none. */
    private static int reached(IColony colony) {
        int count = colony.getCitizenManager().getCitizens().size();
        return MILESTONES.stream().filter(milestone -> count >= milestone).max(Comparator.naturalOrder()).orElse(0);
    }

    /** Who the living colonist is in the chronicle, whoever had their number before. */
    public Person person(ICitizenData citizen) {
        Book book = book(citizen.getColony());
        return known(book, citizen, book.living(Citizens.key(citizen)).orElse(null));
    }

    /** @param had who had the colonist's number at the last look, null for nobody living */
    private Person known(Book book, ICitizenData citizen, Person had) {
        boolean named = had != null && had.name.equals(citizen.getName());
        // Nobody grows younger: this is a child born into the place of one MineColonies took without a death, and may have their
        // very name. Only one of whom it is written that they were a child here may be one again, after a backup of the colony.
        boolean younger = had != null && !had.child && citizen.isChild() && !(named && wasChild(book, had));
        if (named && !younger) {
            return had;
        }
        if (had != null && (younger || had.female != citizen.isFemale())) {
            replaced(book, had, citizen);
            had = null;
        }
        data.setDirty();
        if (had == null) {
            // One who was gone without a death, as after a backup of the colony, may be back.
            Person before = book.people.values().stream().filter(one -> !one.dead() && !one.nameOnly && one.citizen.isEmpty()
                    && one.name.equals(citizen.getName()) && one.female == citizen.isFemale() && (one.child || !citizen.isChild())).findFirst().orElse(null);
            if (before == null) {
                return stranger(book, citizen);
            }
            before.citizen = Citizens.key(citizen);
            return before;
        }
        had.name = citizen.getName();
        return had;
    }

    private static boolean wasChild(Book book, Person person) {
        return book.has(Kind.BORN, person.number) || book.has(Kind.BORN_FIRST, person.number) || book.has(Kind.GREW_UP, person.number);
    }

    private Person stranger(Book book, ICitizenData citizen) {
        data.setDirty();
        return book.add(citizen.getName(), citizen.isFemale(), citizen.isChild(), Citizens.key(citizen));
    }

    /** A look at every colony: who is there, who has another name or has grown up, and how many they are. */
    public void look() {
        for (IColony colony : Colonies.all()) {
            guarded.run(() -> look(colony));
        }
    }

    public void look(IColony colony) {
        Book book = book(colony);
        Map<String, Person> living = book.living();
        for (ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
            Person person = known(book, citizen, living.get(Citizens.key(citizen)));
            if (person.child && !citizen.isChild()) {
                grew(colony, person);
            }
        }
        keep(colony, book);
        for (int milestone : MILESTONES) {
            if (book.most < milestone && reached(colony) >= milestone) {
                book.most = milestone;
                List<Integer> settlers = book.entries.stream().filter(entry -> entry.kind() == Kind.FOUNDED).flatMap(entry -> entry.people().stream())
                        .filter(one -> !book.people.get(one).dead() && !book.people.get(one).citizen.isEmpty()).toList();
                write(colony, Kind.PEOPLE, settlers, null, milestone);
            }
        }
    }

    private void park(String from, String to) {
        for (Book book : data.books.values()) {
            book.dead(from).ifPresent(one -> {
                one.citizen = to;
                data.setDirty();
            });
        }
    }

    private void forget(Predicate<String> gone) {
        for (Book book : data.books.values()) {
            for (Person person : List.copyOf(book.people.values())) {
                if (person.citizen.isEmpty() || !gone.test(person.citizen)) {
                    continue;
                }
                if (person.dead()) {
                    person.citizen = "";
                } else {
                    book.left(person);
                }
                data.setDirty();
            }
        }
    }

    // Who writes

    /** Who writes the colony's chronicle now; empty while there is nobody to. */
    public Optional<Person> chronicler(ColonyKey colony) {
        return Optional.ofNullable(data.books.get(colony)).map(book -> book.people.get(book.chronicler)).filter(one -> !gone(one));
    }

    /** A mayor hands the chronicle to another colonist. */
    public Handed hand(ServerPlayer mayor, IColony colony, ICitizenData to) {
        return Colonies.role(mayor, colony).acts() ? hand(colony, to) : Handed.NOT_ALLOWED;
    }

    /** The same by their number in the chronicle, as the book has it: whoever got their number in MineColonies since isn't them. */
    public Handed hand(ServerPlayer mayor, IColony colony, int number) {
        if (!Colonies.role(mayor, colony).acts()) {
            return Handed.NOT_ALLOWED;
        }
        look(colony);
        Person person = book(colony).people.get(number);
        ICitizenData citizen = gone(person) ? null : Citizens.of(colony, person.citizen);
        return citizen == null || person(citizen) != person ? Handed.NOT_HERE : hand(colony, citizen);
    }

    /**
     * One who could write the chronicle.
     *
     * @param came the day they came to live in the village or were born there; null if nobody knows it
     */
    public record Candidate(Person person, ICitizenData citizen, CalendarDate came) {
    }

    /** The grown-ups of the colony, whoever has lived there longest first, as they would take it up themselves. */
    public List<Candidate> candidates(IColony colony) {
        look(colony);
        Book book = book(colony);
        Map<Integer, CalendarDate> came = new HashMap<>();
        BinaryOperator<CalendarDate> first = BinaryOperator.minBy(Comparator.comparingInt(CalendarDate::day));
        for (Entry entry : book.entries) {
            switch (entry.kind()) {
                case FOUNDED -> entry.people().forEach(one -> came.merge(one, entry.date(), first));
                case ARRIVED, BORN, BORN_FIRST -> came.merge(entry.people().getFirst(), entry.date(), first);
                default -> {
                }
            }
        }
        Map<String, Person> living = book.living();
        return colony.getCitizenManager().getCitizens().stream().filter(citizen -> !citizen.isChild()).map(citizen -> {
            Person person = living.get(Citizens.key(citizen));
            return new Candidate(person, citizen, came.get(person.number));
        }).sorted(Comparator.comparingInt(one -> one.person().number)).toList();
    }

    /** How this colonist would write, for whoever looks for a chronicler. */
    public Component sample(ICitizenData citizen) {
        return lines.words(LineBook.PREFIX + "chronicle.sample." + voices.apply(citizen) + ".1" + (citizen.isFemale() ? LineBook.FEMININE : ""));
    }

    /** The same whoever says so: for commands, which have a permission of their own. */
    public Handed hand(IColony colony, ICitizenData to) {
        if (!ColonyKey.of(to.getColony()).equals(ColonyKey.of(colony)) || colony.getCitizenManager().getCivilian(to.getId()) != to) {
            return Handed.NOT_HERE;
        }
        if (to.isChild()) {
            return Handed.CHILD;
        }
        look(colony);
        Book book = book(colony);
        int before = book.chronicler;
        int after = person(to).number;
        if (before == after) {
            return Handed.ALREADY;
        }
        book.chronicler = after;
        data.setDirty();
        int morning = takeBackHanded(book, before, today(ColonyKey.of(colony)));
        if (morning != after) {
            write(colony, Kind.HANDED, List.of(morning, after), null, 0);
        }
        events.post(new ChroniclerChanged(to));
        return Handed.DONE;
    }

    /**
     * Of a day's handings only the last is told, and none if the chronicle is back where the day began: this takes back the
     * earlier ones. A successor to a dead chronicler begins the count anew, or what is told of them wouldn't be true.
     *
     * @return who had the chronicle before them all, {@code now} if there are none
     */
    private static int takeBackHanded(Book book, int now, int today) {
        int before = now;
        for (int i = book.entries.size() - 1; i >= 0; i--) {
            Entry entry = book.entries.get(i);
            if (entry.day() != today || entry.kind() == Kind.SUCCESSOR) {
                break;
            }
            if (entry.kind() == Kind.HANDED) {
                before = entry.people().getFirst();
                book.entries.remove(i);
            }
        }
        return before;
    }

    private static boolean gone(Person person) {
        return person == null || person.dead() || person.citizen.isEmpty();
    }

    /** If there is nobody to write, the eldest takes it up; what has been waiting for words gets them. */
    private void keep(IColony colony, Book book) {
        Person before = book.people.get(book.chronicler);
        boolean gone = gone(before);
        if (gone) {
            Person next = eldest(colony, book);
            if (next == null) {
                return;
            }
            book.chronicler = next.number;
            data.setDirty();
        }
        ICitizenData author = author(colony, book);
        for (int i = 0; author != null && i < book.entries.size(); i++) {
            Entry entry = book.entries.get(i);
            if (entry.words() == null && entry.kind().written() && !entry.restored()) {
                book.entries.set(i, entry.kind() == Kind.SEASON ? end(colony, book, entry.date())
                        : entry.with(entry.people(), words(colony, book, entry.kind(), entry.people(), entry.number())));
                data.setDirty();
            }
        }
        // One who is gone without a death didn't die: then there is nothing true to tell of them.
        if (gone && before != null && before.dead()) {
            write(colony, Kind.SUCCESSOR, List.of(before.number, book.chronicler), null, 0);
        }
        if (gone) {
            events.post(new ChroniclerChanged(author));
        }
    }

    /** The grown-up who has lived in the colony longest: their numbers go by who came first. Null if there are only children. */
    private static Person eldest(IColony colony, Book book) {
        return colony.getCitizenManager().getCitizens().stream().filter(citizen -> !citizen.isChild())
                .flatMap(citizen -> book.living(Citizens.key(citizen)).filter(one -> one.name.equals(citizen.getName())).stream())
                .min(Comparator.comparingInt(Person::number)).orElse(null);
    }

    /** The chronicler, null for nobody; also while MineColonies doesn't have them, though nobody has told of a death. */
    private ICitizenData author(IColony colony, Book book) {
        Person person = book.people.get(book.chronicler);
        ICitizenData citizen = gone(person) ? null : Citizens.of(colony, person.citizen);
        return citizen != null && person(citizen) == person ? citizen : null;
    }

    // What happened

    /** A player founded the colony just now. */
    public void founded(IColony colony) {
        ColonyKey key = ColonyKey.of(colony);
        if (!data.books.containsKey(key)) {
            begin(key, false);
            write(colony, Kind.FOUNDED, List.of(), null, 0);
        }
    }

    /** Someone came to live in the colony. MineColonies doesn't say so of the born, see {@link #born}. */
    public void arrived(ICitizenData citizen, CitizenAddedSource source) {
        if (source == CitizenAddedSource.RESURRECTED) {
            return;
        }
        IColony colony = citizen.getColony();
        Book book = book(colony);
        Person person = book.living(Citizens.key(citizen)).orElse(null);
        if (person != null && !person.name.equals(citizen.getName())) {
            replaced(book, person, citizen);
            person = null;
        }
        if (person == null) {
            person = stranger(book, citizen);
        }
        if (source == CitizenAddedSource.BORN) {
            born(colony, book, citizen, person);
        } else if (!book.has(Kind.ARRIVED, person.number) && !book.has(Kind.BORN, person.number) && !book.has(Kind.BORN_FIRST, person.number)) {
            write(colony, Kind.ARRIVED, List.of(person.number), null, 0);
            // MineColonies sends such a settler in the place of a dead one too.
            if (source == CitizenAddedSource.INITIAL && !book.has(Kind.DIED) && !book.has(Kind.DIED_RAID)) {
                settled(book, person);
            }
        }
        look(colony);
    }

    /** One of the first settlers: the founding is theirs as well. */
    private void settled(Book book, Person person) {
        for (int i = 0; i < book.entries.size(); i++) {
            Entry entry = book.entries.get(i);
            if (entry.kind() == Kind.FOUNDED) {
                List<Integer> settlers = new ArrayList<>(entry.people());
                settlers.add(person.number);
                book.entries.set(i, entry.with(settlers));
            }
        }
    }

    /** A child of this name was born: MineColonies' log has no more than that. */
    public void born(IColony colony, String name) {
        look(colony);
        Book book = book(colony);
        // Of two children of the name, whoever nothing is known of, and of those the last to be met.
        colony.getCitizenManager().getCitizens().stream().filter(citizen -> citizen.isChild() && citizen.getName().equals(name))
                .filter(citizen -> !told(book, person(citizen))).max(Comparator.comparingInt(citizen -> person(citizen).number))
                .ifPresent(child -> born(colony, book, child, person(child)));
    }

    /** Whether it is known how they came to be here. */
    private static boolean told(Book book, Person person) {
        return book.has(Kind.BORN, person.number) || book.has(Kind.BORN_FIRST, person.number) || book.has(Kind.ARRIVED, person.number);
    }

    private void born(IColony colony, Book book, ICitizenData child, Person person) {
        if (told(book, person)) {
            return;
        }
        List<Integer> family = new ArrayList<>(List.of(person.number));
        parents(child).forEach(parent -> family.add(person(parent).number));
        write(colony, book.old || book.has(Kind.BORN_FIRST) ? Kind.BORN : Kind.BORN_FIRST, family, null, 0);
    }

    /** MineColonies keeps parents by name, and children by a number that may have been a dead child's: both have to fit. */
    private static List<ICitizenData> parents(ICitizenData child) {
        Tuple<String, String> names = child.getParents();
        return names == null ? List.of() : child.getColony().getCitizenManager().getCitizens().stream()
                .filter(one -> one.getName().equals(names.getA()) || one.getName().equals(names.getB()))
                .filter(one -> one.getChildren().contains(child.getId())).toList();
    }

    private void grew(IColony colony, Person person) {
        if (person.child) {
            person.child = false;
            write(colony, Kind.GREW_UP, List.of(person.number), null, 0);
        }
    }

    /** A raider of this raid on the colonist's own colony strikes them down; the game tells of the death right after. */
    public void struck(ICitizenData citizen, OptionalInt raid) {
        struck = raid.isEmpty() ? null : new Struck(Citizens.key(citizen), raid.getAsInt());
    }

    private void died(ICitizenData citizen, String job) {
        IColony colony = citizen.getColony();
        Book book = book(colony);
        String key = Citizens.key(citizen);
        Struck by = struck;
        struck = null;
        // Told twice, they died once.
        if (book.living(key).isEmpty() && book.dead(key).filter(one -> one.name.equals(citizen.getName())).isPresent()) {
            return;
        }
        Person person = person(citizen);
        ColonyKey at = ColonyKey.of(colony);
        UUID departed = calendar.departedId(citizen).orElse(null);
        person.dies(departed, today(at), job, calendar.birthday(at, departed), seasonDays());
        data.setDirty();
        if (by == null || !by.citizen().equals(key)) {
            write(colony, Kind.DIED, List.of(person.number), null, 0);
        } else {
            fell(colony, book, person, by);
        }
        keep(colony, book);
    }

    /** They join those of the raid who are told of already, but not in a season that is over, nor from before they last came back. */
    private void fell(IColony colony, Book book, Person person, Struck by) {
        for (int i = 0; i < book.entries.size(); i++) {
            Entry entry = book.entries.get(i);
            if (entry.kind() == Kind.DIED_RAID && entry.number() == by.raid() && person.died - entry.day() <= RAID_DAYS
                    && person.death().seasons() == entry.season() && !entry.about(person.number) && !cameBack(book, i, person.number, Integer.MAX_VALUE)) {
                List<Integer> fallen = new ArrayList<>(entry.people());
                fallen.add(person.number);
                Words words = entry.words();
                // Who told of the raid and then fell in it doesn't tell of their own death.
                book.entries.set(i, words != null && words.author() == person.number
                        ? entry.with(fallen, new Words(words.author(), words.voice(), "", 0)) : entry.with(fallen));
                return;
            }
        }
        write(colony, Kind.DIED_RAID, List.of(person.number), null, by.raid());
    }

    private void cameBack(CitizenCameBack back) {
        IColony colony = back.citizen().getColony();
        Book book = book(colony);
        Person person = book.dead(back.before()).orElse(null);
        if (person == null) {
            // They died before there was a chronicle.
            person = person(back.citizen());
        } else {
            // A look may have met them before anybody knew who they were.
            Person dead = person;
            book.living(back.after()).ifPresent(met -> book.merge(dead, met));
            person.citizen = back.after();
            person.name = back.citizen().getName();
            // The calendar doesn't know who of those who died before there was a chronicle was a child.
            person.child |= back.citizen().isChild();
            // Nor who was a woman; but what somebody has written stays as it is.
            if (book.entries.stream().noneMatch(entry -> entry.words() != null && entry.words().author() == dead.number)) {
                person.female = back.citizen().isFemale();
            }
        }
        person.lives();
        write(colony, Kind.RETURNED, List.of(person.number), null, 0);
        keep(colony, book);
    }

    /** Somebody who died before there was a chronicle: all the calendar still knows of them. */
    Person departed(IColony colony, UUID departed, String name, int day, String job) {
        Book book = book(colony);
        return book.people.values().stream().filter(one -> departed.equals(one.departed)).findFirst().orElseGet(() -> {
            Person person = book.add(name, false, false, "");
            person.dies(departed, day, job, calendar.birthday(ColonyKey.of(colony), departed), seasonDays());
            data.setDirty();
            return person;
        });
    }

    private void newDay(IColony colony, CalendarDate date) {
        look(colony);
        Book book = book(colony);
        int days = seasonDays();
        CalendarDate before = book.day.day() < book.since().day() ? book.since() : book.day;
        int over = before.day() / days;
        if (before.seasons() != over) {
            // An administrator gave the seasons another length, and by that it is another one: the one there was broke off.
            over(colony, book, before, entry -> entry.day() >= before.day());
            over++;
        }
        // More than one if an administrator turned the calendar on.
        for (; over < date.day() / days; over++) {
            CalendarDate last = new CalendarDate((over + 1) * days - 1, days);
            over(colony, book, last, entry -> entry.day() == last.day());
        }
        book.day = new CalendarDate(date.day(), days);
        data.setDirty();
    }

    /** The season this was the last day of is over, unless one of its ends says so already. */
    private void over(IColony colony, Book book, CalendarDate last, Predicate<Entry> told) {
        if (ends(book, last.seasons()).noneMatch(told)) {
            book.entries.add(end(colony, book, last));
        }
    }

    /** What the chronicler says of the season this was the last day of. */
    private Entry end(IColony colony, Book book, CalendarDate last) {
        List<Entry> season = ending(book, last.seasons(), last.day());
        boolean hard = mourned(book, season, last.day());
        boolean quiet = season.stream().filter(entry -> entry.kind().ofVillage()).allMatch(entry -> entry.kind() == Kind.OLD_VILLAGE);
        Words words = words(colony, book, "season." + (hard ? "hard" : quiet ? "quiet" : "usual"), Kind.SEASON.variants);
        Ago ago = words == null ? null : ago(book, last.seasons() - 4, words.author());
        if (ago != null && Dice.random().nextDouble() >= AGO_CHANCE) {
            ago = null;
        }
        return new Entry(last, Kind.SEASON, ago == null ? List.of() : ago.people(), null, 0, words,
                ago == null ? null : words(colony, book, "year_ago." + ago.what(), AGO_VARIANTS));
    }

    /**
     * What happened to these colonists today, the first of them as {@link Kind} says.
     *
     * @return false if it was written down before
     */
    public boolean write(IColony colony, Kind kind, List<Integer> people, UUID mayor, int number) {
        ColonyKey key = ColonyKey.of(colony);
        Book book = book(colony);
        CalendarDate now = now(key);
        // The same between the same people is told once a day; of one mayor's friendship and first defense, once.
        boolean ever = kind == Kind.BEST_FRIEND || kind == Kind.DEFENDED;
        boolean again = kind == Kind.DIED || kind == Kind.DIED_RAID || kind == Kind.RETURNED || kind == Kind.HANDED || kind == Kind.SUCCESSOR;
        if (!again && book.entries.stream().anyMatch(entry -> entry.kind() == kind && entry.number() == number
                && (ever || entry.day() == now.day()) && entry.people().equals(people) && (kind.place != Kind.Place.PRIVATE || Objects.equals(entry.mayor(), mayor)))) {
            return false;
        }
        Words words = !kind.written() ? null : words(colony, book, kind, people, number);
        book.entries.add(new Entry(now, kind, people, mayor, number, words));
        data.setDirty();
        return true;
    }

    /** What is worth remembering of a season a year later, and whom it is about. */
    private record Ago(String what, List<Integer> people) {
    }

    /**
     * Something of that season that still is so, any of it; null for nothing. Not a death somebody came back from, not a child
     * or a peace of those who have died since, and nothing about the chronicler: they have no words for it.
     */
    private static Ago ago(Book book, int season, int chronicler) {
        List<Ago> all = new ArrayList<>();
        for (int i = 0; i < book.entries.size(); i++) {
            Entry entry = book.entries.get(i);
            if (entry.season() != season || entry.restored()) {
                continue;
            }
            int at = i;
            switch (entry.kind()) {
                case DIED, DIED_RAID -> entry.people().stream()
                        .filter(one -> !cameBack(book, at, one, Integer.MAX_VALUE))
                        .forEach(one -> all.add(new Ago("died", List.of(one))));
                case BORN, BORN_FIRST -> all.add(new Ago("born", entry.people().subList(0, 1)));
                case RECONCILED -> all.add(new Ago("reconciled", entry.people()));
                default -> {
                }
            }
        }
        all.removeIf(one -> one.people().contains(chronicler) || !one.what().equals("died") && one.people().stream().anyMatch(who -> book.people.get(who).dead()));
        return all.isEmpty() ? null : all.get(Dice.random().nextInt(all.size()));
    }

    // The chronicler's words

    /** The words for an entry; about the chronicler themselves others than about anybody else, or none at all. */
    private Words words(IColony colony, Book book, Kind kind, List<Integer> people, int number) {
        ICitizenData author = author(colony, book);
        int at = author == null ? -1 : people.indexOf(person(author).number);
        String occasion = kind == Kind.PEOPLE ? kind.id() + "." + number : kind.id();
        // The new chronicler tells of the one before.
        if (at < 0 || kind == Kind.HANDED || kind == Kind.SUCCESSOR || kind == Kind.FOUNDED || kind == Kind.PEOPLE) {
            return words(colony, book, occasion, kind.variants);
        }
        boolean self = kind == Kind.FAIR || kind == Kind.TOURNAMENT || kind == Kind.RECONCILED || kind == Kind.HELPED && at == 0;
        return words(colony, book, self ? occasion + ".self" : "", self ? 1 : 0);
    }

    private Words words(IColony colony, Book book, String occasion, int variants) {
        ICitizenData author = author(colony, book);
        if (author == null) {
            return null;
        }
        String voice = voices.apply(author);
        if (occasion.isEmpty()) {
            return new Words(person(author).number, voice, "", 0);
        }
        return new Words(person(author).number, voice, occasion, unheard(book, voice, occasion, variants));
    }

    /** The way to put it that this voice hasn't used in the village for the longest; of those it never has, any. */
    private static int unheard(Book book, String voice, String occasion, int variants) {
        List<Integer> waiting = new ArrayList<>(IntStream.rangeClosed(1, variants).boxed().toList());
        int fresh = variants;
        for (Entry entry : book.entries) {
            for (Words words : Arrays.asList(entry.words(), entry.ago())) {
                if (words == null || !words.occasion().equals(occasion) || !words.voice().equals(voice)) {
                    continue;
                }
                // Those never heard stay in front, those heard queue up behind them.
                int at = waiting.indexOf(words.variant());
                if (at >= 0) {
                    fresh -= at < fresh ? 1 : 0;
                    waiting.add(waiting.remove(at));
                }
            }
        }
        return waiting.get(fresh > 1 ? Dice.random().nextInt(fresh) : 0);
    }

    // Reading

    /** What the chronicler wrote of it, then what they remember of the year before, for a player's own language; empty without words. */
    public List<Component> text(ColonyKey colony, Entry entry) {
        return text(colony, entry, Person::name);
    }

    /** @param name how somebody is called in it: a name, or a component of it */
    public List<Component> text(ColonyKey colony, Entry entry, Function<Person, Object> name) {
        Book book = data.books.get(colony);
        return book == null ? List.of() : Stream.of(Optional.ofNullable(entry.words()), Optional.ofNullable(entry.ago())).flatMap(Optional::stream)
                .filter(words -> !words.occasion().isEmpty()).map(words -> text(book, entry, words, name)).toList();
    }

    private Component text(Book book, Entry entry, Words words, Function<Person, Object> name) {
        List<Object> names = entry.people().stream().filter(one -> !words.occasion().endsWith(".self") || one != words.author())
                .map(one -> name.apply(book.people.get(one))).toList();
        Object[] args = entry.kind() == Kind.DIED_RAID ? new Object[] {together(names)} : names.toArray();
        Person author = book.people.get(words.author());
        return lines.words(LineBook.PREFIX + "chronicle." + words.occasion() + "." + words.voice() + "." + words.variant()
                + (author != null && author.female ? LineBook.FEMININE : ""), args);
    }

    /** Names one after another, as many as there are. */
    public static Component together(List<?> names) {
        return ComponentUtils.formatList(names, Component.literal(", "), one -> one instanceof Component component ? component : Component.literal(one.toString()));
    }

    /**
     * How long a season is now. While calendar.json can't be read the calendar goes by a guess of the mod's own, and the
     * chronicle by what it was last.
     */
    private int seasonDays() {
        if (calendar.table().known()) {
            data.length(calendar.table().seasonDays());
        }
        return data.knowsLength() ? data.seasonDays() : calendar.table().seasonDays();
    }

    private static Stream<Entry> in(Book book, int season) {
        return book.entries.stream().filter(entry -> entry.season() == season);
    }

    private static Stream<Entry> ends(Book book, int season) {
        return in(book, season).filter(entry -> entry.kind() == Kind.SEASON);
    }

    /**
     * What is told of the season up to this day, its last, from the day after it was last over. There is more than one such
     * time if the calendar came back to it; of whatever lengths the days are, one time has one end.
     */
    private static List<Entry> ending(Book book, int season, int last) {
        int before = ends(book, season).mapToInt(Entry::day).filter(day -> day < last).max().orElse(-1);
        return in(book, season).filter(entry -> entry.day() > before && entry.day() <= last).toList();
    }

    /** All that is told of the season, a list for each time it was lived through, the last of them while it goes on. */
    private static List<List<Entry>> times(Book book, int season) {
        return IntStream.concat(ends(book, season).mapToInt(Entry::day).sorted(), IntStream.of(Integer.MAX_VALUE)).distinct()
                .mapToObj(last -> ending(book, season, last)).toList();
    }

    /** Whether the season took anybody who wasn't alive again by this day, its last. */
    private static boolean mourned(Book book, List<Entry> season, int last) {
        return season.stream().filter(entry -> entry.kind() == Kind.DIED || entry.kind() == Kind.DIED_RAID).anyMatch(entry -> {
            int at = place(book, entry);
            return entry.people().stream().anyMatch(one -> !cameBack(book, at, one, last + 1));
        });
    }

    /** Where this very entry is: another may say the same. */
    private static int place(Book book, Entry entry) {
        return IntStream.range(0, book.entries.size()).filter(i -> book.entries.get(i) == entry).findFirst().orElseThrow();
    }

    /** Whether somebody came back to life after the entry at this place and before that day. */
    private static boolean cameBack(Book book, int at, int person, int before) {
        return book.entries.subList(at + 1, book.entries.size()).stream()
                .anyMatch(next -> next.kind() == Kind.RETURNED && next.about(person) && next.day() < before);
    }

    /**
     * The entries a season has room for, each time it was lived through: all that must be told, and of the others the most
     * important, of those alike the first.
     */
    private static Set<Entry> chosen(Book book, int season) {
        Set<Entry> chosen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (List<Entry> time : times(book, season)) {
            List<Entry> village = time.stream().filter(entry -> entry.kind().ofVillage()).toList();
            village.stream().filter(entry -> entry.kind().place == Kind.Place.ALWAYS).forEach(chosen::add);
            village.stream().filter(entry -> entry.kind().place != Kind.Place.ALWAYS)
                    .sorted(Comparator.comparing(entry -> entry.kind().place)).limit(ROOM).forEach(chosen::add);
        }
        return chosen;
    }

    /** A season of the village, 0 spring to 3 winter; the same for everyone who may read it. */
    public Season season(ColonyKey colony, int year, int season) {
        int at = (year - 1) * 4 + season;
        Book book = data.books.getOrDefault(colony, new Book(true, now(colony)));
        List<Entry> all = in(book, at).toList();
        Map<Kind, Integer> counts = new HashMap<>();
        all.forEach(entry -> counts.merge(entry.kind(), 1, Integer::sum));
        int died = all.stream().filter(entry -> entry.kind() == Kind.DIED || entry.kind() == Kind.DIED_RAID).mapToInt(entry -> entry.people().size()).sum();
        Set<Entry> chosen = chosen(book, at);
        List<Entry> entries = all.stream().filter(chosen::contains).toList();
        List<Entry> ends = ends(book, at).sorted(Comparator.comparingInt(Entry::day)).toList();
        return new Season(year, season, new Numbers(counts.getOrDefault(Kind.ARRIVED, 0),
                counts.getOrDefault(Kind.BORN, 0) + counts.getOrDefault(Kind.BORN_FIRST, 0), counts.getOrDefault(Kind.GREW_UP, 0),
                died, counts.getOrDefault(Kind.RETURNED, 0)),
                entries, (int) all.stream().filter(entry -> entry.kind().ofVillage()).count() - entries.size(), ends, last(book, at, all, ends),
                !all.isEmpty() || book.day.seasons() == at, at > book.since().seasons() || at == book.since().seasons() && book.since().dayOfSeason() == 1);
    }

    /** The last day there was of the season, as it ended last; the calendar's for one nobody has written an end for. */
    private int last(Book book, int season, List<Entry> all, List<Entry> ends) {
        if (now(book) == season) {
            return Integer.MAX_VALUE;
        }
        int days = ends.isEmpty() && !all.isEmpty() ? all.getLast().date().seasonDays() : seasonDays();
        return !ends.isEmpty() ? ends.getLast().day() : book.day.seasons() == season ? book.day.day() : (season + 1) * days - 1;
    }

    private int now(Book book) {
        return book.day.day() / seasonDays();
    }

    /** The calendar day the colony's chronicle begins with, and whether the village is older than that; empty before there is one. */
    public Optional<Map.Entry<CalendarDate, Boolean>> begins(ColonyKey colony) {
        return Optional.ofNullable(data.books.get(colony)).map(book -> Map.entry(book.since(), book.old));
    }

    /** The first year there is anything to read of, and the last; the calendar's own may be before both, or after. */
    public IntSummaryStatistics years(ColonyKey colony) {
        Book book = data.books.get(colony);
        return book == null ? IntStream.of(1).summaryStatistics()
                : Stream.concat(Stream.of(book.since()), book.entries.stream().map(Entry::date)).mapToInt(CalendarDate::year).summaryStatistics();
    }

    /** The ends of seasons with the chronicler's word on them, the last day first; none before there is one. */
    public List<Entry> ended(ColonyKey colony) {
        Book book = data.books.get(colony);
        return book == null ? List.of() : book.entries.stream().filter(entry -> entry.kind() == Kind.SEASON && entry.words() != null)
                .sorted(Comparator.comparingInt(Entry::day).reversed()).toList();
    }

    /** How many lived in the village as that calendar day ended; empty for one from before the chronicle. */
    public OptionalInt residents(ColonyKey colony, int day) {
        Book book = data.books.get(colony);
        return book == null || day < book.since().day() ? OptionalInt.empty() : OptionalInt.of(Residents.on(book, day));
    }

    /** The introduction to the chronicle of a village older than it; empty for one founded under it, or not met yet. */
    public Optional<Entry> introduction(ColonyKey colony) {
        return Optional.ofNullable(data.books.get(colony)).flatMap(book -> book.entries.stream().filter(entry -> entry.kind() == Kind.OLD_VILLAGE).findFirst());
    }

    /** Whether the seasons have had the length they have now ever since that day, as far as what is written says. */
    public boolean sameLengthSince(ColonyKey colony, int day) {
        Book book = data.books.get(colony);
        int days = seasonDays();
        return book == null || book.entries.stream().noneMatch(entry -> entry.day() >= day && entry.date().seasonDays() != days);
    }

    /** What was restored from before the chronicle, oldest first. */
    public List<Entry> restored(ColonyKey colony) {
        Book book = data.books.get(colony);
        return book == null ? List.of() : book.entries.stream().filter(Entry::restored).toList();
    }

    /** Somebody by their number, living or not. */
    public Optional<Person> person(ColonyKey colony, int number) {
        return Optional.ofNullable(data.books.get(colony)).map(book -> book.people.get(number));
    }

    /** The numbers the colony's living have here; 0 for one the next look has yet to write down, by that name or at all. */
    public ToIntFunction<ICitizenData> numbers(IColony colony) {
        Book book = data.books.get(ColonyKey.of(colony));
        Map<String, Person> living = book == null ? Map.of() : book.living();
        return citizen -> {
            Person person = living.get(Citizens.key(citizen));
            return person != null && person.name.equals(citizen.getName()) ? person.number : 0;
        };
    }

    /** The dead of the colony, the last first. */
    public List<Person> dead(ColonyKey colony) {
        Book book = data.books.get(colony);
        return book == null ? List.of() : book.people.values().stream().filter(Person::dead)
                .sorted(Comparator.comparingInt(Person::died).thenComparing(Person::number).reversed()).toList();
    }

    /**
     * What has happened in the village from this calendar day on, as anybody may know it: nothing private, no end of a season.
     * As it was written down, which isn't always by the days: the calendar can be set back.
     */
    public List<Entry> since(ColonyKey colony, int day) {
        Book book = data.books.get(colony);
        return book == null ? List.of() : book.entries.stream().filter(entry -> entry.day() >= day && entry.kind() != Kind.SEASON
                && entry.kind().place != Kind.Place.PRIVATE).toList();
    }

    /** What happened to somebody, oldest first, as this player may read it: what is between them and another mayor isn't there. */
    public List<Past> past(ColonyKey colony, int number, UUID viewer) {
        Book book = data.books.get(colony);
        if (book == null) {
            return List.of();
        }
        List<Entry> theirs = book.entries.stream().filter(entry -> entry.about(number) && entry.kind() != Kind.SEASON).filter(entry -> entry.kind().place != Kind.Place.PRIVATE
                || viewer != null && viewer.equals(entry.mayor())).toList();
        Set<Entry> village = Collections.newSetFromMap(new IdentityHashMap<>());
        theirs.stream().filter(entry -> entry.kind().ofVillage()).map(Entry::season).distinct().forEach(season -> village.addAll(chosen(book, season)));
        return theirs.stream().map(entry -> new Past(entry, village.contains(entry))).toList();
    }
}
