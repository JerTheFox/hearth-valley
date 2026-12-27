package me.bytefox.hearthvalley.voice;

/**
 * How long a colonist "types" a line before it shows: Living Colonists' pace, which reads well in play. The dots show
 * at once, so the player notices who is about to speak; the line follows when it's typed.
 */
public final class Pacing {
    /** Shortest time to type a line: 2 seconds. */
    static final long MIN_TYPING_TICKS = 40;
    /** Longest time to type a line: 10.5 seconds. */
    static final long MAX_TYPING_TICKS = 210;
    /** Typing speed: ticks per character, about 29 characters a second. */
    private static final double TICKS_PER_CHAR = 0.7;

    private Pacing() {
    }

    /** How long a line of this length stays over the colonist's head, in ticks: as the client shows it, 4.5 to 21 s. */
    public static long shownTicks(int characters) {
        return Math.min(420, 90 + Math.round(characters * 2.1));
    }

    /** How long a colonist types a line of this length, in ticks. */
    public static long typingTicks(int characters) {
        return Math.clamp(Math.round(characters * TICKS_PER_CHAR), MIN_TYPING_TICKS, MAX_TYPING_TICKS);
    }
}
