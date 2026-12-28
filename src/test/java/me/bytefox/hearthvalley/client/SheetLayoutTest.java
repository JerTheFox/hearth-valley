package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SheetLayoutTest {
    /** The longest name of all MineColonies' name packs, in the game's font. */
    private static final int LONGEST_NAME = 188;

    @Test
    void aLargeScreenGetsThreeColumnsAndElevenRowsOfColonists() {
        SheetLayout sheet = SheetLayout.of(1280, 800);
        assertEquals(700, sheet.width());
        assertEquals(430, sheet.height());
        assertTrue(sheet.split());
        assertEquals(3, SheetLayout.columns(sheet.bodyWidth()));
        assertEquals(18, SheetLayout.columnGap(sheet.bodyWidth()));
        assertEquals(11, rows(sheet.bodyHeight() - 16));
    }

    @Test
    void aLargeInterfaceScaleKeepsTheListBesideTheColonist() {
        // 1920×1080 at scale 4, and 1280×720 at scale 3.
        for (int[] screen : new int[][] {{480, 270}, {426, 240}}) {
            SheetLayout sheet = SheetLayout.of(screen[0], screen[1]);
            assertTrue(sheet.split(), screen[0] + " wide");
            assertTrue(sheet.detailWidth() >= SheetLayout.MIN_DETAIL);
        }
        assertEquals(2, SheetLayout.columns(SheetLayout.of(480, 270).bodyWidth()));
    }

    @Test
    void theSmallestScreenHasOneColumnAndFiveColonists() {
        SheetLayout sheet = SheetLayout.of(320, 240);
        assertFalse(sheet.split());
        assertEquals(1, SheetLayout.columns(sheet.bodyWidth()));
        assertEquals(5, rows(sheet.bodyHeight() - 29));
    }

    @Test
    void theSheetAndItsBodyStayOnTheScreen() {
        for (int width = 320; width <= 2560; width += 13) {
            for (int height = 240; height <= 1440; height += 17) {
                SheetLayout sheet = SheetLayout.of(width, height);
                assertTrue(sheet.left() >= 0 && sheet.left() + sheet.width() <= width);
                assertTrue(sheet.top() >= 0 && sheet.top() + sheet.height() <= height);
                assertTrue(sheet.bodyX() > sheet.left() && sheet.bodyX() + sheet.bodyWidth() < sheet.left() + sheet.width());
                assertTrue(sheet.bodyY() > sheet.top() && sheet.bodyY() + sheet.bodyHeight() < sheet.top() + sheet.height());
            }
        }
    }

    /** Minecraft moves a tooltip that doesn't fit on the screen, so it has to fit. */
    @Test
    void theNameOfATabCoversNothingOfThePage() {
        int longest = 60;
        for (int width = 320; width <= 2560; width += 13) {
            for (int height = 240; height <= 1440; height += 17) {
                SheetLayout sheet = SheetLayout.of(width, height);
                for (int tab = 0; tab < 5; tab++) {
                    SheetLayout.Spot words = sheet.tabTip(tab, longest);
                    int left = words.x() - SheetLayout.TIP_FRAME;
                    int top = words.y() - SheetLayout.TIP_FRAME;
                    int right = words.x() + longest + SheetLayout.TIP_FRAME;
                    int bottom = words.y() + 8 + SheetLayout.TIP_FRAME;
                    String where = width + "x" + height + ", tab " + tab + ": " + words;
                    assertTrue(left >= 0 && top >= 0 && right <= width && bottom <= height, where);
                    assertTrue(right <= sheet.bodyX() || bottom <= sheet.bodyY(), where);
                    assertTrue(right <= sheet.left() || left >= sheet.left() + SheetLayout.BORDER + SheetLayout.STRIP, "over the tabs: " + where);
                }
            }
        }
    }

    @Test
    void aColumnAlwaysHasRoomForTheLongestNameAndItsCake() {
        for (int width = 252; width <= 700; width++) {
            int columns = SheetLayout.columns(width);
            int column = SheetLayout.columnWidth(width);
            assertTrue(column >= LONGEST_NAME + 12, width + ": " + column);
            assertTrue(columns * column + (columns - 1) * SheetLayout.columnGap(width) <= width);
        }
    }

    @Test
    void theStarNeverCoversTheName() {
        int star = BookStyle.STAR;
        for (int indent : new int[] {0, 8, 12}) {
            for (int name = 10; name <= LONGEST_NAME; name++) {
                int right = SheetLayout.starRight(indent, name, star, 200);
                boolean after = right - star > indent + name;
                boolean onTheMark = indent > 0 && right <= indent;
                assertTrue(after || onTheMark, indent + " + " + name + ": " + right);
                assertTrue(right <= 203, indent + " + " + name + ": " + right);
            }
        }
    }

    @Test
    void onThePageTheStarStandsAfterTheLongestLineOfTheName() {
        for (int width = 150; width <= 400; width++) {
            int line = PersonPage.nameRoom(width, true);
            int right = SheetLayout.starRight(0, line, BookStyle.STAR, width);
            assertTrue(right - BookStyle.STAR > line, width + ": " + right);
            assertTrue(PersonPage.nameRoom(width, false) >= line, "" + width);
        }
    }

    /** How many colonists fit whole under each other. */
    private static int rows(int height) {
        return (height - 2 - SheetLayout.CARD) / SheetLayout.ROW + 1;
    }
}
