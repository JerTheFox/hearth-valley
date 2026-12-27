package me.bytefox.hearthvalley.gifts;

/** What a colonist thinks of a gift, and how much it moves their friendship with the giver, whatever the thing is worth. */
public enum Taste {
    LOVE(6), LIKE(4), NEUTRAL(1), DISLIKE(-2), HATE(-4);

    private final int warmth;

    Taste(int warmth) {
        this.warmth = warmth;
    }

    /** The change in rapport for a gift of this taste. */
    public int warmth() {
        return warmth;
    }
}
