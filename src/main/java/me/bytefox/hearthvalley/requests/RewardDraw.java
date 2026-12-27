package me.bytefox.hearthvalley.requests;

import java.util.random.RandomGenerator;

/** How much a request of some difficulty is worth, drawn as its terms say: the pay in emeralds, 0 for none, and whether a thing comes. */
record RewardDraw(int emeralds, boolean thing) {
    static RewardDraw of(RequestTable.Terms terms, RandomGenerator random) {
        boolean thing = random.nextInt(terms.thing().oneIn()) == 0;
        return new RewardDraw(thing && terms.thing().instead() ? 0 : pay(terms, random), thing);
    }

    static int pay(RequestTable.Terms terms, RandomGenerator random) {
        return terms.emeraldsFrom() + random.nextInt(terms.emeraldsTo() - terms.emeraldsFrom() + 1);
    }
}
