package me.bytefox.hearthvalley.requests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.content.ContentLibrary;
import me.bytefox.hearthvalley.data.DataVersions;
import me.bytefox.hearthvalley.requests.RequestSchedule.Asked;
import me.bytefox.hearthvalley.requests.RequestSchedule.Asker;
import me.bytefox.hearthvalley.requests.RequestSchedule.Possible;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** How many requests come, how hard they are, of what kind, and who asks. */
class RequestScheduleTest {
    private static final RequestTable TABLE = RequestTable.parse(ContentLibrary.bundled(RequestTable.FILE));
    private static final UUID ALEX = new UUID(0, 1);
    private static final UUID SAM = new UUID(0, 2);
    private static final Possible ANYTHING = (citizen, kind, difficulty) -> true;
    /** With nobody else in the colony there is nobody to visit, to take things to or to reconcile. */
    private static final Possible ALONE = (citizen, kind, difficulty) -> kind == RequestKind.BRING || kind == RequestKind.HUNT;

    private RequestSchedule schedule = new RequestSchedule();

    @BeforeEach
    void sameDice() {
        Dice.use(new Random(7));
    }

    @AfterEach
    void plainDice() {
        Dice.use(null);
    }

    private static List<Asker> people(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(id -> new Asker(id, false, false)).toList();
    }

    private static List<UUID> players(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(id -> new UUID(0, id)).toList();
    }

    private List<Asked> day(long day, int players, int grownUps, Possible possible) {
        return schedule.day(TABLE, day, players(players), grownUps, 0, people(grownUps), possible);
    }

    private List<Asked> days(int from, int to, int players, int grownUps, Possible possible) {
        List<Asked> all = new ArrayList<>();
        for (int day = from; day <= to; day++) {
            all.addAll(day(day, players, grownUps, possible));
        }
        return all;
    }

    @Test
    void aWeekBringsFourRequestsForEachPlayerAndOneMore() {
        for (int players : new int[] {1, 2, 4, 20}) {
            schedule = new RequestSchedule();
            for (int week = 0; week < 10; week++) {
                assertEquals(4 * players + 1, days(week * 7, week * 7 + 6, players, 150, ANYTHING).size(), players + " players, week " + week);
            }
        }
    }

    @Test
    void aSmallColonyAsksForNoMoreThanAThirdOfItsPeopleADay() {
        assertEquals(20, days(1, 12, 20, 5, ANYTHING).size());
    }

    @Test
    void daysWithoutPlayersBringNothingAndAddNothingUp() {
        assertTrue(days(1, 100, 0, 25, ANYTHING).isEmpty());
        assertTrue(day(101, 1, 25, ANYTHING).isEmpty());
        assertEquals(1, day(102, 1, 25, ANYTHING).size());
    }

    @Test
    void noMoreWaitThanThereArePlayersAndOneMore() {
        assertEquals(1, schedule.day(TABLE, 1, players(4), 25, 4, people(25), ANYTHING).size(), "two are due, there is room for one");
        assertTrue(schedule.day(TABLE, 2, players(4), 25, 5, people(25), ANYTHING).isEmpty());
        assertEquals(17 * 3 / 7 - 17 * 2 / 7, schedule.day(TABLE, 3, players(4), 25, 0, people(25), ANYTHING).size(),
                "those there was no room for aren't owed");
    }

    /**
     * Days on which something was asked over 60 days. Requests are handed in the day they come, or else nobody takes them:
     * one refused is as one not noticed, it waits out its time.
     */
    private List<Integer> daysAsked(int players, boolean handsIn) {
        Dice.use(new Random(7));
        schedule = new RequestSchedule();
        List<Integer> asked = new ArrayList<>();
        List<Integer> free = new ArrayList<>();
        for (int day = 1; day <= 60; day++) {
            int today = day;
            free.removeIf(from -> TABLE.gone(from, today));
            for (Asked ignored : schedule.day(TABLE, day, players(players), 150, free.size(), people(150), ANYTHING)) {
                asked.add(day);
                if (!handsIn) {
                    free.add(day);
                }
            }
        }
        return asked;
    }

    @Test
    void refusingOrHandingInBringsNoRequestSooner() {
        assertEquals(daysAsked(1, false), daysAsked(1, true), "whatever the player does, requests come on the same days");
        assertEquals(daysAsked(4, false), daysAsked(4, true));
    }

    @Test
    void whatNobodyCouldAskOnItsDayIsNotOwed() {
        for (int day = 1; day <= 70; day++) {
            assertTrue(schedule.day(TABLE, day, players(1), 25, 0, List.of(), ANYTHING).isEmpty());
        }
        assertTrue(day(71, 1, 25, ANYTHING).size() <= 1);
    }

