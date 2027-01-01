package me.bytefox.hearthvalley.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/**
 * The bar of the cohesion, as wide as there is room: a picture's two ends with its middle between them over and over, the
 * last time cut off at the right end. The empty one is drawn whole, and over it as much of the filled one as there is.
 */
final class CohesionBar {
    static final int HEIGHT = 7;
    private static final int PICTURE = 32;
    private static final int END = 4;
    private static final int MIDDLE = PICTURE - 2 * END;
    private static final ResourceLocation EMPTY = BookStyle.picture("cohesion_bar_empty");
    private static final ResourceLocation FULL = BookStyle.picture("cohesion_bar_full");
    /** For a village that works slower. */
    private static final ResourceLocation LOW = BookStyle.picture("cohesion_bar_low");

    /** Columns of the picture beginning with {@code from}, drawn at {@code x} of the bar. */
    record Piece(int x, int from, int width) {
    }

    private CohesionBar() {
    }

    /** How far along the bar a number from 1 to 99 is. */
    static int step(int width, int at) {
        return 1 + Math.round((width - 2) * at / 100f);
    }

    /** How many columns are filled: none at 0, at 100 all of them with the right end. */
    static int filled(int width, int cohesion) {
        return cohesion <= 0 ? 0 : cohesion >= 100 ? width : step(width, cohesion);
    }

    /** What the first {@code shown} columns of a bar this wide are made of. */
    static List<Piece> pieces(int width, int shown) {
        List<Piece> pieces = new ArrayList<>();
        int right = width - END;
        add(pieces, 0, 0, END, shown);
        for (int x = END; x < right; x += MIDDLE) {
            add(pieces, x, END, Math.min(MIDDLE, right - x), shown);
        }
        add(pieces, right, PICTURE - END, END, shown);
        return pieces;
    }

    private static void add(List<Piece> pieces, int x, int from, int width, int shown) {
        if (x < shown) {
            pieces.add(new Piece(x, from, Math.min(width, shown - x)));
        }
    }

    static void draw(GuiGraphics graphics, int cohesion, boolean slow, int x, int y, int width) {
        draw(graphics, EMPTY, x, y, pieces(width, width));
        draw(graphics, slow ? LOW : FULL, x, y, pieces(width, filled(width, cohesion)));
    }

    private static void draw(GuiGraphics graphics, ResourceLocation picture, int x, int y, List<Piece> pieces) {
        for (Piece piece : pieces) {
            graphics.blit(picture, x + piece.x(), y, piece.from(), 0, piece.width(), HEIGHT, PICTURE, HEIGHT);
        }
    }
}
