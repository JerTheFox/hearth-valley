package me.bytefox.hearthvalley.client;

import me.bytefox.hearthvalley.client.HelpSections.Entry;
import me.bytefox.hearthvalley.client.HelpSections.Section;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Draws the help of the mayor's book: the question mark in the sheet's corner, the sections by name and the open one. */
final class HelpPage {
    /** The mark's plate: in the margin right of the body and over it, so it covers nothing on any tab. */
    private static final int PLATE = 10;
    /** The words' line: right of the pictures, also where there is none. */
    private static final int INDENT = 14;
    private static final int BETWEEN_SECTIONS = 10;

    private HelpPage() {
    }

    static void mark(BookCanvas canvas, SheetLayout sheet, BookHelp help, Runnable press) {
        GuiGraphics graphics = canvas.graphics;
        int x = sheet.left() + sheet.width() - SheetLayout.BORDER - PLATE;
        int y = sheet.top() + SheetLayout.BORDER;
        boolean over = canvas.over(x, y, PLATE, PLATE);
        if (help.glows() || help.open() || over) {
            graphics.fill(x, y, x + PLATE, y + PLATE - 1, help.glows() ? BookStyle.DAY_TODAY : over ? BookStyle.HOVER : BookStyle.SLOT_INSIDE);
        }
        canvas.text(Component.literal("?"), x + 3, y + 1, over || help.open() ? BookStyle.TITLE : help.glows() ? BookStyle.NEW_SHADE : BookStyle.FADED);
        if (over && help.glows()) {
            canvas.tipBelow(y + PLATE, Component.translatable("hearthvalley.help.title"), Component.translatable("hearthvalley.help.first").withStyle(ChatFormatting.GRAY));
        } else if (over) {
            canvas.tipBelow(y + PLATE, Component.translatable("hearthvalley.help." + (help.open() ? "close" : "title")));
        }
        canvas.onClick(x, y, PLATE, PLATE, press);
    }

    static void draw(BookCanvas canvas, SheetLayout sheet, BookHelp help, HelpFacts facts) {
        int x = sheet.bodyX();
        int width = sheet.bodyWidth();
        int y = sections(canvas, help, x, sheet.bodyY(), width);
        BookStyle.rule(canvas.graphics, x, y, width);
        y += 6;
        canvas.scrolled(help.scroll(), x, y, width, sheet.bodyY() + sheet.bodyHeight() - y, from -> {
            int at = from;
            for (Entry entry : help.section().entries()) {
                at = entry(canvas, entry, facts, x, at, width, at == from);
            }
            return at;
        });
    }

    /** The sections' names in a line, or in two on a narrow sheet; where they end. */
    private static int sections(BookCanvas canvas, BookHelp help, int left, int y, int width) {
        int x = left;
        for (Section section : HelpSections.ALL) {
            int name = canvas.font.width(section.title());
            if (x > left && x + name > left + width) {
                x = left;
                y += BookCanvas.LINE + 3;
            }
            if (section == help.section()) {
                canvas.text(section.title(), x, y, BookStyle.TITLE);
                canvas.graphics.fill(x, y + 9, x + name - 1, y + 10, 0xFF000000 | BookStyle.TITLE);
            } else {
                canvas.link(section.title(), x, y, name, BookStyle.FADED, () -> {
                    help.turnTo(section);
                    MayorBookScreen.turnPage();
                });
            }
            x += name + BETWEEN_SECTIONS;
        }
        return y + BookCanvas.LINE + 3;
    }

    private static int entry(BookCanvas canvas, Entry entry, HelpFacts facts, int left, int y, int full, boolean first) {
        Component title = entry.title().of(facts);
        Component words = entry.words().of(facts);
        if (title == null && words == null) {
            return y;
        }
        // A heading of its own stands off what is over it.
        y += words == null && !first ? 4 : 0;
        if (entry.picture() != null) {
            picture(canvas.graphics, entry.picture(), left, y - 1);
        }
        int x = left + indent(entry, facts);
        int width = left + full - x;
        if (title != null) {
            y = title(canvas, title, entry.note().of(facts), x, y, width) + 1;
        }
        return (words == null ? y : canvas.wrapped(words, x, y, width, BookStyle.INK)) + 3;
    }

    /** Everything said starts on one line, with a picture or without; only a heading stands left of it, over the pictures. */
    static int indent(Entry entry, HelpFacts facts) {
        return entry.words().of(facts) == null ? 0 : INDENT;
    }

    /** In bold, with the note at the end of the line if it fits, or under it. */
    private static int title(BookCanvas canvas, Component title, Component note, int x, int y, int width) {
        Component bold = title.copy().withStyle(ChatFormatting.BOLD);
        int end = canvas.wrapped(bold, x, y, width, BookStyle.INK);
        if (note == null) {
            return end;
        }
        if (canvas.font.width(bold) + 8 + canvas.font.width(note) <= width) {
            canvas.right(note, x + width, y, BookStyle.FADED);
            return end;
        }
        return canvas.wrapped(note, x, end, width, BookStyle.FADED);
    }

    private static void picture(GuiGraphics graphics, String name, int x, int y) {
        if (name.startsWith(HelpSections.NEED)) {
            BookStyle.need(graphics, name.substring(HelpSections.NEED.length()), x, y);
        } else {
            BookStyle.mark(graphics, BookStyle.picture(name), x, y);
        }
    }
}
