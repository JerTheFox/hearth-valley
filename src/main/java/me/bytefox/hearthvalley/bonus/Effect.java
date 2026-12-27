package me.bytefox.hearthvalley.bonus;

/**
 * What the colony's life does to its work: walking speed, experience in the main skill and guards' health, as shares
 * (0.05 is 5 % more).
 */
public record Effect(double walk, double xp, double guardHealth) {
    public static final Effect NONE = new Effect(0, 0, 0);

    Effect scaled(double strength) {
        return new Effect(walk * strength, xp * strength, guardHealth * strength);
    }

    public boolean none() {
        return equals(NONE);
    }
}
