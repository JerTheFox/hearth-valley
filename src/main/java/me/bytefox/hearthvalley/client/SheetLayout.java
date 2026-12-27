package me.bytefox.hearthvalley.client;

/**
 * Where the mayor's book sits on the screen: one sheet of paper sized by the screen, a strip of tabs along its left edge
 * and the body beside it. A wide body splits into a list and what is picked in it. Pure arithmetic, so it is tested
 * without a screen.
 */
record SheetLayout(int left, int top, int width, int height) {
    static final int BORDER = 3;
    /** The strip of tabs, and a tab: 20 pixels of icon with a little room. */
    static final int STRIP = 28;
    static final int TAB_HEIGHT = 26;
    static final int TAB_STEP = 29;
    /** The list beside a colonist: the longest name with its cake fits. */
    static final int LIST = 201;
    /** Room between two columns of text, with a line or a scroll bar in it. */
    static final int GAP = 18;
    static final int MIN_DETAIL = 130;
    /** A colonist in the list: from the name to the bar, and to the next colonist. */
    static final int CARD = 27;
    static final int ROW = 35;

    static final int TIP_FRAME = 4;

    private static final int MARGIN = 8;
    private static final int MIN_WIDTH = 520;
    private static final int MAX_WIDTH = 700;
    private static final int MIN_HEIGHT = 330;
    private static final int MAX_HEIGHT = 430;
    private static final int COLUMN = 200;
    private static final int LEAST_GAP = 10;

    /** Three fifths of a large screen within limits; all of a small one but a margin. */
    static SheetLayout of(int screenWidth, int screenHeight) {
        int width = Math.min(screenWidth - 2 * MARGIN, Math.clamp(screenWidth * 3L / 5, MIN_WIDTH, MAX_WIDTH));
        int height = Math.min(screenHeight - 2 * MARGIN, Math.clamp(screenHeight * 3L / 5, MIN_HEIGHT, MAX_HEIGHT));
        return new SheetLayout((screenWidth - width) / 2, (screenHeight - height) / 2, width, height);
    }

    int tabY(int index) {
        return top + 8 + index * TAB_STEP;
    }

    /** Where words begin on the screen. */
    record Spot(int x, int y) {
    }

    /**
     * Where the name of a tab under the mouse is written, so that its frame, {@link #TIP_FRAME} pixels around it, covers
     * nothing of the page: beside the tab on the left of the sheet, or over the top edge of the page if there is no room.
     */
    Spot tabTip(int index, int textWidth) {
        int beside = left - 2 - TIP_FRAME - textWidth;
        return beside >= TIP_FRAME ? new Spot(beside, tabY(index) + (TAB_HEIGHT - 8) / 2) : new Spot(bodyX(), top - 2);
    }

    int bodyX() {
        return left + BORDER + STRIP + 8;
    }

    int bodyY() {
        return top + 11;
    }

    int bodyWidth() {
        return left + width - 13 - bodyX();
    }

    int bodyHeight() {
        return top + height - 9 - bodyY();
    }

    /** Whether a list and what is picked in it fit side by side. */
    boolean split() {
        return bodyWidth() >= LIST + GAP + MIN_DETAIL;
    }

    int detailX() {
        return bodyX() + LIST + GAP;
    }

    int detailWidth() {
        return bodyWidth() - LIST - GAP;
    }

    /** How many columns of colonists fit. */
    static int columns(int width) {
        return Math.max(1, (width + LEAST_GAP) / (COLUMN + LEAST_GAP));
    }

    static int columnGap(int width) {
        int columns = columns(width);
        return columns == 1 ? 0 : Math.min(GAP, (width - COLUMN * columns) / (columns - 1));
    }

    static int columnWidth(int width) {
        int columns = columns(width);
        return (width - (columns - 1) * columnGap(width)) / columns;
    }

    /**
     * Where the star by a name ends: right after the name, up to three pixels past the column; without room there, over
     * the corner of the cake or the dot before the name.
     */
    static int starRight(int nameX, int nameWidth, int starWidth, int columnRight) {
        int after = nameX + nameWidth + 1 + starWidth;
        return after <= columnRight + 3 ? after : nameX - 1;
    }
}
