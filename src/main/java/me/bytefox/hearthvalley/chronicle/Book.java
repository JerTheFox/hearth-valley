package me.bytefox.hearthvalley.chronicle;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Predicate;

import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.data.DataVersions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/**
 * One colony's chronicle as it is saved: its people by their numbers, and what happened, oldest first. Every day in it is
 * kept with the length the seasons had then, so that it stays in its season whatever length they are given later; in the
 * file the book says it once, and a day only if it has another.
 */
final class Book {
    /** The village was there before its chronicle: what came first in it nobody knows. */
    final boolean old;
    /** An {@link #old} one has the introduction and what was known of its past: that is done once. */
    boolean restored;
    /** The calendar day the chronicle begins with. */
    private CalendarDate since;
    /** The last calendar day it knows of. */
    CalendarDate day;
    /** The most colonists of {@link VillageChronicle#MILESTONES} there have been. */
    int most;
    /** The number of whoever writes it, living or dead, 0 before there was anybody. */
    int chronicler;
    private int next = 1;
    final Map<Integer, Person> people = new TreeMap<>();
    final List<Entry> entries = new ArrayList<>();

    /** The length of a season under this key. */
    private static final String LENGTH = "seasonDays";

    Book(boolean old, CalendarDate since) {
        this.old = old;
        this.since = since;
        this.day = since;
    }

    CalendarDate since() {
        return since;
    }

    /** A file from before lengths were kept has none: everything in it gets this one. */
    void length(int seasonDays) {
        since = known(since, seasonDays);
        day = known(day, seasonDays);
        people.values().stream().filter(one -> one.seasonDays == 0).forEach(one -> one.seasonDays = seasonDays);
        entries.replaceAll(entry -> entry.date().seasonDays() != 0 ? entry : new Entry(known(entry.date(), seasonDays), entry.kind(), entry.people(),
                entry.mayor(), entry.number(), entry.words(), entry.ago(), entry.restored()));
    }

    private static CalendarDate known(CalendarDate date, int seasonDays) {
        return date.seasonDays() != 0 ? date : new CalendarDate(date.day(), seasonDays);
    }

    static void saveLength(CompoundTag tag, int seasonDays, int usual) {
        if (seasonDays != usual) {
            tag.putInt(LENGTH, seasonDays);
        }
    }

    /** One there can't be is taken for the usual one; 0 is for none kept yet. */
    static int loadLength(CompoundTag tag, int usual) {
        if (!tag.contains(LENGTH)) {
            return usual;
        }
        if (tag.getInt(LENGTH) < 1) {
            DataVersions.damaged(ChronicleData.NAME);
            return usual;
        }
        return tag.getInt(LENGTH);
    }

    Person add(String name, boolean female, boolean child, String citizen) {
        Person person = new Person(next++, name, female, child, citizen);
        people.put(person.number, person);
        return person;
    }

    private Optional<Person> find(Predicate<Person> who) {
        return people.values().stream().filter(who).findFirst();
    }

    Optional<Person> living(String citizen) {
        return find(one -> !one.dead() && one.citizen.equals(citizen));
    }

    /** Everyone MineColonies has, by {@link Person#citizen}. */
    Map<String, Person> living() {
        Map<String, Person> living = new HashMap<>();
        people.values().stream().filter(one -> !one.dead() && !one.citizen.isEmpty()).forEach(one -> living.put(one.citizen, one));
        return living;
    }

    /** One who died and may still be brought back. */
    Optional<Person> dead(String citizen) {
        return find(one -> one.dead() && one.citizen.equals(citizen));
    }

    boolean has(Kind kind, int person) {
        return entries.stream().anyMatch(entry -> entry.kind() == kind && entry.about(person));
    }

    boolean has(Kind kind) {
        return entries.stream().anyMatch(entry -> entry.kind() == kind);
    }

