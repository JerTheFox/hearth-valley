package me.bytefox.hearthvalley.bonus;

/**
 * A colonist's own share on top of the colony's effect: how close they are to the mayors, from friends up. A grudge
 * takes nothing away. All sources add up to a cap for each kind;
 * only what a holiday's title gives goes over it.
 */
public final class Bonuses {
    /** The most a colonist walks faster: 15 %. */
    public static final double MOST_WALK = 0.15;
    /** The most extra experience in their main skill: 40 %. */
    public static final double MOST_XP = 0.40;
    /** What the Craftsperson of the Year learns on top of that: the title is worth something to a mayor's best friend too. */
    public static final double MASTER_XP = 0.15;
    /** What somebody's pupil learns on top of that; it doesn't add up with a craftsperson's. */
    public static final double PUPIL_XP = 0.15;
    /** How much more health the Champion of the Year has while they serve as a guard, on top of the colony's own share. */
    public static final double CHAMPION_HEALTH = 0.10;
    /** Friendship's own share at its fullest. */
    static final double FRIEND_WALK = 0.06;
    static final double FRIEND_XP = 0.20;

    private Bonuses() {
    }

    /** From 0 to 1 (a best friend): the share of friendship's bonus by rapport with the mayors, a quarter a level. */
    public static double friendship(int rapport) {
        return rapport >= 80 ? 1 : rapport >= 60 ? 0.75 : rapport >= 40 ? 0.5 : rapport >= 20 ? 0.25 : 0;
    }

    /** The colony's effect with the colonist's friendship added, to the caps; {@code strength} is the server's multiplier. */
    public static Effect colonist(Effect colony, double friendship, double strength) {
        return new Effect(Math.min(MOST_WALK, colony.walk() + friendship * FRIEND_WALK * strength),
                Math.min(MOST_XP, colony.xp() + friendship * FRIEND_XP * strength), colony.guardHealth());
    }

    /** What the colonist gets, with {@code learning} and {@code health} from titles over the caps. */
    static Effect titled(Effect own, double learning, double health, double strength) {
        return new Effect(own.walk(), own.xp() + learning * strength, own.guardHealth() + health * strength);
    }
}