    @Test
    void everyTenRequestsAreSixEasyThreeMediumAndOneHard() {
        List<Asked> all = days(1, 280, 1, 25, ANYTHING);
        assertEquals(200, all.size());
        Set<List<Difficulty>> orders = new HashSet<>();
        for (int bag = 0; bag < 20; bag++) {
            List<Difficulty> ten = all.subList(bag * 10, bag * 10 + 10).stream().map(Asked::difficulty).toList();
            assertEquals(6, Collections.frequency(ten, Difficulty.EASY));
            assertEquals(3, Collections.frequency(ten, Difficulty.MEDIUM));
            assertEquals(1, Collections.frequency(ten, Difficulty.HARD));
            orders.add(ten);
        }
        assertTrue(orders.size() > 10, "the order is different each time");
    }

    @Test
    void whoeverIsEagerForAKindAsksForItMoreOften() {
        Possible eager = new Possible() {
            @Override
            public boolean test(int citizen, RequestKind kind, Difficulty difficulty) {
                return kind == RequestKind.BRING || kind == RequestKind.HUNT;
            }

            @Override
            public double eagerness(int citizen, RequestKind kind) {
                return kind == RequestKind.HUNT && citizen <= 25 ? 2 : 1;
            }
        };
        List<Asked> all = days(1, 7000, 1, 50, eager).stream().filter(asked -> asked.difficulty() == Difficulty.MEDIUM).toList();
        double theirs = share(all.stream().filter(asked -> asked.citizen() <= 25).toList());
        double others = share(all.stream().filter(asked -> asked.citizen() > 25).toList());
        assertTrue(theirs > others + 0.05, theirs + " and " + others);
        assertTrue(others > 0.2, "" + others);
    }

    private static double share(List<Asked> asked) {
        return (double) asked.stream().filter(one -> one.kind() == RequestKind.HUNT).count() / asked.size();
    }

    @Test
    void aRestartChangesNothing() {
        List<Asked> whole = days(1, 60, 2, 25, ANYTHING);
        sameDice();
        schedule = new RequestSchedule();
        List<Asked> restarted = new ArrayList<>();
        for (int day = 1; day <= 60; day++) {
            schedule = RequestSchedule.load("test", schedule.save());
            restarted.addAll(day(day, 2, 25, ANYTHING));
        }
        assertEquals(whole, restarted);
        schedule.failed(TABLE, 5, ALEX, 60);
        schedule = RequestSchedule.load("test", schedule.save());
        assertFalse(schedule.asks(5, ALEX, 73));
        assertEquals(schedule.save(), RequestSchedule.load("test", schedule.save()).save());
    }

    @Test
    void whatIsSavedHasAVersionAndWhatThisModDoesNotKnowIsLeftOut() {
        days(1, 20, 1, 25, ANYTHING);
        CompoundTag saved = schedule.save();
        assertEquals(RequestSchedule.VERSION, saved.getInt(DataVersions.KEY));
        saved.getCompound("kinds").putLong("dance", 3);
        saved.getList("bag", net.minecraft.nbt.Tag.TAG_STRING).add(net.minecraft.nbt.StringTag.valueOf("impossible"));
        CompoundTag read = RequestSchedule.load("test", saved).save();
        assertEquals(schedule.save(), read);
        saved.putInt(DataVersions.KEY, RequestSchedule.VERSION + 1);
        assertThrows(IllegalArgumentException.class, () -> RequestSchedule.load("test", saved));
    }

    @Test
    void aColonyOfOneIsAskedOnlyForWhatCanBeDoneThere() {
        List<Asked> all = days(1, 90, 1, 1, ALONE);
        assertEquals(30, all.size(), "a request every three days");
        assertTrue(all.stream().allMatch(asked -> asked.citizen() == 1 && ALONE.test(1, asked.kind(), asked.difficulty())));
        assertEquals(3, all.stream().filter(asked -> asked.difficulty() == Difficulty.HARD).count(), "the bag is as everywhere");
        assertTrue(all.stream().anyMatch(asked -> asked.kind() == RequestKind.HUNT));
    }

    @Test
    void aDifficultyNobodyCanAskForNowWaitsItsTurn() {
        List<Asked> without = days(1, 21, 1, 25, (citizen, kind, difficulty) -> difficulty != Difficulty.HARD);
        assertEquals(15, without.size(), "requests come all the same");
        assertTrue(without.stream().noneMatch(asked -> asked.difficulty() == Difficulty.HARD));
        assertTrue(days(22, 22 + 28, 1, 25, ANYTHING).stream().anyMatch(asked -> asked.difficulty() == Difficulty.HARD));
        schedule = new RequestSchedule();
        assertTrue(days(1, 30, 1, 25, (citizen, kind, difficulty) -> false).isEmpty(), "and nothing breaks with nothing to ask for");
    }