    /** MineColonies has them no more, and nobody died: they stay only for what is told of them. */
    void left(Person person) {
        person.citizen = "";
        if (entries.stream().noneMatch(entry -> entry.about(person.number) || entry.words() != null && entry.words().author() == person.number)) {
            people.remove(person.number);
        }
    }

    /** The two are one and the same: what is told of the second, and by them, is the first one's. */
    void merge(Person one, Person same) {
        if (chronicler == same.number) {
            // They took the book up as a stranger, and wrote of themselves as of somebody else: that has to be told anew.
            chronicler = one.number;
            entries.replaceAll(entry -> entry.words() == null || entry.words().author() != same.number ? entry : entry.with(entry.people(), null, null));
            entries.removeIf(entry -> entry.kind() == Kind.SUCCESSOR && entry.people().equals(List.of(one.number, same.number)));
        }
        entries.replaceAll(entry -> {
            List<Integer> about = entry.people().stream().map(number -> number == same.number ? one.number : number).distinct().toList();
            Words words = entry.words() == null || entry.words().author() != same.number ? entry.words()
                    : new Words(one.number, entry.words().voice(), entry.words().occasion(), entry.words().variant());
            return entry.with(about, words);
        });
        people.remove(same.number);
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("old", old);
        if (restored) {
            tag.putBoolean("restored", true);
        }
        saveLength(tag, since.seasonDays(), 0);
        tag.putInt("since", since.day());
        tag.putInt("day", day.day());
        if (day.seasonDays() != since.seasonDays()) {
            tag.putInt("daySeasonDays", day.seasonDays());
        }
        tag.putInt("most", most);
        tag.putInt("chronicler", chronicler);
        tag.putInt("next", next);
        ListTag all = new ListTag();
        people.values().forEach(person -> all.add(person.save(since.seasonDays())));
        tag.put("people", all);
        ListTag told = new ListTag();
        entries.forEach(entry -> told.add(entry.save(since.seasonDays())));
        tag.put("entries", told);
        return tag;
    }

    /** A day of the calendar; one before its first can't be, and the first is taken instead. */
    private static int day(CompoundTag tag, String key) {
        if (tag.getInt(key) < 0) {
            DataVersions.damaged(ChronicleData.NAME);
        }
        return Math.max(0, tag.getInt(key));
    }

    static Book load(CompoundTag tag) {
        int seasonDays = loadLength(tag, 0);
        Book book = new Book(tag.getBoolean("old"), new CalendarDate(day(tag, "since"), seasonDays));
        book.restored = tag.getBoolean("restored");
        book.day = new CalendarDate(day(tag, "day"), tag.getInt("daySeasonDays") > 0 ? tag.getInt("daySeasonDays") : seasonDays);
        book.most = tag.getInt("most");
        for (Tag one : DataVersions.list(ChronicleData.NAME, tag, "people", Tag.TAG_COMPOUND)) {
            DataVersions.piece(ChronicleData.NAME, "One of the village's people", () -> {
                Person person = Person.load((CompoundTag) one, seasonDays);
                book.people.put(person.number, person);
            });
        }
        // Without them somebody else takes it up, as if nobody had written yet.
        book.chronicler = book.people.containsKey(tag.getInt("chronicler")) ? tag.getInt("chronicler") : 0;
        // Never a number somebody has or had, whatever became of the count.
        book.next = Math.max(tag.getInt("next"), book.people.keySet().stream().mapToInt(number -> number + 1).max().orElse(1));
        for (Tag one : DataVersions.list(ChronicleData.NAME, tag, "entries", Tag.TAG_COMPOUND)) {
            DataVersions.piece(ChronicleData.NAME, "An entry of the chronicle", () -> {
                Entry entry = Entry.load((CompoundTag) one, seasonDays);
                if (!book.people.keySet().containsAll(entry.people())) {
                    throw new IllegalArgumentException(entry.kind().id() + " of nobody known");
                }
                book.entries.add(entry);
            });
        }
        return book;
    }
}
