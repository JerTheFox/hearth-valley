package me.bytefox.hearthvalley.calendar;

import java.util.List;
import java.util.Optional;

import me.bytefox.hearthvalley.book.MayorBook;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;

/** How the Gift Exchange looks in the mayor's book. */
public final class ExchangeWords implements HolidayWords {
    /**
     * A colonist on the day's page.
     *
     * @param why    why they are there, the end of {@code hearthvalley.holiday.gift_exchange.why.<…>}
     * @param chosen the mayor's box is for them
     * @param home   what the place is called, a lang key; "" where the box itself stands
     */
    public record Address(String why, boolean chosen, String home, int x, int y, int z, String dimension) {
    }

    /** The day after, while the present waits to be opened. */
    static final String OPENS = "opens";

    /** The holiday the book tells of: today's, or on the day after the Gift Exchange that one, for a mayor whose present waits. */
    public static String told(MayorBook.Calendar calendar) {
        return calendar.holiday().isEmpty() && calendar.festivity() != null ? ExchangeDay.HOLIDAY : calendar.holiday();
    }

    static String note(String why, boolean chosen, String home, GlobalPos at) {
        return String.join(";", why + (chosen ? "*" : ""), home, "" + at.pos().getX(), "" + at.pos().getY(), "" + at.pos().getZ(),
                at.dimension().location().toString());
    }

    public static Optional<Address> address(MayorBook.Somebody one) {
        String[] parts = one.note().split(";");
        return parts.length != 6 ? Optional.empty() : Optional.of(new Address(parts[0].replace("*", ""), parts[0].endsWith("*"), parts[1],
                Integer.parseInt(parts[2]), Integer.parseInt(parts[3]), Integer.parseInt(parts[4]), parts[5]));
    }

    /** What the book's button asks for to take a box for them. */
    public static String ask(int citizen) {
        return ExchangeDay.TAKE + citizen;
    }

    /** Whether the mayor can take a box now, or one for somebody else. */
    public static boolean takes(MayorBook.Festivity today) {
        return List.of("choose", "carry", "fill", "lost").contains(today.state());
    }

    @Override
    public String holiday() {
        return ExchangeDay.HOLIDAY;
    }

    /** With the name of whom the box is for, once there is one. */
    @Override
    public Component task(MayorBook.Festivity today) {
        return Component.translatable("hearthvalley.holiday.gift_exchange." + today.state(),
                today.people().stream().limit(1).map(MayorBook.Somebody::name).toArray());
    }

    /** After the colonist comes the mayor it was from. */
    @Override
    public boolean own(MayorBook.Past past, String mayor) {
        return HolidayWords.named(past, 1, mayor);
    }

    @Override
    public Component note(String note) {
        return Component.translatable("hearthvalley.holiday.gift_exchange.why." + note);
    }
}
