package me.bytefox.hearthvalley.client;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.colony.Citizens;

/** The colonists of the mayor's book in an order, narrowed to what the player looks for. */
final class PeopleList {
    /** A colonist with what the player knows of them; the job in the player's language. */
    record Person(MayorBook.Friend friend, MayorBook.Known known, String job) {
        String key() {
            return Citizens.inBook(friend.colonyId(), friend.citizenId());
        }
    }

    private static final Comparator<Person> BY_NAME = Comparator.comparing(person -> person.friend().name(), String.CASE_INSENSITIVE_ORDER);
    private static final Comparator<Person> BY_HEARTS = Comparator.comparingInt(person -> -person.friend().halfHearts());
    private static final Comparator<Person> BY_KNOWN = Comparator.comparingInt(person -> person.known().known());

    /** The orders, as a click goes through them. Friendship compares the hearts shown, not the points behind them. */
    enum Sort {
        /** The longest without a visit first, those never talked to first of all. */
        VISIT(Comparator.comparingInt((Person person) -> person.friend().days() < 0 ? Integer.MIN_VALUE : -person.friend().days())),
        FRIENDSHIP(BY_HEARTS.thenComparing(BY_KNOWN)),
        /** The least known first. */
        FAMILIARITY(BY_KNOWN.thenComparing(BY_HEARTS)),
        NAME(BY_NAME),
        JOB(Comparator.comparing(Person::job, String.CASE_INSENSITIVE_ORDER));

        private final Comparator<Person> order;

        Sort(Comparator<Person> order) {
            this.order = order;
        }

        String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** Whether the list itself shows who comes first of two alike. */
        boolean plain() {
            return this == NAME || this == JOB;
        }

        Sort next() {
            return values()[(ordinal() + 1) % values().length];
        }
    }

    private PeopleList() {
    }

    static List<Person> of(MayorBook.Contents contents) {
        Map<String, MayorBook.Known> album = new HashMap<>();
        contents.album().forEach(known -> album.put(Citizens.inBook(known.colonyId(), known.citizenId()), known));
        List<Person> people = new ArrayList<>();
        for (MayorBook.Friend friend : contents.friends()) {
            MayorBook.Known known = album.get(Citizens.inBook(friend.colonyId(), friend.citizenId()));
            if (known != null) {
                people.add(new Person(friend, known, BookStyle.job(friend.jobKey()).getString()));
            }
        }
        return people;
    }

    /** Those whose name or job has the words in it, in the order picked; colonies stay together. */
    static List<Person> shown(List<Person> people, Sort sort, String query) {
        String words = plain(query.strip());
        return people.stream().filter(person -> plain(person.friend().name()).contains(words) || plain(person.job()).contains(words))
                .sorted(Comparator.comparing((Person person) -> person.friend().colony()).thenComparing(sort.order).thenComparing(BY_NAME)).toList();
    }

    /** Small letters without their marks: "Rénald" is found by "renald", "шахтёр" by "шахтер". */
    private static String plain(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }
}
