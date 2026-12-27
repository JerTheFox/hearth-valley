package me.bytefox.hearthvalley.bonds;

import java.util.Optional;

/**
 * Relations between colonists that change by themselves from real life in the colony: sharing a workplace or a home
 * moves a pair closer or apart over the days, as their chemistry and characters go, so not every pair ends up
 * friends. Crossing a threshold is news for the colony's feed. Ported from Living Colonists.
 */
public final class Drift {
    /** Rapport at which two colonists count as friends, or (negative) as at odds. */
    public static final int FRIENDS = 30;
    /** Contrariness from which two housemates grate on each other rather than grow close. */
    public static final double CONTRARY = 0.55;
    /** How far rapport goes from living and working together alone, either way. */
    public static final int CAP = 60;
    /** The chance a pair moves on a given day: not every day changes something between two people. */
    public static final double CHANCE = 0.75;
    /** Chemistry from which a pair grows close: a little more for two contrary characters. */
    private static final double CLICK = 0.0;
    private static final double CLICK_CONTRARY = 0.2;
    /** Chemistry below which a pair falls out: only a bad match, sooner for contrary characters. */
    private static final double CLASH = -0.8;
    private static final double CLASH_CONTRARY = -0.6;
    /** The most a day of shared life moves a pair. */
    private static final int MOST = 3;

    public enum Turn {
        FRIENDS, AT_ODDS
    }

    private Drift() {
    }

    /**
     * How a game day changes two colonists' rapport. Sharing a workplace or a home moves a pair the way their
     * {@link #chemistry} goes: the better they click, the faster (1 to 3 a day, one more when they share both), and
     * only now and then ({@link #CHANCE}, by {@code roll} 0 to 1), so friendships come one by one, not all on a day.
     * Only a bad match falls out, sooner between contrary characters; most other pairs just stay as they are.
     * Neither way goes past {@link #CAP}: a closer bond than that takes real events, not just living side by side.
     */
    public static int daily(boolean coworkers, boolean housemates, boolean compatible, double chemistry, int rapport, double roll) {
        int shared = (coworkers ? 1 : 0) + (housemates ? 1 : 0);
        if (shared == 0 || roll >= CHANCE) {
            return 0;
        }
        if (chemistry > (compatible ? CLICK : CLICK_CONTRARY)) {
            int step = Math.min(MOST, (chemistry > 0.7 ? 3 : chemistry > 0.4 ? 2 : 1) + shared - 1);
            return Math.max(0, Math.min(step, CAP - rapport));
        }
        if (chemistry < (compatible ? CLASH : CLASH_CONTRARY)) {
            int step = Math.min(MOST, (chemistry < -0.9 ? 2 : 1) + shared - 1);
            return -Math.max(0, Math.min(step, rapport + CAP));
        }
        return 0;
    }

    /**
     * How a game day changes the rapport of two neighbours on the street, who share neither a workplace nor a home:
     * the same way their chemistry goes, but a step at most and on half as many days, so the street makes
     * acquaintances in a week or two and friends only slowly.
     */
    public static int street(boolean compatible, double chemistry, int rapport, double roll) {
        if (roll >= CHANCE / 2) {
            return 0;
        }
        if (chemistry > (compatible ? CLICK : CLICK_CONTRARY)) {
            return Math.max(0, Math.min(1, CAP - rapport));
        }
        if (chemistry < (compatible ? CLASH : CLASH_CONTRARY)) {
            return -Math.max(0, Math.min(1, rapport + CAP));
        }
        return 0;
    }

    /** How well two colonists click, -1 to 1, the same for the pair every time ({@code pair} names them). */
    public static double chemistry(String pair) {
        int h = pair.hashCode() * 0x9E3779B9;
        h ^= h >>> 15;
        h *= 0x85EBCA6B;
        h ^= h >>> 13;
        return (h >>> 8) / (double) (1 << 24) * 2 - 1;
    }

    /** The threshold a change crossed, if any. */
    public static Optional<Turn> crossed(int before, int after) {
        if (before < FRIENDS && after >= FRIENDS) {
            return Optional.of(Turn.FRIENDS);
        }
        if (before > -FRIENDS && after <= -FRIENDS) {
            return Optional.of(Turn.AT_ODDS);
        }
        return Optional.empty();
    }
}
