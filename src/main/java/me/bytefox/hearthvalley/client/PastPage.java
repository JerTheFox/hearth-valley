package me.bytefox.hearthvalley.client;

import java.util.function.IntConsumer;

import me.bytefox.hearthvalley.book.ChroniclePages;
import me.bytefox.hearthvalley.book.ChroniclePages.Ask;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.chronicle.Kind;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

/** Draws the past of a colonist, living or not: what happened to them, year by year, with the chronicler's words where there are some. */
final class PastPage {
    /** From here on the day stands before what happened on it, not over it. */
    private static final int WIDE = 230;
    /** The words' line, right of the picture. */
    private static final int INDENT = 13;

    private PastPage() {
    }

    /**
     * From {@code y} down; where it ends.
     *
     * @param open a click on somebody's name in it, by their number in the chronicle
     */
    static int draw(BookCanvas canvas, ChronicleShelf shelf, int number, int x, int y, int width, IntConsumer open) {
        ChroniclePages.Past past = shelf.past(number);
        return past == null ? waiting(canvas, shelf.missing(Ask.PAST, number), x, y, width) : lines(canvas, past, x, header(canvas, past, x, y, width), width, open);
    }

    /** The same without the name, for the page of one who lives here; 0 for one the chronicle doesn't have yet. */
    static int life(BookCanvas canvas, ChronicleShelf shelf, int number, int x, int y, int width, IntConsumer open) {
        if (number == 0) {
            return nothing(canvas, false, x, y, width);
        }
        ChroniclePages.Past past = shelf.past(number);
        return past == null ? waiting(canvas, shelf.missing(Ask.PAST, number), x, y, width) : lines(canvas, past, x, y, width, open);
    }

    private static int nothing(BookCanvas canvas, boolean dead, int x, int y, int width) {
        return canvas.wrapped(Component.translatable(dead ? "hearthvalley.book.chronicle.past.none" : "hearthvalley.book.page.past.none").withStyle(ChatFormatting.ITALIC),
                x, y, width, BookStyle.FADED);
    }

    /** Instead of a page: it is on its way, or there is none. */
    static int waiting(BookCanvas canvas, boolean missing, int x, int y, int width) {
        return canvas.wrapped(missing ? Component.translatable("hearthvalley.book.chronicle.unavailable").withStyle(ChatFormatting.ITALIC)
                : Component.literal("\u2026"), x, y, width, BookStyle.FADED);
    }

    /** The name; for the dead also what they did, their birthday and when they died. */
    private static int header(BookCanvas canvas, ChroniclePages.Past past, int x, int y, int width) {
        y = canvas.wrapped(BookStyle.heading(canvas.font, Component.literal(past.name()), width), x, y, width, BookStyle.TITLE) + 1;
        if (past.dead()) {
            if (!past.job().isEmpty()) {
                y = canvas.wrapped(BookStyle.job(past.job()), x, y, width, BookStyle.FADED);
            }
            if (past.born() != null && known(past.born())) {
                // As on their candle.
                y = canvas.wrapped(Component.translatable("hearthvalley.candle.born", ofSeason(past.born())),
                        x, y, width, BookStyle.FADED);
            }
            y = canvas.wrapped(past.died() == null ? Component.translatable("hearthvalley.book.chronicle.death.unknown")
                    : Component.translatable("hearthvalley.book.chronicle.death", date(past.died())), x, y, width, BookStyle.FADED);
        }
        BookStyle.rule(canvas.graphics, x, y + 2, width);
        return y + 8;
    }

    private static int lines(BookCanvas canvas, ChroniclePages.Past past, int x, int y, int width, IntConsumer open) {
        if (past.lines().isEmpty()) {
            return nothing(canvas, past.dead(), x, y, width);
        }
        // As wide as the longest of them, so that all that happened begins on one line.
        int days = width < WIDE ? 0 : past.lines().stream().mapToInt(line -> canvas.font.width(day(line.date()))).max().orElse(0) + 8;
        int year = 0;
        for (ChroniclePages.Line line : past.lines()) {
            if (line.date().year() != year) {
                y += year == 0 ? 0 : 4;
                year = line.date().year();
                canvas.text(Component.translatable("hearthvalley.book.chronicle.year", year).withStyle(ChatFormatting.BOLD), x, y, BookStyle.INK);
                y += 13;
            }
            y = line(canvas, line, x, y, width, days, open) + 4;
        }
        return y;
    }

    private static int line(BookCanvas canvas, ChroniclePages.Line line, int left, int y, int width, int days, IntConsumer open) {
        Component day = day(line.date());
        BookStyle.mark(canvas.graphics, picture(line.kind()), left + days, y - 1);
        int x = left + days + INDENT;
        int room = left + width - x;
        if (days > 0) {
            canvas.text(day, left, y, BookStyle.FADED);
        } else {
            y = canvas.wrapped(day, x, y, room, BookStyle.FADED);
        }
        y = canvas.people(line.fact(), x, y, room, BookStyle.INK, key -> open.accept(Integer.parseInt(key)));
        if (line.personal()) {
            y = canvas.wrapped(Component.translatable("hearthvalley.book.chronicle.personal"), x, y, room, BookStyle.FADED);
        }
        for (Component words : line.words()) {
            y = canvas.people(words.copy().withStyle(ChatFormatting.ITALIC), x, y, room, BookStyle.FADED, key -> open.accept(Integer.parseInt(key)));
        }
        return y;
    }

    /** Whether there is such a season: a date comes from the server as it is, and a wrong one must not stop the game. */
    private static boolean known(MayorBook.Date date) {
        return date.season() >= 0 && date.season() < CalendarDate.SEASONS.length;
    }

    private static MutableComponent ofSeason(MayorBook.Date date) {
        return Component.translatable("hearthvalley.date." + CalendarDate.SEASONS[date.season()], date.day());
    }

    /** Empty for a day of no season. */
    static Component day(MayorBook.Date date) {
        return known(date) ? BookStyle.capital(ofSeason(date)) : Component.empty();
    }

    /** "spring, day 5, year 3"; of no season only the year */
    static Component date(MayorBook.Date date) {
        Component year = Component.translatable("hearthvalley.book.calendar.year", date.year());
        return known(date) ? ofSeason(date).append(", ").append(year) : year;
    }

    /** What happened, as a picture. */
    static ResourceLocation picture(Kind kind) {
        return switch (kind) {
            case FOUNDED -> BookStyle.holiday("founding");
            case PEOPLE, ARRIVED, HELPED -> BookStyle.picture("village_newcomer");
            case BORN_FIRST, BORN -> BookStyle.picture("village_birth");
            case GREW_UP -> BookStyle.picture("village_grown_up");
            case DIED, DIED_RAID -> BookStyle.picture("village_grief");
            case RETURNED, DEFENDED -> BookStyle.picture("village_care");
            case CANDLE -> BookStyle.holiday("remembrance");
            case FAIR -> BookStyle.titlePicture("fair");
            case TOURNAMENT -> BookStyle.titlePicture("tournament");
            case QUARREL -> BookStyle.picture("village_quarrel");
            case RECONCILED -> BookStyle.picture("kind_reconcile");
            case BEST_FRIEND -> BookStyle.picture("friendship_heart_full");
            case HARD_REQUEST -> BookStyle.picture("village_request");
            // The chronicle itself: who writes it, and how it began.
            default -> BookStyle.picture("letter_read");
        };
    }
}
