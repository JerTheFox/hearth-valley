package me.bytefox.hearthvalley.chronicle;

import java.util.List;

/**
 * How many lived in the village at the end of a day long gone. Nobody counted them then: it is how many live there now
 * with everything written down since taken back. Those who are gone without a death aren't counted at any time, for
 * nobody knows when they left.
 */
final class Residents {
    private Residents() {
    }

    /** @param day the calendar day at whose end they are counted */
    static int on(Book book, int day) {
        int count = (int) book.people.values().stream().filter(one -> !one.dead() && !one.citizen.isEmpty()).count();
        for (Entry entry : book.entries) {
            if (entry.day() > day) {
                count -= change(book, entry);
            }
        }
        return count;
    }

    /** How many more there were after it. */
    private static int change(Book book, Entry entry) {
        return switch (entry.kind()) {
            case ARRIVED, BORN, BORN_FIRST, RETURNED -> counted(book, entry.people().subList(0, 1));
            case DIED, DIED_RAID -> -counted(book, entry.people());
            default -> 0;
        };
    }

    private static int counted(Book book, List<Integer> people) {
        return (int) people.stream().map(book.people::get).filter(one -> one.dead() || !one.citizen.isEmpty()).count();
    }
}
