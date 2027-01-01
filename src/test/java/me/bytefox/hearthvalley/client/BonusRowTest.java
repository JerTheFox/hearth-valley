package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import me.bytefox.hearthvalley.bonus.Effect;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** What is taken never looks like something given, however little it is. */
class BonusRowTest {
    @ParameterizedTest
    @CsvSource({"-0.03, -3%, true", "-0.0024, -0%, true", "-0.004, -0%, true", "-0.025, -2%, true", "0.05, +5%, false", "0.004, +0%, false", "0.2, +20%, false"})
    void theSignAndTheColorAreOfTheShareItself(double share, String words, boolean less) {
        BonusRow.Part part = BonusRow.parts(new Effect(share, 0, 0)).getFirst();
        assertEquals(words, part.share());
        assertEquals(less ? BookStyle.URGENT : BookStyle.BONUS, part.color());
    }

    @Test
    void whatDoesNotChangeIsNotThere() {
        assertEquals(List.of(), BonusRow.parts(Effect.NONE));
        assertEquals(List.of("walk", "xp"), BonusRow.parts(new Effect(-0.03, -0.05, 0)).stream().map(BonusRow.Part::id).toList());
    }
}
