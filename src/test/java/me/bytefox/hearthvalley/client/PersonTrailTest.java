package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import me.bytefox.hearthvalley.book.MayorBook;
import org.junit.jupiter.api.Test;

/** From one colonist's page to another's and back, now and in the past. */
class PersonTrailTest {
    private final PeopleList.Person ann = person(1, "Ann", 11);
    private final PeopleList.Person bob = person(2, "Bob", 12);
    /** The chronicle doesn't have them yet. */
    private final PeopleList.Person kim = person(3, "Kim", 0);
    private final PersonTrail trail = new PersonTrail(List.of(ann, bob, kim));

    private static PeopleList.Person person(int id, String name, int past) {
        return new PeopleList.Person(new MayorBook.Friend("Bytefox", 1, id, name, "", 0, 0, "", false, false, false, false, null),
                new MayorBook.Known(1, id, name, List.of(), 0, 0, "", 0, List.of(), List.of(), List.of(), null, "", past), "");
    }

    private void at(PeopleList.Person person, int number, boolean past) {
        assertSame(person, trail.page().person());
        assertEquals(number, trail.page().number());
        assertEquals(past, trail.page().past());
    }

    @Test
    void aPageOpensOnHowTheyAreNow() {
        assertNull(trail.page());
        trail.open(ann);
        at(ann, 11, false);
        trail.turn(true);
        at(ann, 11, true);
        trail.open(bob);
        at(bob, 12, false);
        assertFalse(trail.leads(), "from the list there is no way back but the list");
    }

    @Test
    void aNameInThePastOpensThatOnesPast() {
        trail.open(ann);
        trail.turn(true);
        trail.past(12);
        at(bob, 12, true);
        assertTrue(trail.back());
        at(ann, 11, true);
        assertFalse(trail.back());
        assertNull(trail.page());
    }

    @Test
    void oneWhoHasDiedHasThePastAlone() {
        trail.open(ann);
        trail.turn(true);
        trail.past(40);
        at(null, 40, true);
        trail.past(12);
        trail.back();
        at(null, 40, true);
        trail.back();
        at(ann, 11, true);
    }

    /** What a friend's name opens is how the friend is now. */
    @Test
    void theWayBackIsToTheSideItWasLeftOn() {
        trail.open(ann);
        trail.follow(bob);
        at(bob, 12, false);
        trail.turn(true);
        trail.past(11);
        trail.turn(false);
        at(ann, 11, false);
        trail.back();
        at(bob, 12, true);
        trail.back();
        at(ann, 11, false);
    }

    @Test
    void theirOwnNameLeadsNowhere() {
        trail.open(ann);
        trail.turn(true);
        trail.past(11);
        assertFalse(trail.leads());
    }

    @Test
    void theWayBackIsToWhereItWasScrolled() {
        trail.open(ann);
        trail.turn(true);
        Scroll left = trail.page().scroll();
        left.within(500, 100);
        left.by(70);
        trail.past(12);
        assertEquals(0, trail.page().scroll().offset());
        trail.back();
        assertEquals(70, trail.page().scroll().offset());
        trail.turn(false);
        assertEquals(0, trail.page().scroll().offset(), "the other side begins at its top");
    }

    @Test
    void nobodyIsTakenForOneTheChronicleDoesNotHave() {
        trail.open(ann);
        trail.turn(true);
        trail.past(0);
        at(ann, 11, true);
        trail.open(kim);
        trail.turn(true);
        at(kim, 0, true);
    }
}
