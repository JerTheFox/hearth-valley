package me.bytefox.hearthvalley.feed;

/** How much a piece of the colony's news matters, by its kind: the important ones stand out in the mayor's book. */
public final class Importance {
    /** From this weight on, a piece of news is important. */
    public static final int IMPORTANT = 3;

    private Importance() {
    }

    public static int of(String kind) {
        // Several of a kind on one day make one entry.
        return switch (Feed.one(kind)) {
            case "death" -> 7;
            case "raid", "raid_over" -> 6;
            case "milestone.best" -> 5;
            case "milestone.close", "bond.odds" -> 4;
            case "lonely", "milestone.good", "birth" -> 3;
            case "bond.friends", "milestone.friend", "newcomer" -> 2;
            default -> 1;
        };
    }

    public static boolean important(String kind) {
        return of(kind) >= IMPORTANT;
    }
}
