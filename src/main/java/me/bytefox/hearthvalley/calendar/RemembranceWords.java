package me.bytefox.hearthvalley.calendar;

import java.util.Optional;

import me.bytefox.hearthvalley.book.MayorBook;

/** How the Night of Remembrance looks in the mayor's book. */
public final class RemembranceWords implements HolidayWords {
    /** A candle on the day's page: for whom, who lit it, and where. */
    public record Standing(String name, String by, int x, int y, int z, String dimension) {
    }

    @Override
    public String holiday() {
        return RemembranceDay.HOLIDAY;
    }

    /** After the departed comes whoever lit the candle. */
    @Override
    public boolean own(MayorBook.Past past, String mayor) {
        return HolidayWords.named(past, 1, mayor);
    }

    public static Optional<Standing> standing(MayorBook.Somebody one) {
        // A name could have a semicolon in it, the rest can't.
        String[] parts = one.note().split(";");
        int from = parts.length - 4;
        if (!one.note().startsWith(RemembranceDay.AT) || from < 1) {
            return Optional.empty();
        }
        String by = String.join(";", java.util.Arrays.copyOf(parts, from)).substring(RemembranceDay.AT.length());
        return Optional.of(new Standing(one.name(), by, Integer.parseInt(parts[from]), Integer.parseInt(parts[from + 1]), Integer.parseInt(parts[from + 2]), parts[from + 3]));
    }

    /** What the book's button asks for to take a candle for them; empty for a candle that stands. */
    public static Optional<String> ask(MayorBook.Somebody one) {
        return one.note().startsWith(RemembranceDay.FOR) ? Optional.of(RemembranceDay.TAKE + one.note().substring(RemembranceDay.FOR.length()).replace("*", ""))
                : Optional.empty();
    }

    /** Whether the player has their candle on them. */
    public static boolean held(MayorBook.Somebody one) {
        return one.note().startsWith(RemembranceDay.FOR) && one.note().endsWith("*");
    }
}
