package me.bytefox.hearthvalley.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntUnaryOperator;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

/**
 * One frame of the mayor's book. What draws a thing also says here what a click on it does and what its tooltip is, so
 * nothing is laid out twice; a click goes by the frame the player saw.
 */
final class BookCanvas {
    static final int LINE = 10;
    /** One notch of the mouse wheel. */
    private static final int NOTCH = 30;

    private record Box(int x, int y, int width, int height) {
        boolean has(double px, double py) {
            return px >= x && px < x + width && py >= y && py < y + height;
        }
    }

    private record Click(Box box, Runnable action) {
    }

    private record Wheel(Box box, Scroll scroll) {
    }

    final GuiGraphics graphics;
    final Font font;
    final int mouseX;
    final int mouseY;
    private final List<Click> clicks = new ArrayList<>();
    private final List<Wheel> wheels = new ArrayList<>();
    /** The scrolled part being drawn, or null: nothing outside it shows or feels the mouse. */
    private Box clip;
    private List<Component> tip = List.of();
    /** The top of a tooltip kept under what it is about, and the left of one with a place of its own; -1 for one by the mouse. */
    private int tipTop = -1;
    private int tipLeft = -1;
    private ItemStack itemTip = ItemStack.EMPTY;

    BookCanvas(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
        this.graphics = graphics;
        this.font = font;
        this.mouseX = mouseX;
        this.mouseY = mouseY;
    }

    boolean over(int x, int y, int width, int height) {
        return new Box(x, y, width, height).has(mouseX, mouseY) && (clip == null || clip.has(mouseX, mouseY));
    }

    /** Whether any of it shows: a long list skips what doesn't. */
    boolean visible(int y, int height) {
        return clip == null || y < clip.y + clip.height && y + height > clip.y;
    }

    void onClick(int x, int y, int width, int height, Runnable action) {
        int top = clip == null ? y : Math.max(y, clip.y);
        int bottom = clip == null ? y + height : Math.min(y + height, clip.y + clip.height);
        if (bottom > top) {
            clicks.add(new Click(new Box(x, top, width, bottom - top), action));
        }
    }

    void tip(Component... lines) {
        tip = List.of(lines);
        tipTop = -1;
        tipLeft = -1;
    }

    /** A tooltip from {@code top} down, so it doesn't cover the words it is about. */
    void tipBelow(int top, Component... lines) {
        tip(lines);
        tipTop = top;
    }

    /** A tooltip whose words begin at this place, wherever the mouse is. */
    void tipAt(SheetLayout.Spot words, Component... lines) {
        tip(lines);
        tipLeft = words.x();
        tipTop = words.y() - 4;
    }

    /** The whole tooltip of an item, its enchantments too. */
    void tip(ItemStack stack) {
        itemTip = stack;
    }

    void text(Component text, int x, int y, int color) {
        if (visible(y, LINE)) {
            graphics.drawString(font, text, x, y, color, false);
        }
    }

    /** An item in its slot; none while measuring, for a model doesn't mind where nothing shows. */
    void item(ItemStack stack, int x, int y) {
        if (clip == null || clip.width > 0) {
            graphics.renderItem(stack, x, y);
        }
    }

    /** Text that ends at {@code right}. */
    void right(Component text, int right, int y, int color) {
        text(text, right - font.width(text), y, color);
    }

    /** Text over as many lines as it takes; where it ends. */
    int wrapped(Component text, int x, int y, int width, int color) {
        return lines(font.split(text, width), x, y, color, null);
    }

    /** Text that goes somewhere, in the title's colour under the mouse; just text for no action. */
    int link(Component text, int x, int y, int width, int color, Runnable action) {
        return lines(font.split(text, width), x, y, color, action);
    }

    private int lines(List<FormattedCharSequence> lines, int x, int y, int color, Runnable action) {
        int width = lines.stream().mapToInt(font::width).max().orElse(0);
        int height = lines.size() * LINE;
        int ink = action != null && over(x, y - 1, width, height) ? BookStyle.TITLE : color;
        if (action != null) {
            onClick(x, y - 1, width, height, action);
        }
        for (FormattedCharSequence line : lines) {
            if (visible(y, LINE)) {
                graphics.drawString(font, line, x, y, ink, false);
            }
            y += LINE;
        }
        return y;
    }

    /** A colonist's name that leads to their page in {@link #people}; {@code key} is null for one the book doesn't know. */
    static MutableComponent person(String name, String key) {
        return Component.literal(name).withStyle(style -> style.withInsertion(key));
    }

    /** Text over as many lines as it takes in which every {@link #person} is a link; where it ends. */
    int people(Component text, int x, int y, int width, int color, Consumer<String> open) {
        return people(font.split(text, width), x, y, color, open);
    }

