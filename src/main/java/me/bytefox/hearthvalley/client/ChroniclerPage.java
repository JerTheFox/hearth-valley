package me.bytefox.hearthvalley.client;

import java.util.List;
import java.util.function.Consumer;

import me.bytefox.hearthvalley.book.Chroniclers;
import me.bytefox.hearthvalley.book.Chroniclers.Writer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * The choice of a chronicler in the chronicle's place: the colony's grown-ups on the left, whoever has lived there longest
 * first; how the one picked writes, and the button that hands the chronicle to them, on the right. A narrow sheet has one
 * of the two at a time.
 */
final class ChroniclerPage {
    private static final int LINE = BookCanvas.LINE;
    /** One of them in the list: the name, and the job and character under it. */
    private static final int ROW = 25;
    private static final int STEP = ROW + 1;

    private final ChroniclerChoice choice;
    private final Consumer<EditBox> focus;
    private final SearchField search;
    private final Scroll list = new Scroll();
    private final Scroll detail = new Scroll();
    /** Those the search leaves, and the page they are of; null to work out again. */
    private List<Writer> found;
    private Chroniclers.Page of;
    /** Whoever writes now is to be scrolled into view. */
    private boolean reveal;
    /** On a narrow sheet: the one picked is before the player, not the list. */
    private boolean reading;
    private boolean narrow;

    ChroniclerPage(ChroniclerChoice choice, Consumer<EditBox> focus) {
        this.choice = choice;
        this.focus = focus;
        search = new SearchField("hearthvalley.book.chronicler.search", focus, () -> {
            found = null;
            list.toTop();
        });
    }

    void open() {
        search.clear();
        list.toTop();
        detail.toTop();
        found = null;
        reveal = true;
        reading = false;
        choice.open();
    }

    /** One step back within the choice; false if there is none, and the choice is to be closed. */
    boolean back() {
        if (narrow && reading) {
            reading = false;
            return true;
        }
        return false;
    }

    /** Esc clears the search before it leads back. */
    boolean escape() {
        if (!(narrow && reading) && !search.words().isEmpty()) {
            search.clear();
            focus.accept(null);
            return true;
        }
        return back();
    }

    /** From {@code y} down; false once the chronicle has been handed over, and there is nothing more to choose. */
    boolean draw(BookCanvas canvas, SheetLayout sheet, int y, int height) {
        if (choice.done()) {
            return false;
        }
        int x = sheet.bodyX();
        int width = sheet.bodyWidth();
        narrow = !sheet.split();
        Chroniclers.Page page = choice.page();
        if (page == null) {
            PastPage.waiting(canvas, choice.missing(), x, y, width);
        } else if (choice.picked() == null) {
            canvas.wrapped(Component.translatable("hearthvalley.book.chronicle.nobody").withStyle(ChatFormatting.ITALIC), x, y, width, BookStyle.FADED);
        } else if (!narrow) {
            people(canvas, page, x, y, SheetLayout.LIST, height);
            int line = x + SheetLayout.LIST + 11;
            canvas.graphics.fill(line, y, line + 1, y + height, BookStyle.RULE);
            detail(canvas, sheet.detailX(), y, sheet.detailWidth(), height);
        } else if (reading) {
            detail(canvas, x, y, width, height);
        } else {
            people(canvas, page, x, y, width, height);
        }
        return true;
    }

    private void people(BookCanvas canvas, Chroniclers.Page page, int x, int y, int width, int height) {
        if (found == null || of != page) {
            of = page;
            found = ChroniclerChoice.found(page.writers(), search.words());
        }
        search.draw(canvas, x, y - 1, width);
        int below = y + SearchField.HEIGHT + 4;
        if (!found.isEmpty()) {
            canvas.text(BookStyle.fit(canvas.font, Component.translatable("hearthvalley.book.search.found", found.size()).append(" \u00b7 ")
                    .append(Component.translatable("hearthvalley.book.chronicler.order")), width), x, below, BookStyle.FADED);
            below += LINE + 3;
        }
        int top = below;
        int room = y + height - top;
        if (reveal) {
            reveal = false;
            list.reveal(Math.max(0, found.indexOf(choice.picked())) * STEP, found.size() * STEP, room);
        }
        canvas.scrolled(list, x, top, width, room, from -> {
            if (found.isEmpty()) {
                return canvas.wrapped(Component.translatable("hearthvalley.book.chronicler.search.none").withStyle(ChatFormatting.ITALIC), x, from, width, BookStyle.FADED);
            }
            int at = from;
            for (Writer one : found) {
                if (canvas.visible(at, ROW)) {
                    row(canvas, one, x, at, width);
                }
                at += STEP;
            }
            return at;
        });
    }

