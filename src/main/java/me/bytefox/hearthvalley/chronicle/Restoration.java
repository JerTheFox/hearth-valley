package me.bytefox.hearthvalley.chronicle;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.calendar.KnownPast;

/**
 * Puts what the calendar knew into the book of a village older than its chronicle: who came and grew up when, who died,
 * whom the holidays are remembered for. Only what is known for sure; nobody wrote then, so there are no words to it. The
 * same twice is there once.
 */
final class Restoration {
    private final Book book;
    private final KnownPast past;
    /** Nothing can have happened later. */
    private final int today;
    private final int seasonDays;

    private Restoration(Book book, KnownPast past, CalendarDate today) {
        this.book = book;
        this.past = past;
        this.today = today.day();
        this.seasonDays = today.seasonDays();
    }

    /** The living have to be in the book already: they were there first, see {@link VillageChronicle}. */
    static void into(Book book, KnownPast past, CalendarDate today) {
        Restoration restoration = new Restoration(book, past, today);
        restoration.people();
        past.held().forEach(restoration::held);
        book.entries.sort(Comparator.comparingInt(Entry::day));
    }

    private void people() {
        Map<String, Person> known = new HashMap<>();
        book.people.values().stream().filter(one -> !one.dead() && !one.citizen.isEmpty()).forEach(one -> known.put(one.citizen, one));
        for (KnownPast.Dead dead : past.dead()) {
            Person living = known.get(dead.citizen());
            // One dying right now, or brought back before anybody said so: their story goes on by itself.
            if (dead.name().isEmpty() || dead.day() < 0 || dead.day() > today || living != null && !living.dead() && living.name.equals(dead.name())) {
                continue;
            }
            Person person = died(dead);
            if (!book.has(Kind.DIED, person.number) && !book.has(Kind.DIED_RAID, person.number)) {
                add(dead.day(), Kind.DIED, List.of(person.number));
            }
            if (!dead.citizen().isEmpty()) {
                // A newcomer may have their number already, but not yet days of their own.
                known.put(dead.citizen(), person);
            }
        }
        past.came().forEach((citizen, came) -> {
            Person person = known.get(citizen);
            // Nobody comes on the calendar's first day: whoever it meets then was there before.
            if (person != null && !person.child && came.day() >= (came.grown() ? 0 : 1) && came.day() <= (person.dead() ? person.died : today)) {
                add(came.day(), came.grown() ? Kind.GREW_UP : Kind.ARRIVED, List.of(person.number));
            }
        });
    }

    private Person died(KnownPast.Dead dead) {
        return person(dead).orElseGet(() -> {
            Person person = book.add(dead.name(), false, false, dead.citizen());
            person.dies(dead.id(), dead.day(), dead.job(), dead.born(), seasonDays);
            return person;
        });
    }

    private void held(KnownPast.Held held) {
        List<String> names = held.names();
        if (held.day() > today || names.isEmpty() || names.getFirst().isEmpty()) {
            return;
        }
        switch (held.event()) {
            case "fair.won", "fair.alone", "fair.master" -> add(held.day(), Kind.FAIR, List.of(called(names.getFirst(), held.day())));
            case "tournament.winner" -> add(held.day(), Kind.TOURNAMENT, List.of(called(names.getFirst(), held.day())));
            case "remembrance.lit" -> add(held.day(), Kind.CANDLE, List.of(remembered(names.getFirst(), held.day())));
            // The newcomer first there, the helper first here.
            case "founding.craft", "founding.neighbors" -> two(held, Kind.HELPED, true);
            case "flowers.peace" -> two(held, Kind.RECONCILED, false);
            default -> {
                // A treat shared or a present found is the holiday page's alone, as it is from now on.
            }
        }
    }

    private void two(KnownPast.Held held, Kind kind, boolean secondFirst) {
        if (held.names().size() < 2 || held.names().get(1).isEmpty()) {
            return;
        }
        int first = called(held.names().get(0), held.day());
        int second = called(held.names().get(1), held.day());
        add(held.day(), kind, secondFirst ? List.of(second, first) : List.of(Math.min(first, second), Math.max(first, second)));
    }

    /**
     * Who of this name was a grown-up in the village on the day. A page keeps no more than names: with nobody or more than
     * one it could be, it is somebody of whom only the name is known.
     */
    private int called(String name, int day) {
        List<Person> all = named(name).filter(one -> !one.child && (!one.dead() || one.died >= day))
                .filter(one -> book.entries.stream().noneMatch(entry -> (entry.kind() == Kind.ARRIVED || entry.kind() == Kind.GREW_UP)
                        && entry.about(one.number) && entry.day() > day)).toList();
        // One who died nobody knows when may have been the one, and one who came later as far as anybody can guess may not.
        boolean sure = all.size() == 1 && undated(name, Stream.of()).isEmpty()
                && past.guessed().getOrDefault(all.getFirst().citizen, 0) <= day;
        return sure ? all.getFirst().number : nameOnly(name);
    }

    /** Whose candle it was: the only one dead by then who had the name, or the only one of them a mayor has taken a candle for. */
    private int remembered(String name, int day) {
        List<KnownPast.Dead> all = undated(name, past.dead().stream().filter(one -> one.day() >= 0 && one.day() <= day && person(one).isPresent()));
        List<KnownPast.Dead> taken = all.stream().filter(KnownPast.Dead::candle).toList();
        List<KnownPast.Dead> sure = all.size() == 1 ? all : taken;
        return sure.size() == 1 ? died(sure.getFirst()).number : nameOnly(name);
    }

    /** These and those who died nobody knows when, all of the name. */
    private List<KnownPast.Dead> undated(String name, Stream<KnownPast.Dead> dated) {
        return Stream.concat(dated, past.dead().stream().filter(one -> one.day() < 0)).filter(one -> one.name().equals(name)).toList();
    }

    private Optional<Person> person(KnownPast.Dead dead) {
        return book.people.values().stream().filter(one -> dead.id().equals(one.departed)).findFirst();
    }

    private Stream<Person> named(String name) {
        return book.people.values().stream().filter(one -> !one.nameOnly && one.name.equals(name));
    }

    private int nameOnly(String name) {
        Person person = book.add(name, false, false, "");
        person.nameOnly = true;
        return person.number;
    }

    private void add(int day, Kind kind, List<Integer> people) {
        if (book.entries.stream().noneMatch(entry -> entry.kind() == kind && entry.day() == day && entry.people().equals(people))) {
            book.entries.add(new Entry(new CalendarDate(day, seasonDays), kind, new ArrayList<>(people), null, 0, null, null, true));
        }
    }
}
