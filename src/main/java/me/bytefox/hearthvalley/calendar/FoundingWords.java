package me.bytefox.hearthvalley.calendar;

import java.util.regex.Pattern;

import me.bytefox.hearthvalley.book.MayorBook;
import net.minecraft.network.chat.Component;

/** How helping a newcomer on Founding Day looks in the talk menu and the mayor's book. */
final class FoundingWords implements HolidayWords {
    private static final String MENU = "hearthvalley.menu.founding.";

    @Override
    public String holiday() {
        return FoundingDay.HOLIDAY;
    }

    /** With the names of those it is about: the helper, the newcomer. */
    @Override
    public Component task(MayorBook.Festivity today) {
        return Component.translatable("hearthvalley.holiday.founding." + today.state(), today.people().stream().map(MayorBook.Somebody::name).toArray());
    }

    /** After the two comes whoever brought them together; the year is nobody's own. */
    @Override
    public boolean own(MayorBook.Past past, String mayor) {
        return !past.event().startsWith("founding.year") && HolidayWords.named(past, 2, mayor);
    }

    /** "Farmer, here since autumn, no friends yet". */
    @Override
    public boolean trade() {
        return true;
    }

    @Override
    public Component note(String note) {
        String[] parts = note.split(Pattern.quote(FoundingDay.WITH));
        if (parts.length < 2) {
            return Component.translatable(note);
        }
        return Component.translatable(parts[0], parts[1].equals("0") ? Component.translatable("hearthvalley.holiday.founding.friends.none")
                : Component.translatable("hearthvalley.holiday.founding.friends", parts[1]));
    }

    @Override
    public Choice choice(String option) {
        if (option.equals(FoundingDay.HELP) || option.equals(FoundingDay.FRIENDS)) {
            return new Choice(Component.translatable("hearthvalley.menu." + option), HolidayWords.hint(
                    Component.translatable("hearthvalley.menu." + option + ".tip"), MENU + "tip.more"), null, false, false, true);
        }
        if (option.startsWith(FoundingDay.AGREE) || option.startsWith(FoundingDay.INTRODUCE)) {
            int name = option.indexOf(':');
            return Choice.of(Component.translatable("hearthvalley.menu." + option.substring(0, name), option.substring(name + 1)),
                    Component.translatable(MENU + "agree.tip"));
        }
        if (option.startsWith(FoundingDay.ASK)) {
            return Choice.of(option, MENU + "ask.", true);
        }
        return null;
    }
}
