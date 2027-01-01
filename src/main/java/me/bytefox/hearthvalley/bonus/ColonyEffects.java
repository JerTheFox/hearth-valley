package me.bytefox.hearthvalley.bonus;

/**
 * What cohesion does to a whole colony's work. Below {@link #LOW} everyone walks and learns a little slower; guards stay as
 * healthy as they are. From there to {@link #GOOD} it plays as MineColonies does; from there on it works better, whatever it
 * has researched. The top step takes the "Strong community" research, and its second level makes that step a little better.
 */
public final class ColonyEffects {
    /** Below this the colony works slower. Only grudges and failed requests bring it there. */
    public static final int LOW = 40;
    /** Cohesion from which each step begins. */
    public static final int GOOD = 65;
    public static final int TOP = 90;

    private static final Effect LOW_STEP = new Effect(-0.03, -0.05, 0);
    private static final Effect GOOD_STEP = new Effect(0.05, 0.10, 0.05);
    private static final Effect TOP_STEP = new Effect(0.07, 0.15, 0.10);
    private static final Effect TOP_STEP_II = new Effect(0.08, 0.20, 0.10);

    private ColonyEffects() {
    }

    /** What the colony loses below {@link #LOW} on a server where {@code good} is what the first step gives. */
    public static Effect low(Effect good) {
        return LOW_STEP.scaled(good.walk() / GOOD_STEP.walk());
    }

    /**
     * @param research the colony's level of the "Strong community" research: 0, 1 or 2
     * @param strength the server's multiplier: 1 as is, 0 for none
     */
    public static Effect of(int cohesion, double research, double strength) {
        if (strength <= 0 || cohesion >= LOW && cohesion < GOOD) {
            return Effect.NONE;
        }
        if (cohesion < LOW) {
            return LOW_STEP.scaled(strength);
        }
        Effect step = cohesion < TOP || research < 1 ? GOOD_STEP : research < 2 ? TOP_STEP : TOP_STEP_II;
        return step.scaled(strength);
    }
}
