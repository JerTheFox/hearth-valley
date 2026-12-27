package me.bytefox.hearthvalley.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.calendar.ExchangeWords;
import me.bytefox.hearthvalley.calendar.HolidayActivities;
import net.minecraft.ChatFormatting;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

/**
 * A holiday's page in the mayor's book: its name, what the player can do, then what the day brings in the game and what
 * it is about, for the Night of Remembrance the departed by name, for Founding Day the last year and for Year's End
 * this one, and what came of it in the years past.
 */
final class HolidayPage {
    private static final int LINE = 11;
    /** The words after a line's dot. */
    private static final int TEXT = 9;

    private HolidayPage() {
    }

    /** From {@code y} down; where it ends. {@code dated} when nothing beside it says which day it is. */
    static int draw(BookCanvas canvas, String id, MayorBook.Calendar calendar, int x, int y, int width, boolean dated, Runnable back, BookState state,
                    Consumer<String> open) {
        calendar = state.today(calendar);
        y = canvas.link(Component.translatable("hearthvalley.book.album.back"), x, y, width, BookStyle.FADED, back) + 4;
        BookStyle.mark(canvas.graphics, BookStyle.holiday(id), x, y - 1);
        Component name = Component.translatable("hearthvalley.holiday." + id).withStyle(ChatFormatting.BOLD);
        int end = canvas.wrapped(name, x + 12, y, width - 12, BookStyle.INK) + 4;
        MayorBook.Day day = calendar.holidays().stream().filter(h -> h.what().equals(id)).findFirst().orElse(null);
        if (dated && day != null) {
            Component date = Component.translatable("hearthvalley.date." + CalendarDate.SEASONS[day.day() / calendar.seasonDays()],
                    day.day() % calendar.seasonDays() + 1);
            if (12 + canvas.font.width(name) + 8 + canvas.font.width(date) <= width) {
                canvas.right(date, x + width, y, BookStyle.FADED);
            } else {
                canvas.text(date, x + 12, end - 3, BookStyle.FADED);
                end += LINE;
            }
        }
        boolean now = ExchangeWords.told(calendar).equals(id);
        List<MayorBook.Past> results = now ? HolidayToday.results(calendar) : List.of();
        if (now && (calendar.festivity() != null || !results.isEmpty())) {
            y = today(new ColonyPeople(canvas, state, calendar.colonyId(), open), calendar, results, x, end, width) + 5;
        } else {
            y = title(canvas, "todo", todo(id) == null ? null : BookStyle.INK, x, end);
            y = todo(id) == null ? y : canvas.wrapped(todo(id), x, y, width, BookStyle.INK) + 5;
        }
        y = title(canvas, "brings", BookStyle.INK, x, y);
        for (Component fact : facts(id, calendar, results)) {
            canvas.graphics.fill(x + 2, y + 3, x + 4, y + 5, 0xFF000000 | BookStyle.FADED);
            y = canvas.wrapped(fact, x + TEXT, y, width - TEXT, BookStyle.INK) + 2;
        }
        // The almanac's words, once they are written; until then what the day is about.
        String page = "hearthvalley.holiday." + id + ".page";
        y = title(canvas, "about.title", BookStyle.INK, x, y + 3);
        y = canvas.wrapped(Component.translatable(I18n.exists(page) ? page : "hearthvalley.holiday." + id + ".about"), x, y, width, BookStyle.INK) + 5;
        List<MayorBook.Past> past = calendar.past().stream().filter(one -> one.holiday().equals(id) && !results.contains(one)).toList().reversed();
        if (!past.isEmpty()) {
            y = title(canvas, "past", BookStyle.INK, x, y);
            for (MayorBook.Past one : past) {
                y = canvas.wrapped(Component.translatable("hearthvalley.holiday.past.year", one.year(), HolidayToday.remembered(one)),
                        x, y, width, BookStyle.INK) + 2;
            }
        }
        return y;
    }

    /** A bold title; where the words under it go. {@code null} for no title. */
    private static int title(BookCanvas canvas, String words, Integer color, int x, int y) {
        if (color == null) {
            return y;
        }
        canvas.text(Component.translatable("hearthvalley.holiday." + words).withStyle(ChatFormatting.BOLD), x, y, color);
        return y + LINE + 2;
    }

    /** What the player will be able to do on the day; null on a holiday that asks nothing. */
    static Component todo(String id) {
        return HolidayActivities.words(id).todo();
    }

    /** The title over what there is to do: on the day after a holiday that still asks something, "Yesterday". */
    static String now(MayorBook.Calendar calendar) {
        return calendar.holiday().isEmpty() ? "hearthvalley.book.village.yesterday" : "hearthvalley.holiday.now";
    }

    /** What the player can do today with the colonists it is about, and what has come of the day already. */
    private static int today(ColonyPeople people, MayorBook.Calendar calendar, List<MayorBook.Past> results, int x, int y, int width) {
        BookCanvas canvas = people.canvas();
        canvas.text(Component.translatable(now(calendar)).withStyle(ChatFormatting.BOLD), x, y, BookStyle.TITLE);
        y += LINE + 2;
        String mayor = BookState.reader();
        if (calendar.festivity() != null) {
            y = canvas.wrapped(HolidayToday.task(calendar, mayor), x, y, width, BookStyle.INK) + 2;
            y = HolidayToday.people(people, calendar, x + TEXT, y, width - TEXT, true);
            if (calendar.holiday().equals("remembrance")) {
                y = CandlePage.departed(canvas, people.state(), calendar.colonyId(), calendar.festivity(), x + TEXT, y + 2, width - TEXT) + 2;
            }
        }
        // Said above in place of the task.
        MayorBook.Past own = calendar.festivity() == null || !calendar.festivity().state().equals("done") ? null : HolidayToday.done(calendar, mayor).orElse(null);
        for (MayorBook.Past one : results) {
            y = one.equals(own) ? y : canvas.wrapped(HolidayToday.remembered(one), x, y, width, BookStyle.INK) + 2;
        }
        return y;
    }

    /** What the day brings, line by line. */
    private static List<Component> facts(String id, MayorBook.Calendar calendar, List<MayorBook.Past> results) {
        List<Component> facts = new ArrayList<>();
        String own = "hearthvalley.holiday." + id + ".fact";
        if (I18n.exists(own)) {
            facts.add(Component.translatable(own));
        }
        for (int i = 1; I18n.exists(own + "." + i); i++) {
            facts.add(Component.translatable(own + "." + i));
        }
        switch (id) {
            case "remembrance" -> {
                // On the day they are above, each with a candle.
                if (!calendar.holiday().equals(id) || calendar.festivity() == null) {
                    facts.add(calendar.departed().isEmpty() ? Component.translatable("hearthvalley.holiday.remembrance.none")
                            : Component.translatable("hearthvalley.holiday.remembrance.names", String.join(", ", calendar.departed().reversed())));
                }
            }
            case "founding" -> {
                // After the evening the results above have it.
                if (results.stream().noneMatch(one -> one.event().startsWith("founding.year"))) {
                    facts.add(year("hearthvalley.holiday.year.last", calendar.last()));
                }
            }
            default -> {
            }
        }
        return facts;
    }

    private static Component year(String title, MayorBook.Year year) {
        return Component.translatable(title).append(" ").append(Component.translatable("hearthvalley.holiday.year.counts", year.arrived(),
                year.born(), year.died(), year.birthdays(), year.wished(), year.holidays()));
    }
}