    private void row(BookCanvas canvas, Writer one, int x, int y, int width) {
        boolean picked = one.number() == choice.picked().number();
        canvas.ground(x, y, width, ROW, picked);
        Component since = since(one);
        canvas.right(since, x + width - 4, y + 3, BookStyle.FADED);
        canvas.text(BookStyle.fit(canvas.font, Component.literal(one.name()), width - 14 - canvas.font.width(since)), x + 4, y + 3,
                picked ? BookStyle.TITLE : BookStyle.INK);
        canvas.text(BookStyle.fit(canvas.font, about(one), width - 8), x + 4, y + 14, BookStyle.FADED);
        canvas.onClick(x, y, width, ROW, () -> {
            choice.pick(one);
            detail.toTop();
            reading = true;
            focus.accept(null);
            MayorBookScreen.turnPage();
        });
    }

    private static Component since(Writer one) {
        return one.year() == 0 ? Component.empty() : Component.translatable("hearthvalley.book.chronicler.since", one.year());
    }

    /** The job, if they have one, and the character. */
    private static MutableComponent about(Writer one) {
        MutableComponent about = Component.empty();
        if (!one.job().isEmpty()) {
            about.append(BookStyle.job(one.job())).append(" \u00b7 ");
        }
        return about.append(ChroniclerChoice.character(one));
    }

    private void detail(BookCanvas canvas, int x, int y, int width, int height) {
        Writer one = choice.picked();
        canvas.scrolled(detail, x, y, width, height, top -> {
            int at = canvas.wrapped(BookStyle.heading(canvas.font, Component.literal(one.name()), width), x, top, width, BookStyle.TITLE) + 1;
            MutableComponent about = about(one);
            if (one.year() > 0) {
                about.append(" \u00b7 ").append(since(one));
            }
            at = canvas.wrapped(about, x, at, width, BookStyle.FADED) + 2;
            BookStyle.rule(canvas.graphics, x, at, width);
            at = canvas.wrapped(Component.translatable("hearthvalley.book.chronicler.sample"), x, at + 6, width, BookStyle.FADED) + 2;
            at = canvas.wrapped(one.sample(), x, at, width, BookStyle.INK) + 8;
            return end(canvas, x, at, width);
        });
    }

    /** The button, or why there is none. */
    private int end(BookCanvas canvas, int x, int y, int width) {
        ChroniclerChoice.End end = choice.end();
        if (end != ChroniclerChoice.End.HAND) {
            return canvas.wrapped(Component.translatable("hearthvalley.book.chronicler." + switch (end) {
                case NOW -> "now";
                case GONE -> "gone";
                case CHILD -> "child";
                default -> "rights";
            }), x, y, width, end == ChroniclerChoice.End.GONE || end == ChroniclerChoice.End.CHILD ? BookStyle.INK : BookStyle.FADED);
        }
        Component hand = Component.translatable("hearthvalley.book.chronicler.hand");
        int button = ParchmentButton.width(canvas.font, hand);
        boolean ready = !choice.waiting();
        ParchmentButton.draw(canvas.graphics, canvas.font, hand, x, y, button, ready, canvas.over(x, y, button, ParchmentButton.HEIGHT));
        if (ready) {
            canvas.onClick(x, y, button, ParchmentButton.HEIGHT, choice::hand);
        }
        return canvas.wrapped(Component.translatable("hearthvalley.book.chronicler.kept"), x, y + ParchmentButton.HEIGHT + 4, width, BookStyle.FADED);
    }
}