    /** The same with {@code taken} pixels of the first line's right end left to something else. */
    int flow(Component text, int x, int y, int width, int taken, int color, Consumer<String> open) {
        List<FormattedText> lines = font.getSplitter().splitLines(text, width - taken, Style.EMPTY);
        if (taken == 0 || lines.size() < 2) {
            return people(text, x, y, taken == 0 ? width : width - taken, color, open);
        }
        List<FormattedText> rest = new ArrayList<>();
        for (FormattedText line : lines.subList(1, lines.size())) {
            if (!rest.isEmpty()) {
                rest.add(FormattedText.of(" "));
            }
            rest.add(line);
        }
        List<FormattedCharSequence> all = new ArrayList<>();
        all.add(Language.getInstance().getVisualOrder(lines.getFirst()));
        all.addAll(font.split(FormattedText.composite(rest), width));
        return people(all, x, y, color, open);
    }

    private int people(List<FormattedCharSequence> lines, int x, int y, int color, Consumer<String> open) {
        if (!visible(y - 1, lines.size() * LINE + 1)) {
            return y + lines.size() * LINE;
        }
        String[] under = {null};
        for (int i = 0; i < lines.size(); i++) {
            int top = y + i * LINE - 1;
            float[] at = {x};
            lines.get(i).accept((index, style, code) -> {
                int left = (int) at[0];
                at[0] += font.getSplitter().stringWidth(FormattedCharSequence.codepoint(code, style));
                String key = style.getInsertion();
                if (key != null) {
                    int letter = (int) Math.ceil(at[0]) - left;
                    onClick(left, top, letter, LINE, () -> open.accept(key));
                    under[0] = over(left, top, letter, LINE) ? key : under[0];
                }
                return true;
            });
        }
        for (FormattedCharSequence line : lines) {
            graphics.drawString(font, (FormattedCharSequence) sink -> line.accept((index, style, code) -> sink.accept(index,
                    under[0] != null && under[0].equals(style.getInsertion()) ? style.withColor(BookStyle.TITLE) : style, code)), x, y, color, false);
            y += LINE;
        }
        return y;
    }

    /** How tall something would be: drawn where nothing shows and nothing feels the mouse. */
    int measure(IntUnaryOperator draw) {
        Box before = clip;
        clip = new Box(0, 0, 0, 0);
        graphics.enableScissor(0, 0, 0, 0);
        int height = draw.applyAsInt(0);
        graphics.disableScissor();
        clip = before;
        return height;
    }

    /** A row's ground under the mouse or when it is the one picked. */
    void ground(int x, int y, int width, int height, boolean picked) {
        if (picked || over(x, y, width, height)) {
            graphics.fill(x, y, x + width, y + height, picked ? BookStyle.SLOT_INSIDE : BookStyle.HOVER);
        }
    }

    /**
     * A part of the book that scrolls with the wheel, with a thin bar on its right when there is more than fits.
     *
     * @param draw draws the content from the height given and says where it ends
     */
    void scrolled(Scroll scroll, int x, int y, int width, int height, IntUnaryOperator draw) {
        clip = new Box(x - 3, y - 1, width + 6, height + 1);
        wheels.add(new Wheel(clip, scroll));
        graphics.enableScissor(clip.x, clip.y, clip.x + clip.width, clip.y + clip.height);
        int start = y - scroll.offset();
        int content = draw.applyAsInt(start) - start;
        graphics.disableScissor();
        clip = null;
        scroll.within(content, height);
        if (content > height) {
            int barX = x + width + 4;
            int bar = Math.max(12, height * height / content);
            int barY = y + (height - bar) * scroll.offset() / (content - height);
            graphics.fill(barX, y, barX + 2, y + height, BookStyle.SLOT_INSIDE);
            graphics.fill(barX, barY, barX + 2, barY + bar, BookStyle.RULE);
        }
    }

    /** The tooltip of what is under the mouse, over everything. */
    void drawTip() {
        if (!itemTip.isEmpty()) {
            graphics.renderTooltip(font, itemTip, mouseX, mouseY);
        } else if (!tip.isEmpty()) {
            // Minecraft draws a tooltip 12 pixels above and to the right of the point it is given, and its frame 4 more.
            graphics.renderComponentTooltip(font, tip, tipLeft < 0 ? tipX() : tipLeft - 12, tipTop < 0 ? mouseY : tipTop + 16);
        }
    }

    /** The mouse, or further left if the tooltip fits on neither side of it: Minecraft would break its lines. */
    private int tipX() {
        int width = tip.stream().mapToInt(font::width).max().orElse(0);
        boolean right = mouseX + width + 16 <= graphics.guiWidth();
        boolean left = mouseX - width - 16 >= 4;
        return right || left ? mouseX : Math.max(-8, graphics.guiWidth() - width - 16);
    }

    /** What was drawn last is on top. */
    boolean clicked(double x, double y) {
        for (Click click : clicks.reversed()) {
            if (click.box.has(x, y)) {
                click.action.run();
                return true;
            }
        }
        return false;
    }

    boolean wheel(double x, double y, double notches) {
        for (Wheel wheel : wheels) {
            if (wheel.box.has(x, y)) {
                wheel.scroll.by((int) Math.round(-notches * NOTCH));
                return true;
            }
        }
        return false;
    }
}
