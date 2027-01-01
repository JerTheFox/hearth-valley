package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import me.bytefox.hearthvalley.book.MayorBook;
import org.junit.jupiter.api.Test;

class PeopleListTest {
    private static int ids;

    private static PeopleList.Person person(String colony, String name, String job, int halfHearts, int days, int known) {
        int id = ++ids;
        List<String> tastes = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            tastes.add(i < known ? "minecraft:bread" : "");
        }
        return new PeopleList.Person(new MayorBook.Friend(colony, 1, id, name, job, halfHearts, days, "", false, false, false, false, null),
                new MayorBook.Known(1, id, name, List.of(tastes), 0, 0, "", 0, List.of(), List.of(), List.of(), null, "", 0), job);
    }

    private static PeopleList.Person person(String name, String job, int halfHearts, int days, int known) {
        return person("Bytefox", name, job, halfHearts, days, known);
    }

    private static List<String> names(List<PeopleList.Person> people, PeopleList.Sort sort, String query) {
        return PeopleList.shown(people, sort, query).stream().map(person -> person.friend().name()).toList();
    }

    @Test
    void byLastVisitTheNeverVisitedComeFirstThenTheLongestThenByName() {
        var people = List.of(person("Dan", "Baker", 0, 3, 0), person("cat", "Baker", 0, 9, 0), person("Bob", "Baker", 0, 9, 0),
                person("Ann", "Baker", 0, 0, 0), person("Eve", "Baker", 0, -1, 0));
        assertEquals(List.of("Eve", "Bob", "cat", "Dan", "Ann"), names(people, PeopleList.Sort.VISIT, ""));
    }

    @Test
    void byFriendshipEqualHeartsPutTheLeastKnownFirstThenTheName() {
        var people = List.of(person("Ann", "Baker", 4, 0, 9), person("Dan", "Baker", 4, 0, 2), person("Bob", "Baker", 4, 0, 2),
                person("Cat", "Baker", 10, 0, 24));
        assertEquals(List.of("Cat", "Bob", "Dan", "Ann"), names(people, PeopleList.Sort.FRIENDSHIP, ""));
    }

    @Test
    void byFamiliarityEquallyKnownPutTheClosestFirstThenTheName() {
        var people = List.of(person("Ann", "Baker", 1, 0, 5), person("Dan", "Baker", 6, 0, 5), person("Bob", "Baker", 6, 0, 5),
                person("Cat", "Baker", 0, 0, 1));
        assertEquals(List.of("Cat", "Bob", "Dan", "Ann"), names(people, PeopleList.Sort.FAMILIARITY, ""));
    }

    @Test
    void byNameAndByJobIgnoreCase() {
        var people = List.of(person("bob", "Miner", 0, 0, 0), person("Ann", "miner", 0, 0, 0), person("Cat", "Baker", 0, 0, 0));
        assertEquals(List.of("Ann", "bob", "Cat"), names(people, PeopleList.Sort.NAME, ""));
        assertEquals(List.of("Cat", "Ann", "bob"), names(people, PeopleList.Sort.JOB, ""));
    }

    @Test
    void coloniesStayTogetherInEveryOrder() {
        var people = List.of(person("West", "Ann", "Baker", 9, 0, 0), person("East", "Zed", "Baker", 0, 0, 20), person("West", "Bob", "Baker", 1, 5, 3));
        for (PeopleList.Sort sort : PeopleList.Sort.values()) {
            assertEquals("Zed", names(people, sort, "").get(0), sort.key());
        }
    }

    @Test
    void searchFindsPartOfANameOrAJobWhateverTheCaseAndMarks() {
        var people = List.of(person("Rénald T. Johnson", "Студент", 0, 0, 0), person("Henley B. Williams", "Шахтёр Нижнего мира", 0, 2, 0),
                person("Estella S. Gare", "Шахтёр Нижнего мира", 0, 5, 0));
        assertEquals(List.of("Estella S. Gare", "Henley B. Williams"), names(people, PeopleList.Sort.VISIT, "ШАХТЕР"));
        assertEquals(List.of("Rénald T. Johnson"), names(people, PeopleList.Sort.VISIT, "renald"));
        assertEquals(List.of("Henley B. Williams"), names(people, PeopleList.Sort.VISIT, " will "));
        assertTrue(names(people, PeopleList.Sort.VISIT, "щщщ").isEmpty());
    }

    /** By name and by job the list itself shows who comes first. */
    @Test
    void onlyAnOrderThatHidesSomethingExplainsItself() {
        for (PeopleList.Sort sort : PeopleList.Sort.values()) {
            assertEquals(sort == PeopleList.Sort.NAME || sort == PeopleList.Sort.JOB, sort.plain(), sort.key());
        }
    }

    @Test
    void theOrdersGoRound() {
        PeopleList.Sort sort = PeopleList.Sort.VISIT;
        for (int i = 0; i < PeopleList.Sort.values().length; i++) {
            sort = sort.next();
        }
        assertEquals(PeopleList.Sort.VISIT, sort);
    }
}
