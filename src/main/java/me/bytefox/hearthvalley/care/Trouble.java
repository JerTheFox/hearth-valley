package me.bytefox.hearthvalley.care;

/**
 * What one player came through lately, in game ticks: when they were last badly hurt or poisoned, the fight with monsters
 * and how much health it took, and the last blow of any kind. Remembered for a while and closed by the first help. Kept in
 * memory: leaving the game or dying closes it too.
 */
final class Trouble {
    private static final long NEVER = Long.MIN_VALUE / 2;

    private long wound = NEVER;
    private long fight = NEVER;
    private long blow = NEVER;
    /** Health the monsters took in this fight. */
    private float lost;

    /** The player is badly hurt or poisoned now. */
    void wound(long now) {
        wound = now;
    }

    /** A monster took this much health; blows closer than {@code remembered} are one fight. */
    void monster(float damage, long now, long remembered) {
        lost = now - fight < remembered ? lost + damage : damage;
        fight = now;
    }

    /** Something hit the player: it takes a while to calm down. */
    void blow(long now) {
        blow = now;
    }

    boolean calm(long now, long calmTicks) {
        return now - blow >= calmTicks;
    }

    boolean wounded(long now, long remembered) {
        return now - wound < remembered;
    }

    boolean fought(long now, long remembered, float enough) {
        return now - fight < remembered && lost >= enough;
    }

    /** What is still remembered is remembered from now: while a raid goes on, the time stands still. */
    void hold(long now, long remembered) {
        if (wounded(now, remembered)) {
            wound = now;
        }
        if (now - fight < remembered) {
            fight = now;
        }
    }

    /** Someone helped. */
    void close() {
        wound = NEVER;
        fight = NEVER;
        lost = 0;
    }

    /** Whether nothing of it matters any more. */
    boolean over(long now, long remembered) {
        return !wounded(now, remembered) && now - fight >= remembered && now - blow >= remembered;
    }

    /** Ticks since the last blow, or -1 if there was none. */
    long sinceBlow(long now) {
        return blow == NEVER ? -1 : now - blow;
    }

    float lost() {
        return lost;
    }
}
