package me.bytefox.hearthvalley.client;

import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import net.minecraft.network.chat.Component;

/**
 * What the help fills its words with: the book as the server sent it and the player's own settings, so it says what holds
 * in this very game.
 *
 * @param plainClick whether a plain right click opens the talk menu ({@link ClientSettings#SWAP_TALK_CLICK})
 */
record HelpFacts(MayorBook.Contents contents, boolean plainClick) {
    /** What opens the talk menu. */
    Component click() {
        return click(plainClick);
    }

    static Component click(boolean plainClick) {
        return Component.translatable("hearthvalley.help.click." + (plainClick ? "plain" : "shift"));
    }

    /** Whether friendship and cohesion help in the work: the server can turn it off. */
    boolean bonuses() {
        return contents.villages().stream().anyMatch(village -> !village.steps().good().none());
    }

    /** The rules of the requests. */
    MayorBook.Board requests() {
        return contents.requests();
    }

    /** The days in a season; null before the book has a calendar. */
    Integer seasonDays() {
        return contents.calendars().stream().map(MayorBook.Calendar::seasonDays).findFirst().orElse(null);
    }

    /** When the holiday is kept; null while the colony doesn't keep it. */
    Component date(String holiday) {
        for (MayorBook.Calendar calendar : contents.calendars()) {
            for (MayorBook.Day day : calendar.holidays()) {
                if (day.what().equals(holiday)) {
                    return Component.translatable("hearthvalley.date." + CalendarDate.SEASONS[day.day() / calendar.seasonDays()],
                            day.day() % calendar.seasonDays() + 1);
                }
            }
        }
        return null;
    }
}
