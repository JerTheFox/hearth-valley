package me.bytefox.hearthvalley.letters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import me.bytefox.hearthvalley.letters.PresentLists.Thing;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Test;

/** Every thing of a list has the same chance, but one mod takes a third of the choice at most and all of them a half. */
class PresentChoiceTest {
    private static List<Thing> list(int own, Object... mods) {
        List<Thing> things = new ArrayList<>();
        add(things, "", own);
        for (int i = 0; i < mods.length; i += 2) {
            add(things, (String) mods[i], (int) mods[i + 1]);
        }
        return things;
    }

    private static void add(List<Thing> things, String mod, int count) {
        for (int i = 0; i < count; i++) {
            things.add(new Thing(mod, 1, () -> ItemStack.EMPTY));
        }
    }

    /** What part of the choice each mod has, the game's own things under "". */
    private static Map<String, Double> parts(List<Thing> things) {
        Map<String, Double> parts = new TreeMap<>();
        double[] shares = PresentChoice.shares(things);
        for (int i = 0; i < shares.length; i++) {
            parts.merge(things.get(i).mod(), shares[i], Double::sum);
        }
        assertEquals(1, parts.values().stream().mapToDouble(Double::doubleValue).sum(), 1e-9);
        return parts;
    }

    @Test
    void withinTheLimitsEveryThingHasTheSameChance() {
        double[] shares = PresentChoice.shares(list(3, "create", 1, "quark", 1));
        for (double share : shares) {
            assertEquals(0.2, share, 1e-9);
        }
    }

    @Test
    void oneModTakesAThirdAtMost() {
        assertEquals(1 / 3.0, parts(list(1, "create", 1)).get("create"), 1e-9, "a special present with one of a mod");
        assertEquals(1 / 3.0, parts(list(2, "big", 200)).get("big"), 1e-9, "a mod of two hundred things");
    }

    @Test
    void allModsTogetherTakeAHalfAtMost() {
        Map<String, Double> parts = parts(list(2, "big", 200, "small", 1, "other", 1));
        assertTrue(parts.get("big") <= 1 / 3.0 + 1e-9, "" + parts);
        assertEquals(1 / 3.0, parts(list(2, "big", 200, "small", 1)).get("big"), 1e-9);
        assertEquals(0.5, parts(list(1, "a", 5, "b", 5, "c", 5)).get(""), 1e-9);
        Map<String, Double> many = parts(list(2, "a", 1, "b", 1, "c", 1, "d", 1));
        assertEquals(0.5, many.get(""), 1e-9);
        assertEquals(0.125, many.get("a"), 1e-9);
    }

    @Test
    void theGamesOwnThingsHaveNoLimitAndAListOfModsAloneStillGives() {
        assertEquals(Map.of("", 1.0), parts(list(4)));
        assertEquals(1, parts(list(0, "big", 3)).get("big"), 1e-9);
    }

    @Test
    void theDiceFollowTheShares() {
        List<Thing> things = list(2, "big", 200);
        Random random = new Random(5);
        int big = 0;
        for (int i = 0; i < 30_000; i++) {
            big += PresentChoice.pick(things, random.nextDouble()).mod().equals("big") ? 1 : 0;
        }
        assertEquals(1 / 3.0, big / 30_000.0, 0.01);
        assertEquals(things.get(0), PresentChoice.pick(things, 0));
        assertEquals("big", PresentChoice.pick(things, 0.9999999999).mod());
    }
}
