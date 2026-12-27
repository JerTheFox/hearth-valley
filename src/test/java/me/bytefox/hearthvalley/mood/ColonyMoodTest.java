package me.bytefox.hearthvalley.mood;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;

import me.bytefox.hearthvalley.content.ContentLibrary;
import org.junit.jupiter.api.Test;

/**
 * The colony's mood keeps the pace of game days: mourning for days, a proud day after a busy one, panic for as long as
 * a raid. Occasions of one mood add up; a mood holds for half a day unless something much stronger, or a raid or a
 * death, comes. Ported from Living Colonists, without the model, and rebalanced.
 */
class ColonyMoodTest {
    private static final long DAY = 24000;
    private final MoodTable table = MoodTable.parse(ContentLibrary.bundled(MoodTable.FILE));

    private ColonyMood mood() {
        return new ColonyMood(() -> table);
    }

    @Test
    void aCalmColonyByDefault() {
        assertEquals(Mood.CALM, mood().leading(0).mood());
    }

    /** Game days the village mourns for one death, to the nearest hundredth. */
    private double mourned(int close, int residents) {
        ColonyMood mood = mood();
        mood.raise("death", List.of("Old Tom"), close(close), residents, 0);
        return led(mood, Mood.GRIEF, 0, 7 * DAY);
    }

    private static Set<Integer> close(int people) {
        return java.util.stream.IntStream.rangeClosed(1, people).boxed().collect(java.util.stream.Collectors.toSet());
    }

    private static double led(ColonyMood mood, Mood which, long from, long until) {
        int looks = 0;
        for (long now = from; now < until; now += 100) {
            looks += mood.leading(now).mood() == which ? 1 : 0;
        }
        return Math.round(looks * 10000.0 / DAY) / 100.0;
    }

    @Test
    void theVillageMournsByHowManyWereCloseToTheDead() {
        assertEquals(0.25, mourned(0, 100), 0.011, "a loner in a big village");
        assertEquals(0.37, mourned(8, 100), 0.011);
        assertEquals(0.73, mourned(8, 25), 0.011);
        assertEquals(1, mourned(3, 5), 0.011, "a small one, for a day at most");
        assertEquals(1, mourned(100, 100), 0.011);
    }

    @Test
    void manyDeathsDontMakeTheVillageMournForMoreThanADayAWeek() {
        ColonyMood mood = mood();
        double mourned = 0;
        for (int day = 0; day < 6; day++) {
            mood.raise("death", List.of("Guard " + day), close(3), 5, day * DAY);
            mourned += led(mood, Mood.GRIEF, day * DAY, (day + 1) * DAY);
        }
        assertEquals(1, mourned, 0.02);
        mood.raise("death", List.of("Old Tom"), close(3), 5, 9 * DAY);
        assertEquals(Mood.GRIEF, mood.leading(9 * DAY + 100).mood(), "a week later they mourn again");
        assertEquals(List.of("Old Tom"), mood.leading(9 * DAY + 100).names());
    }

    @Test
    void severalDeathsAtOnceArentMournedInARow() {
        ColonyMood mood = mood();
        for (int i = 0; i < 4; i++) {
            mood.raise("death", List.of("Guard " + i), close(2), 25, i * 200L);
        }
        assertEquals(0.37, led(mood, Mood.GRIEF, 600, 7 * DAY), 0.02, "from the last of them on");
        assertEquals(Mood.CALM, mood.leading(7 * DAY).mood());
    }

    @Test
    void aBirthIsJoyForADay() {
        ColonyMood mood = mood();
        mood.raise("birth", List.of("Little Tom"), Set.of(), 0);
        assertEquals(4, mood.leading(0).intensity(), 1e-9);
        assertEquals(Mood.JOY, mood.leading(DAY).mood());
        assertEquals(Mood.CALM, mood.leading(3 * DAY / 2).mood());
    }

    @Test
    void aRaidDoesntUseUpTheJoyOfABirth() {
        ColonyMood quiet = mood();
        ColonyMood raided = mood();
        quiet.raise("birth", List.of("Little Tom"), Set.of(), 0);
        raided.raise("birth", List.of("Little Tom"), Set.of(), 0);
        long begins = DAY / 4;
        long ends = begins + DAY;
        for (long now = begins; now <= ends; now += 100) {
            raided.hold("raid", List.of(), now);
            assertEquals(Mood.PANIC, raided.leading(now).mood());
        }
        raided.end(Mood.PANIC);
        raided.raise("raid_over", List.of(), Set.of(), ends);
        assertEquals(Mood.JOY, raided.leading(ends + 100).mood(), "the news comes back after the raid");
        assertEquals(List.of("Little Tom"), raided.leading(ends + 100).names());
        assertEquals(quiet.leading(begins + 100).intensity(), raided.leading(ends + 100).intensity(), 0.02, "as strong as before it");
    }

    @Test
    void aBirthDuringARaidIsNewsAfterIt() {
        ColonyMood mood = mood();
        for (long now = 0; now <= DAY; now += 100) {
            if (now == 1000) {
                mood.raise("birth", List.of("Little Tom"), Set.of(), now);
            }
            mood.hold("raid", List.of(), now);
        }
        assertEquals(Mood.PANIC, mood.leading(DAY).mood());
        mood.end(Mood.PANIC);
        assertEquals(4, mood.leading(DAY + 100).intensity(), 0.02);
    }

