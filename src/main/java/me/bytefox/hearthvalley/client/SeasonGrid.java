package me.bytefox.hearthvalley.client;

import java.util.List;
import java.util.function.IntUnaryOperator;

/** What fits in the calendar: how tall its days are, whether words fit in a day and how many events in the list. */
final class SeasonGrid {
    static final int COLUMNS = 6;
    static final int LINE = 9;
    /** Between a holiday and a name, or two names, on one day. */
    static final int APART = 3;
    /** The day's number above the words, and the mark under them. */
    private static final int ABOVE = 13;
    private static final int BELOW = 10;

    private SeasonGrid() {
    }

    /** From a day to the one under it: the rows take all the height. */
    static int cellHeight(int height, int days) {
        return (height + 2) / ((days + COLUMNS - 1) / COLUMNS);
    }

    /**
     * Whether words are written whole in a day of this size.
     *
     * @param words how wide each word is
     * @param lines how many lines they take
     * @param names how many names and holidays they are
     */
    static boolean fits(List<Integer> words, int lines, int names, int width, int height) {
        return names > 0 && ABOVE + lines * LINE + (names - 1) * APART + BELOW <= height && words.stream().allMatch(word -> word <= width - 5);
    }

    /**
     * How many of {@code all} events go in the room, {@code gap} apart; at least {@code least} of them. Asks the height only of
     * those that may show: a big colony has a birthday every day.
     */
    static int shown(int all, IntUnaryOperator height, int gap, int room, int least) {
        int count = 0;
        int end = 0;
        while (count < all) {
            end += height.applyAsInt(count);
            if (end > room) {
                break;
            }
            end += gap;
            count++;
        }
        return Math.max(count, Math.min(least, all));
    }
}
