package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import javax.imageio.ImageIO;

import me.bytefox.hearthvalley.client.CohesionBar.Piece;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The bar of the cohesion is put together from a picture's ends and its middle over and over, never stretched. */
class CohesionBarTest {
    /** Which column of the picture is in each column of the bar. */
    private static int[] columns(List<Piece> pieces) {
        int[] columns = new int[pieces.stream().mapToInt(Piece::width).sum()];
        int at = 0;
        for (Piece piece : pieces) {
            assertEquals(at, piece.x(), "no gaps and nothing twice: " + pieces);
            assertTrue(piece.width() > 0, pieces.toString());
            for (int i = 0; i < piece.width(); i++) {
                columns[at++] = piece.from() + i;
            }
        }
        return columns;
    }

    private static int expected(int column, int width) {
        return column < 4 ? column : column >= width - 4 ? 32 - (width - column) : 4 + (column - 4) % 24;
    }

    @ParameterizedTest
    @ValueSource(ints = {70, 74, 152, 220})
    void theEndsStayAndTheMiddleRepeats(int width) {
        int[] whole = columns(CohesionBar.pieces(width, width));
        assertEquals(width, whole.length);
        for (int i = 0; i < width; i++) {
            assertEquals(expected(i, width), whole[i], "column " + i);
        }
    }

    /** What is filled is the same picture cut off, so that the waves don't move with the number. */
    @ParameterizedTest
    @CsvSource({
            "70, 0, 0", "70, 1, 2", "70, 39, 28", "70, 40, 28", "70, 99, 68", "70, 100, 70",
            "74, 0, 0", "74, 1, 2", "74, 39, 29", "74, 40, 30", "74, 99, 72", "74, 100, 74",
            "152, 0, 0", "152, 1, 3", "152, 39, 60", "152, 40, 61", "152, 99, 150", "152, 100, 152",
            "220, 0, 0", "220, 1, 3", "220, 39, 86", "220, 40, 88", "220, 99, 217", "220, 100, 220"})
    void asMuchIsFilledAsTheNumberSays(int width, int cohesion, int filled) {
        assertEquals(filled, CohesionBar.filled(width, cohesion));
        int[] shown = columns(CohesionBar.pieces(width, filled));
        assertEquals(filled, shown.length);
        for (int i = 0; i < filled; i++) {
            assertEquals(expected(i, width), shown[i], "column " + i);
        }
    }

    @Test
    void thePicturesAreAsBigAsTheyAreCut() throws Exception {
        for (String name : List.of("empty", "full", "low")) {
            var file = CohesionBar.class.getResource("/assets/hearthvalley/textures/gui/cohesion_bar_" + name + ".png");
            assertNotNull(file, name);
            var picture = ImageIO.read(file);
            assertEquals(32, picture.getWidth(), name);
            assertEquals(7, picture.getHeight(), name);
        }
    }
}
