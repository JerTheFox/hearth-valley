package me.bytefox.hearthvalley.client;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/** The colonists' pages open one over another, as names led from one to the next; the last is the one shown. */
final class PersonTrail {
    /**
     * A page and how far down it the player is.
     *
     * @param person null for one who lives here no more: there is only their past
     * @param number theirs in the chronicle, 0 for one it doesn't have
     * @param past   what happened to them, and not how they are now
     */
    record Page(PeopleList.Person person, int number, boolean past, Scroll scroll) {
    }

    private final List<PeopleList.Person> people;
    private final Deque<Page> pages = new ArrayDeque<>();

    PersonTrail(List<PeopleList.Person> people) {
        this.people = people;
    }

    /** The one shown, null for none. */
    Page page() {
        return pages.peek();
    }

    /** Whether there is a page under it to go back to. */
    boolean leads() {
        return pages.size() > 1;
    }

    /** Somebody from elsewhere: the pages before are closed. */
    void open(PeopleList.Person person) {
        pages.clear();
        follow(person);
    }

    /** A friend's name on somebody's page: how the friend is now. */
    void follow(PeopleList.Person person) {
        push(person, person.known().past(), false);
    }

    /** A name in somebody's past: the past of that one, by their number in the chronicle. Their own name leads nowhere. */
    void past(int number) {
        if (number > 0 && number != page().number()) {
            push(people.stream().filter(person -> person.known().past() == number).findFirst().orElse(null), number, true);
        }
    }

    /** The other side of the page shown. */
    void turn(boolean past) {
        Page page = pages.pop();
        push(page.person(), page.number(), past);
    }

    /** Closes the one shown; whether there is another under it. */
    boolean back() {
        pages.poll();
        return !pages.isEmpty();
    }

    void close() {
        pages.clear();
    }

    private void push(PeopleList.Person person, int number, boolean past) {
        pages.push(new Page(person, number, past, new Scroll()));
    }
}
