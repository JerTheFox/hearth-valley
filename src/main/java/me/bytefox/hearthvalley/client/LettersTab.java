package me.bytefox.hearthvalley.client;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.letters.LetterPresents;
import me.bytefox.hearthvalley.letters.Letters;
import me.bytefox.hearthvalley.voice.LineBook;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * The letters tab of the mayor's book, laid out like a mail inbox: for each letter its envelope, who it's from and the
 * day, and under it the first words with the present's icon if one came; unread first, newest first. A click opens a
 * letter in its place in the list, with what came with it, and another click closes it.
 */
final class LettersTab implements BookTab {
    private static final ResourceLocation UNREAD = ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "textures/gui/letter_unread.png");
    private static final ResourceLocation READ = ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "textures/gui/letter_read.png");
    private static final int LINE = 11;
    /** From a letter to the next: two lines and a line of room. */
    private static final int ROW = 29;
    /** The envelope's room. */
    private static final int INDENT = 13;
    /** The widest text that still reads well. */
    private static final int WIDEST = 440;
    /** Words beside an item's slot. */
    private static final int BESIDE = 23;

    private final BookState state;
    /** What came with each letter, read once rather than every frame. */
    private final Map<Integer, ItemStack> presents = new HashMap<>();
    /** Unread first as of when the tab was opened: a letter read stays in its place. */
    private List<MayorBook.Letter> order;
    /** The letter open, or -1. */
    private int open = -1;
    private final Scroll scroll = new Scroll();

    LettersTab(BookState state) {
        this.state = state;
        order();
    }

    private void order() {
        order = state.letters().stream().sorted(Comparator.comparing(state::read)).toList();
    }

    @Override
    public Component title() {
        return Component.translatable("hearthvalley.book.letters");
    }

    @Override
    public String help() {
        return "letters";
    }

    @Override
    public ResourceLocation icon() {
        return ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "textures/gui/tab_letters.png");
    }

    @Override
    public boolean fresh() {
        return state.contents.letters().stream().anyMatch(letter -> !state.read(letter));
    }

    @Override
    public void open() {
        open = -1;
        scroll.toTop();
        order();
    }

    private void toggle(MayorBook.Letter letter) {
        open = open == letter.id() ? -1 : letter.id();
        state.read(letter.id());
        MayorBookScreen.turnPage();
    }

    @Override
    public void draw(BookCanvas canvas, SheetLayout sheet) {
        int x = sheet.bodyX();
        int y = sheet.bodyY();
        int width = sheet.bodyWidth();
        canvas.text(title().copy().withStyle(ChatFormatting.BOLD), x, y, BookStyle.INK);
        if (order.isEmpty()) {
            canvas.wrapped(Component.translatable("hearthvalley.book.letters.none").withStyle(ChatFormatting.ITALIC), x, y + 15, width, BookStyle.FADED);
            return;
        }
        if (!state.clearable().isEmpty()) {
            clear(canvas, x + width, y);
        }
        canvas.scrolled(scroll, x, y + 15, width, sheet.bodyHeight() - 15, top -> {
            int at = top + 3;
            for (MayorBook.Letter letter : order) {
                at = letter.id() == open ? opened(canvas, letter, x, at, width) : closed(canvas, letter, x, at, width);
            }
            return at;
        });
    }

    private void clear(BookCanvas canvas, int right, int y) {
        Component words = Component.translatable("hearthvalley.book.letters.clear");
        int width = canvas.font.width(words);
        boolean over = canvas.over(right - width, y - 1, width, LINE);
        canvas.right(words, right, y, over ? BookStyle.TITLE : BookStyle.FADED);
        if (over) {
            canvas.tip(Component.translatable("hearthvalley.book.letters.clear.tip"));
        }
        canvas.onClick(right - width, y - 1, width, LINE, () -> {
            state.clearRead();
            open();
            MayorBookScreen.turnPage();
        });
    }

    private int closed(BookCanvas canvas, MayorBook.Letter letter, int x, int y, int width) {
        if (canvas.visible(y - 3, ROW)) {
            canvas.ground(x - 3, y - 3, width + 6, ROW - 4, false);
            canvas.onClick(x - 3, y - 3, width + 6, ROW - 4, () -> toggle(letter));
            Component when = when(canvas, letter, x, y, width);
            canvas.text(BookStyle.fit(canvas.font, sender(letter), senderRoom(canvas, when, width)), x + INDENT, y, state.read(letter) ? BookStyle.INK : BookStyle.TITLE);
            int textX = x + INDENT;
            ItemStack present = state.taken(letter) ? ItemStack.EMPTY : present(letter);
            if (!present.isEmpty()) {
                canvas.graphics.pose().pushPose();
                canvas.graphics.pose().translate(textX, y + LINE - 1, 0);
                canvas.graphics.pose().scale(0.625f, 0.625f, 1);
                canvas.graphics.renderItem(present, 0, 0);
                canvas.graphics.pose().popPose();
                textX += INDENT;
            }
            // The first words, cut to one line, as a mail list shows a message's start.
            canvas.text(BookStyle.fit(canvas.font, Component.literal(text(letter).getString()), x + width - textX), textX, y + LINE, BookStyle.FADED);
        }
        return y + ROW;
    }

    /** The envelope, and the day on the right. */
    private Component when(BookCanvas canvas, MayorBook.Letter letter, int x, int y, int width) {
        BookStyle.mark(canvas.graphics, state.read(letter) ? READ : UNREAD, x, y - 1);
        MayorBook.Date date = letter.date();
        Component when = date == null ? Component.empty()
                : Component.translatable("hearthvalley.book.letters.when." + CalendarDate.SEASONS[date.season()], date.day());
        canvas.right(when, x + width, y, BookStyle.FADED);
        return when;
    }

    private static int senderRoom(BookCanvas canvas, Component when, int width) {
        return width - INDENT - canvas.font.width(when) - 6;
    }

    /** A letter opened in the list, on a ground of its own: who it's from in full, the text, and what came with it. */
    private int opened(BookCanvas canvas, MayorBook.Letter letter, int x, int y, int width) {
        int height = canvas.measure(at -> content(canvas, letter, x, at, width));
        canvas.graphics.fill(x - 3, y - 4, x + width + 3, y + height + 4, BookStyle.HOVER);
        return content(canvas, letter, x, y, width) + 12;
    }

    private int content(BookCanvas canvas, MayorBook.Letter letter, int x, int y, int width) {
        int left = x + INDENT;
        int room = width - INDENT;
        int top = y;
        Component when = when(canvas, letter, x, y, width);
        y = canvas.wrapped(sender(letter), left, y, senderRoom(canvas, when, width), BookStyle.INK) + 3;
        canvas.onClick(x - 3, top - 4, width + 6, y - top + 3, () -> toggle(letter));
        y = canvas.wrapped(text(letter), left, y, Math.min(room, WIDEST), BookStyle.INK);
        return letter.present().isEmpty() ? y : present(canvas, letter, left, y + 6, room);
    }

    /** What came with the letter: its slot, its name and "Take"; an empty slot once it's taken; a word if it can't be read now. */
    private int present(BookCanvas canvas, MayorBook.Letter letter, int x, int y, int width) {
        ItemStack stack = present(letter);
        boolean taken = state.taken(letter);
        if (stack.isEmpty() && !taken) {
            // Nothing to take now, and nothing lost: the server keeps it in the letter too.
            return canvas.wrapped(Component.translatable("hearthvalley.letters.unreadable").withStyle(ChatFormatting.ITALIC), x, y, width, BookStyle.FADED);
        }
        Component action = Component.translatable(taken ? "hearthvalley.book.letters.taken" : "hearthvalley.book.letters.take");
        int actionWidth = taken ? canvas.font.width(action) : ParchmentButton.width(canvas.font, action);
        BookStyle.slot(canvas.graphics, x, y);
        if (!taken && !stack.isEmpty()) {
            canvas.item(stack, x, y);
            canvas.graphics.renderItemDecorations(canvas.font, stack, x, y);
            if (canvas.over(x, y, 17, 17)) {
                canvas.tip(stack);
            }
        }
        Component name = stack.isEmpty() ? Component.empty() : stack.getHoverName();
        int nameWidth = stack.isEmpty() ? 0 : canvas.font.width(name) + 10;
        int actionX = x + BESIDE;
        int end = y + ParchmentButton.HEIGHT;
        if (BESIDE + nameWidth + actionWidth <= width) {
            canvas.text(name, x + BESIDE, y + 5, taken ? BookStyle.FADED : BookStyle.INK);
            actionX += nameWidth;
        } else {
            // A long name takes its own lines, the button goes under it.
            y = Math.max(end, canvas.wrapped(name, x + BESIDE, y + 5, width - BESIDE, taken ? BookStyle.FADED : BookStyle.INK)) + 3;
            end = y + ParchmentButton.HEIGHT;
        }
        if (taken) {
            canvas.text(action, actionX, y + 5, BookStyle.FADED);
            return end;
        }
        ParchmentButton.draw(canvas.graphics, canvas.font, action, actionX, y, actionWidth, true, canvas.over(actionX, y, actionWidth, ParchmentButton.HEIGHT));
        canvas.onClick(actionX, y, actionWidth, ParchmentButton.HEIGHT, () -> state.take(letter));
        return end;
    }

    /** Who it's from: their name, or "No name"; the player's own present that comes back is from nobody. */
    private static Component sender(MayorBook.Letter letter) {
        if (letter.key().equals(Letters.BACK)) {
            return Component.translatable("hearthvalley.book.letters.back");
        }
        return letter.author().isEmpty() ? Component.translatable("hearthvalley.book.letters.unsigned") : Component.literal(letter.author());
    }

    private static Component text(MayorBook.Letter letter) {
        if (letter.key().equals(Letters.BACK)) {
            return Component.translatable(letter.key(), letter.holiday());
        }
        return letter.holiday().isEmpty() ? LineBook.read(letter.key())
                : LineBook.read(letter.key(), Component.translatable("hearthvalley.holiday." + letter.holiday()));
    }

    /** What came with the letter, read back from the server's words for it; empty for nothing or if it can't be read. */
    private ItemStack present(MayorBook.Letter letter) {
        return presents.computeIfAbsent(letter.id(), id -> {
            var level = Minecraft.getInstance().level;
            if (letter.present().isEmpty() || level == null) {
                return ItemStack.EMPTY;
            }
            return LetterPresents.read(level.registryAccess(), letter.present());
        });
    }
}