    @Test
    void someoneElseAsksIfTheFirstHasNothingToAskFor() {
        List<Asked> all = days(1, 60, 1, 25, (citizen, kind, difficulty) -> citizen > 20);
        assertTrue(all.size() >= 40);
        assertTrue(all.stream().allMatch(asked -> asked.citizen() > 20));
    }

    @Test
    void kindsComeByWeightAndTheOneJustAskedForGivesWay() {
        Map<RequestKind, Integer> count = new EnumMap<>(RequestKind.class);
        int repeats = 0;
        List<Asked> all = days(1, 2800, 1, 25, ANYTHING);
        for (int i = 0; i < all.size(); i++) {
            count.merge(all.get(i).kind(), 1, Integer::sum);
            repeats += i > 0 && all.get(i).kind() == all.get(i - 1).kind() ? 1 : 0;
        }
        assertEquals(5, count.size());
        count.forEach((kind, times) -> assertTrue(times > all.size() * 0.05, kind + " came " + times + " times"));
        // By plain chance a quarter of them would be the same as the one before.
        assertTrue(repeats < all.size() * 0.15, repeats + " of " + all.size() + " were the same as the one before");
    }

    @Test
    void aColonistAsksOnceInThreeDays() {
        Map<Integer, Integer> last = new HashMap<>();
        int asked = 0;
        for (int day = 1; day <= 200; day++) {
            for (Asked each : day(day, 20, 5, ANYTHING)) {
                Integer before = last.put(each.citizen(), day);
                assertTrue(before == null || day - before >= 3, each.citizen() + " asked on " + before + " and " + day);
                asked++;
            }
        }
        assertTrue(asked > 250);
    }

    @Test
    void whoWasLetDownDoesNotAskThatPlayerForTwoWeeks() {
        schedule.failed(TABLE, 1, ALEX, 10);
        assertFalse(schedule.asks(1, ALEX, 23));
        assertTrue(schedule.asks(1, ALEX, 24));
        assertTrue(schedule.asks(1, SAM, 11));
        assertTrue(schedule.asks(2, ALEX, 11));
        assertTrue(days(11, 23, 1, 1, ALONE).isEmpty(), "alone with the player who let them down, they ask for nothing");
        assertFalse(days(24, 30, 1, 1, ALONE).isEmpty());
        schedule.failed(TABLE, 1, ALEX, 30);
        assertFalse(days(33, 40, 2, 1, ALONE).isEmpty(), "there is another player to ask");
    }

    @Test
    void aGoneColonistLeavesNothingToTheNextOfTheSameId() {
        assertEquals(1, days(1, 3, 1, 1, ALONE).size());
        schedule.failed(TABLE, 1, ALEX, 3);
        schedule.failed(TABLE, 12, ALEX, 3);
        schedule.forget(1);
        assertTrue(schedule.asks(1, ALEX, 4));
        assertFalse(schedule.asks(12, ALEX, 4));
        assertFalse(schedule.save().getCompound("asked").contains("1"));
        schedule.move(12, 30);
        assertTrue(schedule.asks(12, ALEX, 4));
        assertFalse(schedule.asks(30, ALEX, 4));
    }

    @Test
    void halfAskFromThoseThePlayersKnowAndAQuarterFromTheLonelyAndNew() {
        // Of a hundred, ten are known and ten lonely; by plain chance each group would ask a tenth.
        List<Asker> askers = Stream.of(IntStream.rangeClosed(1, 10).mapToObj(id -> new Asker(id, true, false)),
                IntStream.rangeClosed(11, 20).mapToObj(id -> new Asker(id, false, true)),
                IntStream.rangeClosed(21, 100).mapToObj(id -> new Asker(id, false, false))).flatMap(each -> each).toList();
        List<Asked> all = new ArrayList<>();
        for (int day = 1; day <= 1400; day++) {
            all.addAll(schedule.day(TABLE, day, List.of(ALEX), 100, 0, askers, ANYTHING));
        }
        double known = all.stream().filter(asked -> asked.citizen() <= 10).count() / (double) all.size();
        double alone = all.stream().filter(asked -> asked.citizen() > 10 && asked.citizen() <= 20).count() / (double) all.size();
        assertEquals(0.5 + 0.25 * 0.1, known, 0.05);
        assertEquals(0.25 + 0.25 * 0.1, alone, 0.05);
    }
}
