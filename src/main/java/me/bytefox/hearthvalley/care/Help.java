package me.bytefox.hearthvalley.care;

/**
 * One help a friend can give, all of it on the spot.
 *
 * @param kind       cure, bandage, heal, potion, food, repair, boost (an effect after a fight) or cheer (an effect from a
 *                   close friend); {@link #SYMPATHY} is words alone
 * @param hearts     hearts healed of ten
 * @param everything for a cure: all the game's harmful effects, not only poison and wither
 * @param effect     for boost and cheer
 */
public record Help(String kind, int hearts, boolean everything, CareTable.Effect effect, int minutes) {
    public static final String CURE = "cure";
    public static final String BANDAGE = "bandage";
    public static final String FOOD = "food";
    public static final String REPAIR = "repair";
    public static final String BOOST = "boost";
    public static final String CHEER = "cheer";
    public static final String SYMPATHY = "sympathy";

    /** Poison and wither gone; whoever knows how to take away everything heals as well. */
    static Help cure(CareTable.Job job) {
        boolean everything = job.cures() == CareTable.Cures.ALL;
        return new Help(CURE, everything ? job.hearts() : 0, everything, null, 0);
    }

    static Help heal(CareTable.Job job) {
        return new Help(job.heals(), job.hearts(), false, null, 0);
    }

    static Help of(String kind) {
        return new Help(kind, 0, false, null, 0);
    }

    static Help effect(String kind, CareTable.Effect effect, int minutes) {
        return new Help(kind, 0, false, effect, minutes);
    }

    /** What the colonist says with it: the occasion of their lines. */
    static String line(String kind) {
        return "care." + kind;
    }
}
