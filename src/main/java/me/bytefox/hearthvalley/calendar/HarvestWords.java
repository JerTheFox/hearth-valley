package me.bytefox.hearthvalley.calendar;

import me.bytefox.hearthvalley.book.MayorBook;
import net.minecraft.network.chat.Component;

/** How the Harvest Festival's treats look in the talk menu and the mayor's book. */
final class HarvestWords implements HolidayWords {
    private static final String MENU = "hearthvalley.menu.harvest";

    @Override
    public String holiday() {
        return HarvestDay.HOLIDAY;
    }

    /** After the two who shared comes whoever treated them. */
    @Override
    public boolean own(MayorBook.Past past, String mayor) {
        return HolidayWords.named(past, 2, mayor);
    }

    @Override
    public Choice choice(String option) {
        if (option.startsWith(HarvestDay.TREAT)) {
            return new Choice(food(option), HolidayWords.hint(Component.translatable(MENU + ".tip"), MENU + ".tip.more"), null, false, false, true);
        }
        if (option.startsWith(HarvestDay.NOBODY)) {
            return waits(food(option), "nobody");
        }
        if (option.equals(HarvestDay.NO_FOOD)) {
            return waits(Component.translatable(MENU), "food");
        }
        if (option.equals(HarvestDay.ALREADY)) {
            return waits(Component.translatable(MENU), "already");
        }
        if (option.startsWith(HarvestDay.WITH)) {
            return Choice.of(option, MENU + ".with.", false);
        }
        return null;
    }

    private static Choice waits(Component label, String why) {
        return new Choice(label, Component.translatable(MENU + "." + why), null, false, true, false);
    }

    /** "Treat: Bread". */
    private static Component food(String option) {
        return Component.translatable(MENU + ".to", Component.translatable(option.substring(option.indexOf(':') + 1)));
    }
}
