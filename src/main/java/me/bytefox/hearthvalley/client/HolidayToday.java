package me.bytefox.hearthvalley.client;

import java.util.List;
import java.util.Optional;

import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.ExchangeWords;
import me.bytefox.hearthvalley.calendar.HolidayActivities;
import me.bytefox.hearthvalley.calendar.HolidayWords;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

/**
 * Today's holiday for the mayor who reads the book: what they can do, or what came of it once they have, and the
 * colonists it is about. The same on the village page and on the holiday's own.
 */
final class HolidayToday {
    private HolidayToday() {
    }

    /** What there is to do or what came of it, in a sentence; null on a holiday that asks nothing. */
    static Component task(MayorBook.Calendar calendar, String mayor) {
        MayorBook.Festivity festivity = calendar.festivity();
        if (festivity == null) {
            return null;
        }
        HolidayWords words = HolidayActivities.words(ExchangeWords.told(calendar));
        if (festivity.state().equals("done")) {
            // Without a record of it the holiday itself will do.
            return done(calendar, mayor).map(words::news)
                    .orElseGet(() -> Component.translatable("hearthvalley.feed.holiday." + ExchangeWords.told(calendar)));
        }
        return words.task(festivity);
    }

    /** What the chronicle has of today's holiday this year. */
    static List<MayorBook.Past> results(MayorBook.Calendar calendar) {
        return calendar.date() == null ? List.of() : calendar.past().stream()
                .filter(one -> one.holiday().equals(ExchangeWords.told(calendar)) && one.year() == calendar.date().year()).toList();
    }

    /** This mayor's own part in it, or whoever's it was where there is one for the colony. */
    static Optional<MayorBook.Past> done(MayorBook.Calendar calendar, String mayor) {
        HolidayWords words = HolidayActivities.words(ExchangeWords.told(calendar));
        return results(calendar).stream().filter(one -> words.own(one, mayor))
                // Oldest first: held twice in a year by a command, the last one counts.
                .reduce((before, after) -> after);
    }

    /** It with all that is remembered: a trade or a reason among the names is a translation key. */
    static Component remembered(MayorBook.Past past) {
        String own = "hearthvalley.holiday.past." + past.event();
        return Component.translatable(I18n.exists(own) ? own : "hearthvalley.feed.holiday." + past.event(),
                past.names().stream().map(word -> I18n.exists(word) ? Component.translatable(word) : Component.literal(word)).toArray());
    }

    /** The colonists it is about, each a link to their page, with where they are, and under it what they have to do with it; {@code buttons} on the holiday's own page. */
    static int people(ColonyPeople people, MayorBook.Calendar calendar, int x, int y, int width, boolean buttons) {
        if (ExchangeWords.told(calendar).equals("remembrance")) {
            return CandlePage.standing(people.canvas(), calendar.festivity(), x, y, width);
        }
        if (ExchangeWords.told(calendar).equals("gift_exchange")) {
            return ExchangePage.people(people, calendar, x, y, width, buttons);
        }
        for (MayorBook.Somebody one : calendar.festivity().people()) {
            if (!one.note().isEmpty()) {
                y = person(people, one, HolidayActivities.words(ExchangeWords.told(calendar)), x, y + 2, width) + 2;
            }
        }
        return y;
    }

    private static int person(ColonyPeople people, MayorBook.Somebody one, HolidayWords words, int x, int y, int width) {
        BookCanvas canvas = people.canvas();
        List<Integer> who = List.of(one.citizenId());
        MayorBook.Friend friend = people.state().person(people.colony(), one.citizenId());
        if (friend == null) {
            y = canvas.wrapped(Component.literal(one.name()), x, y, width, BookStyle.INK);
        }
        int places = people.placesWidth(who);
        boolean beside = friend != null && canvas.font.width(friend.name()) + 10 + places <= width;
        if (beside) {
            people.places(who, x + width - places, y, places);
        }
        y = people.names(who, x, y, width);
        // The trade first, then why them: "Farmer, new to the village".
        Component why = words.note(one.note());
        if (why == null) {
            return beside ? y : people.places(who, x, y, width);
        }
        Component about = words.trade() && friend != null && !friend.jobKey().isEmpty()
                ? Component.empty().append(BookStyle.job(friend.jobKey())).append(", ").append(why) : why;
        y = canvas.wrapped(about, x, y, width, BookStyle.FADED);
        return beside ? y : people.places(who, x, y, width);
    }
}