    @Test
    void aFileOfTheOldRulesDoesntBendTheNewOnes() {
        MoodTable old = MoodTable.parse("""
                {"calm": 1, "occasions": {"death": {"mood": "grief", "strength": 9, "fadeDays": 9, "urgent": true}}}""");
        assertEquals(table, old);
    }

    @Test
    void oneNewBuildingIsHardlyFeltSeveralMakeAProudDay() {
        ColonyMood one = mood();
        one.raise("building_upgraded", List.of("Bakery"), Set.of(), 0);
        assertEquals(Mood.CALM, one.leading(100).mood());
        ColonyMood busy = mood();
        busy.raise("building_built", List.of("Bakery"), Set.of(), 0);
        busy.raise("building_built", List.of("Mine"), Set.of(), DAY / 8);
        busy.raise("building_upgraded", List.of("Farm"), Set.of(), DAY / 4);
        assertEquals(Mood.PRIDE, busy.leading(DAY / 4 + 100).mood());
    }

    @Test
    void aMoodHoldsForHalfADayAgainstASlightlyStrongerOne() {
        ColonyMood mood = mood();
        mood.raise("birth", List.of("Little Tom"), Set.of(), 0);
        assertEquals(Mood.JOY, mood.leading(100).mood());
        mood.raise("building_built", List.of("Bakery"), Set.of(), 200);
        mood.raise("building_built", List.of("Mine"), Set.of(), 300);
        mood.raise("building_built", List.of("Farm"), Set.of(), 400);
        assertEquals(Mood.JOY, mood.leading(500).mood(), "pride waits its turn");
    }

    @Test
    void aRaidOrADeathBreaksInAtOnce() {
        ColonyMood mood = mood();
        mood.raise("birth", List.of("Little Tom"), Set.of(), 0);
        mood.raise("death", List.of("Old Tom"), Set.of(), 100);
        assertEquals(Mood.GRIEF, mood.leading(200).mood());
        mood.hold("raid", List.of(), 300);
        assertEquals(Mood.PANIC, mood.leading(400).mood());
    }

    @Test
    void aWeakMoodDoesntBreakMourning() {
        ColonyMood mood = mood();
        mood.raise("death", List.of("Old Tom"), Set.of(), 0);
        mood.raise("building_built", List.of("Bakery"), Set.of(), 100);
        assertEquals(Mood.GRIEF, mood.leading(200).mood());
    }

    @Test
    void anOngoingTroubleHoldsWhileItLastsThenFades() {
        ColonyMood mood = mood();
        for (long now = 0; now <= 2 * DAY; now += 100) {
            mood.hold("illness", List.of(), now);
        }
        assertEquals(Mood.WORRY, mood.leading(2 * DAY).mood(), "steady through the outbreak");
        assertEquals(Mood.CALM, mood.leading(4 * DAY).mood(), "gone a while after it");
    }

    @Test
    void theRaidsPanicEndsWithIt() {
        ColonyMood mood = mood();
        mood.hold("raid", List.of(), 0);
        mood.end(Mood.PANIC);
        mood.raise("raid_over", List.of(), Set.of(), 100);
        assertEquals(Mood.RELIEF, mood.leading(200).mood());
    }

    @Test
    void anUnknownOccasionLeavesTheColonyCalm() {
        ColonyMood mood = mood();
        mood.raise("no such occasion", List.of(), Set.of(), 0);
        assertEquals(Mood.CALM, mood.leading(1).mood());
    }

    @Test
    void aFileOfOlderRulesIsReadAsTheModsOwn() {
        MoodTable own = MoodTable.parse(me.bytefox.hearthvalley.content.ContentLibrary.bundled(MoodTable.FILE));
        MoodTable old = MoodTable.parse("""
                {"calm": 1, "occasions": {"death": {"mood": "grief", "strength": 9, "fadeDays": 30, "urgent": true}}}""");
        assertEquals(own, old);
    }

    @Test
    void joyIsSpokenOfByItsStrongestCause() {
        ColonyMood mood = mood();
        mood.raise("birth", List.of("Little Tom"), Set.of(), 0);
        mood.raise("newcomer", List.of("Hunter"), Set.of(), 100);
        assertEquals("joy.birth", mood.leading(200).words(), "a birth is stronger than one newcomer after it");
        assertEquals(List.of("Little Tom"), mood.leading(200).names());
        mood.raise("newcomer", List.of("Rylee"), Set.of(), DAY);
        assertEquals("joy.newcomer", mood.leading(DAY + 100).words(), "the birth has faded by then");
    }

    @Test
    void severalOccasionsOfOneCauseAddUp() {
        ColonyMood mood = mood();
        mood.raise("newcomer", List.of("Hunter"), Set.of(), 0);
        mood.raise("newcomer", List.of("Rylee"), Set.of(), 0);
        mood.raise("grown_up", List.of("Tim"), Set.of(), 0);
        assertEquals("joy.newcomer", mood.leading(100).words());
    }

    @Test
    void anyOtherMoodIsSpokenOfAsItself() {
        ColonyMood mood = mood();
        assertEquals("calm", mood.leading(0).words());
        mood.raise("death", List.of("Old Tom"), Set.of(), 5, 0);
        assertEquals("grief", mood.leading(100).words());
    }
}
