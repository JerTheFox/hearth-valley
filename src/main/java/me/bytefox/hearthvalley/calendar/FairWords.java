package me.bytefox.hearthvalley.calendar;

import me.bytefox.hearthvalley.book.MayorBook;
import net.minecraft.network.chat.Component;

/** How the Summer Fair's Craftsperson of the Year looks in the talk menu and the mayor's book: one for the whole colony. */
final class FairWords implements HolidayWords {
    @Override
    public String holiday() {
        return FairDay.HOLIDAY;
    }

    @Override
    public Component task(MayorBook.Festivity today) {
        return today.state().equals("choose")
                ? Component.translatable("hearthvalley.book.village.fair.choose." + Math.min(FairDay.NOMINEES, today.people().size()))
                : HolidayWords.super.task(today);
    }

    /** The winner and the mayor, without the trade and the reason between them. */
    @Override
    public Component news(MayorBook.Past past) {
        return past.event().equals("fair.won") || past.event().equals("fair.alone")
                ? Component.translatable("hearthvalley.feed.holiday.fair.won", past.names().get(0), past.names().size() > 3 ? past.names().get(3) : "")
                : HolidayWords.super.news(past);
    }

    /** "Farmer, new to the village". */
    @Override
    public boolean trade() {
        return true;
    }

    @Override
    public Choice choice(String option) {
        if (!option.startsWith(FairDay.BEST)) {
            return null;
        }
        String percent = option.substring(FairDay.BEST.length()).replace(FairDay.JOBLESS, "");
        String tip = "hearthvalley.menu.fair.best.tip";
        return Choice.of(Component.translatable("hearthvalley.menu.fair.best"),
                HolidayWords.hint(Component.translatable(tip + (percent.equals("0") ? ".title" : option.endsWith(FairDay.JOBLESS) ? ".jobless" : ""), percent),
                        tip + ".more"));
    }
}
