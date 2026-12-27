package me.bytefox.hearthvalley;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.Random;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class DiceTest {
    @AfterEach
    void plainRandomness() {
        Dice.use(null);
    }

    @Test
    void aSeededSourceRepeatsTheSameRolls() {
        Dice.use(new Random(42));
        int[] first = IntStream.range(0, 10).map(i -> Dice.random().nextInt(100)).toArray();
        Dice.use(new Random(42));
        int[] second = IntStream.range(0, 10).map(i -> Dice.random().nextInt(100)).toArray();
        assertEquals(java.util.Arrays.toString(first), java.util.Arrays.toString(second));
    }

    @Test
    void theSharedDiceFollowTheSourceSetLater() {
        Random dice = Dice.random();
        Dice.use(new Random(1));
        double withSeed = dice.nextDouble();
        Dice.use(new Random(1));
        assertEquals(withSeed, Dice.random().nextDouble());
    }

    @Test
    void noSourceMeansPlainRandomness() {
        Dice.use(new Random(7));
        double seeded = Dice.random().nextDouble();
        Dice.use(null);
        double plain = IntStream.range(0, 5).mapToDouble(i -> Dice.random().nextDouble()).sum();
        assertNotEquals(seeded * 5, plain);
    }
}
