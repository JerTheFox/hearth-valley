package me.bytefox.hearthvalley.requests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;

import me.bytefox.hearthvalley.content.ContentLibrary;
import org.junit.jupiter.api.Test;

/** What each difficulty is worth, by decision-61. */
class RewardDrawTest {
    private static final int MANY = 30_000;

    private static List<RewardDraw> draws(Difficulty difficulty) {
        Random random = new Random(1);
        RequestTable.Terms terms = RequestTable.parse(ContentLibrary.bundled(RequestTable.FILE)).difficulties().get(difficulty);
        return IntStream.range(0, MANY).mapToObj(i -> RewardDraw.of(terms, random)).toList();
    }

    private static void between(int from, int to, List<RewardDraw> paid) {
        assertEquals(from, paid.stream().mapToInt(RewardDraw::emeralds).min().orElseThrow());
        assertEquals(to, paid.stream().mapToInt(RewardDraw::emeralds).max().orElseThrow());
    }

    private static double things(List<RewardDraw> draws) {
        return draws.stream().filter(RewardDraw::thing).count() / (double) MANY;
    }

    @Test
    void anEasyOneIsPaidForOrBringsAThingTwoToOne() {
        List<RewardDraw> draws = draws(Difficulty.EASY);
        between(3, 6, draws.stream().filter(draw -> !draw.thing()).toList());
        assertTrue(draws.stream().filter(RewardDraw::thing).allMatch(draw -> draw.emeralds() == 0));
        assertEquals(1 / 3.0, things(draws), 0.02);
    }

    @Test
    void aMediumOneIsPaidForAndHalfTheTimeBringsAThingToo() {
        List<RewardDraw> draws = draws(Difficulty.MEDIUM);
        between(8, 14, draws.stream().filter(RewardDraw::thing).toList());
        between(8, 14, draws.stream().filter(draw -> !draw.thing()).toList());
        assertEquals(0.5, things(draws), 0.02);
    }

    @Test
    void aHardOneAlwaysBringsBoth() {
        List<RewardDraw> draws = draws(Difficulty.HARD);
        between(20, 32, draws);
        assertEquals(1, things(draws));
    }
}
