package me.bytefox.hearthvalley.talk;

/**
 * Which right click on a colonist opens the talk menu: with Shift by default, so a plain click stays MineColonies' own
 * window; each player may swap them in the client settings.
 */
public final class TalkClick {
    /** How close a player stands to start a talk, in blocks. */
    private static final double START = 8;
    /** How far a talk goes on: the colonist may walk off about their work meanwhile. */
    private static final double GOING_ON = 24;

    private TalkClick() {
    }

    public static boolean opensMenu(boolean shift, boolean swapped) {
        return shift != swapped;
    }

    public static boolean inReach(double distance, boolean talking) {
        return distance <= (talking ? GOING_ON : START);
    }
}
