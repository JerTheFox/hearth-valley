package me.bytefox.hearthvalley.bonus;

/**
 * What cohesion does to a whole colony's work. Below {@link #GOOD} it plays as MineColonies does; from there on it works
 * better, whatever it has researched. The top step takes the "Strong community" research, and its second level makes that
 * step a little better.
 */
public final class ColonyEffects {
    /** Cohesion from which each step begins. */
    public static final int GOOD = 65;
    public static final int TOP = 90;

    private static final Effect GOOD_STEP = new Effect(0.05, 0.10, 0.05);
    private static final Effect TOP_STEP = new Effect(0.07, 0.15, 0.10);
    private static final Effect TOP_STEP_II = new Effect(0.08, 0.20, 0.10);

    private ColonyEffects() {
    }

    /**
     * @param research the colony's level of the "Strong community" research: 0, 1 or 2
     * @param strength the server's multiplier: 1 as is, 0 for none
     */
    public static Effect of(int cohesion, double research, double strength) {
        if (strength <= 0 || cohesion < GOOD) {
            return Effect.NONE;
        }
        Effect step = cohesion < TOP || research < 1 ? GOOD_STEP : research < 2 ? TOP_STEP : TOP_STEP_II;
        return step.scaled(strength);
    }
}
