package me.bytefox.hearthvalley.client;

import java.util.function.Consumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

/** The field that narrows the list of colonists: a magnifying glass, the words, and a cross to clear them. */
final class SearchField {
    static final int HEIGHT = 13;
    /** The least width the hint fits in, in both languages. */
    static final int MIN_WIDTH = 120;
    static final int MAX_WIDTH = 170;
    private static final int TEXT = 14;
    private static final int CROSS = 14;

    private final Component hint;
    private final EditBox box;
    private final Consumer<EditBox> focus;
    private String words = "";

    /**
     * @param focus   gives the field the keyboard
     * @param changed what to do when the words change
     */
    SearchField(Consumer<EditBox> focus, Runnable changed) {
        this("hearthvalley.book.search", focus, changed);
    }

    /** @param hint the key of what can be looked for */
    SearchField(String hint, Consumer<EditBox> focus, Runnable changed) {
        this.hint = Component.translatable(hint);
        this.focus = focus;
        box = new EditBox(Minecraft.getInstance().font, 0, 0, MIN_WIDTH, 9, this.hint);
        box.setBordered(false);
        box.setTextShadow(false);
        box.setTextColor(BookStyle.INK);
        box.setMaxLength(40);
        box.setResponder(value -> {
            // The box says so when only its cursor moves too.
            if (!value.equals(words)) {
                words = value;
                changed.run();
            }
        });
    }

    String words() {
        return words;
    }

    void clear() {
        box.setValue("");
    }

    void draw(BookCanvas canvas, int x, int y, int width) {
        GuiGraphics graphics = canvas.graphics;
        boolean used = box.isFocused() || !words.isEmpty();
        graphics.fill(x, y, x + width, y + HEIGHT, used ? BookStyle.FRAME : BookStyle.RULE);
        graphics.fill(x + 1, y + 1, x + width - 1, y + HEIGHT - 1, used ? BookStyle.PAPER : BookStyle.SLOT_INSIDE);
        glass(graphics, x + 4, y + 3);
        box.setX(x + TEXT);
        box.setY(y + 3);
        box.setWidth(width - TEXT - CROSS);
        canvas.onClick(x, y, width, HEIGHT, () -> {
            focus.accept(box);
            box.onClick(canvas.mouseX, canvas.mouseY);
        });
        if (!used) {
            canvas.text(BookStyle.fit(canvas.font, hint, width - TEXT - 4), x + TEXT, y + 3, BookStyle.FADED);
            return;
        }
        box.render(graphics, canvas.mouseX, canvas.mouseY, 0);
        if (!words.isEmpty()) {
            int crossX = x + width - CROSS;
            boolean over = canvas.over(crossX, y, CROSS, HEIGHT);
            BookStyle.cross(graphics, crossX + 4, y + 4, over ? BookStyle.TITLE : BookStyle.FADED);
            canvas.onClick(crossX, y, CROSS, HEIGHT, () -> {
                clear();
                focus.accept(box);
            });
        }
    }

    private static void glass(GuiGraphics graphics, int x, int y) {
        int color = 0xFF000000 | BookStyle.FADED;
        graphics.renderOutline(x, y, 5, 5, color);
        graphics.fill(x + 5, y + 5, x + 6, y + 6, color);
        graphics.fill(x + 6, y + 6, x + 7, y + 7, color);
    }
}
