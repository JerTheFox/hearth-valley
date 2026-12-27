package me.bytefox.hearthvalley.friendship;

/**
 * How one colonist feels about one player.
 *
 * @param rapport     -100 (hostile) to 100 (best friends)
 * @param contact     the day of the last talk, praise or gift; -1 if never
 * @param missed      days since then to leave out when the friendship cools: the player wasn't in the game, others were
 * @param reached     rank of the warmest level ever reached, -1 if none: milestones are marked once
 * @param talked      the day of the last talk that counted
 * @param praised     the day of the last thanks that counted
 * @param hurt        the day the player last did something that hurt it; -1 if never
 */
public record Bond(int rapport, long contact, int missed, int reached, long talked, long praised, long hurt) {
    public static final Bond EMPTY = new Bond(0, -1, 0, -1, -1, -1, -1);

    Bond withRapport(int value) {
        return new Bond(Math.max(-100, Math.min(100, value)), contact, missed, reached, talked, praised, hurt);
    }

    Bond withContact(long day) {
        return new Bond(rapport, day, 0, reached, talked, praised, hurt);
    }

    /** A day the player wasn't in the game while another mayor was. */
    Bond withMissed() {
        return new Bond(rapport, contact, missed + 1, reached, talked, praised, hurt);
    }

    /** A day nobody played the colony: as if it hadn't been. */
    Bond withStill() {
        return new Bond(rapport, contact + 1, missed, reached, talked, praised, hurt);
    }

    Bond withReached(int rank) {
        return new Bond(rapport, contact, missed, rank, talked, praised, hurt);
    }

    Bond withTalk(long day) {
        return new Bond(rapport, contact, missed, reached, day, praised, hurt);
    }

    Bond withPraise(long day) {
        return new Bond(rapport, contact, missed, reached, talked, day, hurt);
    }

    Bond withHurt(long day) {
        return new Bond(rapport, contact, missed, reached, talked, praised, day);
    }
}
