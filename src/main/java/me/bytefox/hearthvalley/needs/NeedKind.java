package me.bytefox.hearthvalley.needs;

import java.util.Locale;

/**
 * What a colonist may need the mayor for, most urgent first: needs are shown in this order. A kind's lines are {@code
 * hearthvalley.line.<occasion>.<voice>.<n>}.
 */
public enum NeedKind {
    SICK_NO_HEALER,
    HUNGRY,
    GRUDGE,
    REQUEST_WAITING,
    HOMELESS,
    NEIGHBOR_GRIEF,
    NEIGHBOR_QUARREL,
    NEIGHBOR_LONELY,
    BIRTHDAY_TOMORROW;

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The occasion of the kind's lines in the line book. */
    public String occasion() {
        return switch (this) {
            // What they say in passing says it already.
            case HUNGRY -> "bark.hungry";
            default -> "alert." + key();
        };
    }
}
