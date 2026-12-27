package me.bytefox.hearthvalley.calendar;

import me.bytefox.hearthvalley.book.MayorBook;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/**
 * How a holiday's {@link HolidayActivity} looks in the talk menu and the mayor's book: words only, for the client. What
 * isn't said otherwise goes by the holiday's own lines.
 */
public interface HolidayWords {
    /**
     * A choice in the talk menu, in a row of its own over the usual ones.
     *
     * @param label  on the button
     * @param hint   under the mouse, null for nothing
     * @param over   over the button, null for nothing
     * @param urgent {@code over} in red
     * @param waits  greyed: it can't be made now
     * @param leads  to more choices, with a way back
     */
    record Choice(Component label, Component hint, Component over, boolean urgent, boolean waits, boolean leads) {
        static Choice of(Component label, Component hint) {
            return new Choice(label, hint, null, false, false, false);
        }

        /**
         * One of {@link HolidayActivity#choice}: the colonist's name, and over it their kind, a quarrel in red.
         *
         * @param lines  what the lines of the kinds begin with, their hints ending in {@code .tip}
         * @param hinted whether there are hints
         */
        static Choice of(String option, String lines, boolean hinted) {
            String[] parts = option.split(":", 4);
            if (parts.length < 4) {
                return of(Component.literal(option), null);
            }
            String kind = lines + parts[2];
            return new Choice(Component.literal(parts[3]), hinted ? Component.translatable(kind + ".tip") : null, Component.translatable(kind),
                    parts[2].equals(HolidayPeople.QUARREL), false, false);
        }
    }

    /** The holiday, by id. */
    String holiday();

    /** What there will be to do on the day, for the holiday's page; null for nothing. */
    default Component todo() {
        return Component.translatable("hearthvalley.holiday." + holiday() + ".todo");
    }

    /** What there is to do today, in a sentence. */
    default Component task(MayorBook.Festivity today) {
        return Component.translatable("hearthvalley.holiday." + holiday() + "." + today.state());
    }

    /** Whether what came of the holiday is this mayor's: what they see instead of the task; the whole colony's is everyone's. */
    default boolean own(MayorBook.Past past, String mayor) {
        return true;
    }

    /** What came of it, as the news tell it. */
    default Component news(MayorBook.Past past) {
        return Component.translatable("hearthvalley.feed.holiday." + past.event(), past.names().toArray());
    }

    /** What a colonist it is about has to do with it, from {@link MayorBook.Somebody#note}; null for no words, only the name and the place. */
    default Component note(String note) {
        return Component.translatable(note);
    }

    /** Whether the page says what the colonists it is about work as. */
    default boolean trade() {
        return false;
    }

    /** How the menu shows this option; null if it isn't the holiday's. */
    default Choice choice(String option) {
        return null;
    }

    /** A hint of two lines, the second grey. */
    static Component hint(Component first, String more, Object... args) {
        return first.copy().append("\n").append(Component.translatable(more, args).withStyle(ChatFormatting.GRAY));
    }

    /** Whether this mayor is the one at this place among the names of what came of it. */
    static boolean named(MayorBook.Past past, int at, String mayor) {
        return past.names().size() > at && past.names().get(at).equals(mayor);
    }
}
