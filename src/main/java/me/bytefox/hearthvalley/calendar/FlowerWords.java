package me.bytefox.hearthvalley.calendar;

import me.bytefox.hearthvalley.book.MayorBook;
import net.minecraft.network.chat.Component;

/** How the Flower Festival's bouquet looks in the talk menu and the mayor's book. */
final class FlowerWords implements HolidayWords {
    private static final String MENU = "hearthvalley.menu.bouquet";

    @Override
    public String holiday() {
        return FlowerDay.HOLIDAY;
    }

    /** After the two of the bouquet comes whoever carried it. */
    @Override
    public boolean own(MayorBook.Past past, String mayor) {
        return HolidayWords.named(past, 2, mayor);
    }

    @Override
    public Choice choice(String option) {
        if (option.equals(FlowerDay.BOUQUET)) {
            return new Choice(Component.translatable(MENU), HolidayWords.hint(Component.translatable(MENU + ".tip"), MENU + ".tip.more"),
                    null, false, false, true);
        }
        if (option.startsWith(FlowerDay.BOUQUET_GIVE)) {
            return Choice.of(Component.translatable(MENU + ".give"),
                    Component.translatable(MENU + ".give.from", option.substring(FlowerDay.BOUQUET_GIVE.length())));
        }
        if (option.startsWith(FlowerDay.BOUQUET_MISSING)) {
            String from = option.substring(FlowerDay.BOUQUET_MISSING.length());
            return new Choice(Component.translatable(MENU + ".give"), HolidayWords.hint(Component.translatable(MENU + ".missing"),
                    MENU + ".missing." + (from.isEmpty() ? "anyone" : "from"), from), null, false, true, false);
        }
        if (option.equals(FlowerDay.BOUQUET_LOST)) {
            return Choice.of(Component.translatable(MENU + ".lost"), Component.translatable(MENU + ".lost.tip"));
        }
        if (option.startsWith(FlowerDay.BOUQUET_FOR)) {
            return Choice.of(option, MENU + ".for.", true);
        }
        return null;
    }
}
