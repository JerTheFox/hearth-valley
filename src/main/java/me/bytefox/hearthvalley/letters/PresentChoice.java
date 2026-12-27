package me.bytefox.hearthvalley.letters;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import me.bytefox.hearthvalley.letters.PresentLists.Thing;

/**
 * Which thing of a list comes: each has the same chance, but so that a big mod doesn't push everything else out, one mod
 * takes a third of the choice at most and all mods together a half. What they give up goes to the game's own things and
 * MineColonies', which have no limit.
 */
final class PresentChoice {
    static final double ONE_MOD = 1 / 3.0;
    static final double ALL_MODS = 0.5;

    private PresentChoice() {
    }

    /** The chance of each thing, in the list's order; they add up to one. */
    static double[] shares(List<Thing> things) {
        double total = things.stream().mapToDouble(Thing::weight).sum();
        Map<String, Double> weights = new HashMap<>();
        things.forEach(thing -> weights.merge(thing.mod(), thing.weight(), Double::sum));
        double own = weights.getOrDefault("", 0.0);
        Map<String, Double> parts = new HashMap<>();
        if (own > 0) {
            weights.forEach((mod, weight) -> parts.put(mod, Math.min(weight / total, ONE_MOD)));
            parts.remove("");
            double mods = parts.values().stream().mapToDouble(Double::doubleValue).sum();
            if (mods > ALL_MODS) {
                parts.replaceAll((mod, part) -> part * ALL_MODS / mods);
            }
            parts.put("", 1 - Math.min(mods, ALL_MODS));
        } else {
            // Nothing to give the rest to: the mods share it all.
            weights.forEach((mod, weight) -> parts.put(mod, weight / total));
        }
        return things.stream().mapToDouble(thing -> parts.get(thing.mod()) * thing.weight() / weights.get(thing.mod())).toArray();
    }

    /** The thing a roll from 0 to 1 falls on; the list isn't empty. */
    static Thing pick(List<Thing> things, double roll) {
        double[] shares = shares(things);
        double upTo = 0;
        for (int i = 0; i < shares.length; i++) {
            upTo += shares[i];
            if (roll < upTo) {
                return things.get(i);
            }
        }
        return things.get(things.size() - 1);
    }
}
