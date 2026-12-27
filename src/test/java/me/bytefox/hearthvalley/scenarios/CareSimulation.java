package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.afterlife.Afterlife;
import me.bytefox.hearthvalley.care.Care;
import me.bytefox.hearthvalley.care.CareData;
import me.bytefox.hearthvalley.care.CareTable;
import me.bytefox.hearthvalley.care.FriendCheer;
import me.bytefox.hearthvalley.care.Help;
import me.bytefox.hearthvalley.content.ContentLibrary;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.friendship.FriendshipLevels;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.voice.Speech;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * How often friends help a mayor, give an effect after a fight and cheer them, on the mod's own rules, waits and
 * friendships, in colonies of 5, 25, 100 and 150. How often a mayor fights, how badly they come home and whom they meet
 * is assumed (the constants below), not measured. The report goes to {@code build/reports/care.txt}.
 */
@Tag("slow")
class CareSimulation {
    private static final CareTable TABLE = CareTable.parse(ContentLibrary.bundled(CareTable.FILE));
    private static final FriendshipLevels LEVELS = FriendshipLevels.parse(ContentLibrary.bundled(FriendshipLevels.FILE));
    private static final int RUNS = 100;
    /** A fight every other day; three in ten times the mayor comes home badly hurt. */
    private static final double FIGHT = 0.5;
    private static final double BADLY = 0.3;
    private static final double ASLEEP = 0.2;
    /** Every fifth colonist is a child. */
    private static final int CHILDREN = 5;
    /** The mayor goes round this many people. */
    private static final int CIRCLE = 20;
    /** Who passes within eight blocks in three minutes; half of them within four. */
    private static final Map<Integer, Integer> MET = Map.of(5, 2, 25, 6, 100, 12, 150, 12);
    /** The jobs of a small colony in the order it gets them; a big one has every job there is, then these again. */
    private static final List<String> SMALL = List.of("builder", "deliveryman", "lumberjack", "farmer", "fisherman", "miner", "cook", "baker",
            "healer", "knight", "ranger", "smelter", "stonemason", "sawmill", "cowboy", "shepherd", "teacher", "undertaker", "builder", "deliveryman");

    /** A mayor's way: talks a day, how many get a gift of four points twice a week, how often they look for the right friend. */
    private record Way(String name, int talks, int gifts, double seeks) {
    }

    private static final Way ABSENT = new Way("absent", 0, 0, 0);
    private static final Way USUAL = new Way("usual", 3, 5, 0);
    private static final Way ATTENTIVE = new Way("attentive", 10, 10, 0.5);

    private final StringBuilder out = new StringBuilder();
    private Stage stage;
    private UUID alex;
    private List<Care.Near> near = List.of();
    private float health = 20;
    private FriendshipService friendship;
    private int helped;
    private int boosted;
    private int cheered;

    private void colony(int size) throws Exception {
        stage = new Stage(java.util.stream.IntStream.range(0, size).mapToObj(i -> "C" + i + " X").toArray(String[]::new));
        alex = stage.player.getUUID();
        when(stage.player.getMaxHealth()).thenReturn(20f);
        when(stage.player.getHealth()).thenAnswer(call -> health);
        when(stage.player.getFoodData().getFoodLevel()).thenReturn(20);
        List<String> jobs = new ArrayList<>();
        if (size >= 100) {
            jobs.addAll(TABLE.jobs().keySet().stream().filter(job -> !List.of("placeholder", "cookassistant", "pupil").contains(job)).sorted().toList());
        }
        while (jobs.size() < size) {
            jobs.addAll(SMALL);
        }
        int grown = 0;
        for (int i = 0; i < size; i++) {
            boolean child = size > 5 && i % CHILDREN == CHILDREN - 1;
            when(stage.citizens.get(i).isChild()).thenReturn(child);
            stage.job(stage.citizens.get(i), child ? null : jobs.get(grown++));
        }
    }

    /** The means of thirty days: help in trouble, effects after a fight, cheers, and the most cheers there were. */
    private double[] month(Way way, int close, int from) {
        double[] sum = new double[4];
        for (int run = 0; run < RUNS; run++) {
            Random random = new Random(run);
            Dice.use(new Random(1000 + run));
            // Services of this run's own, on a bus of their own, so runs don't hear each other.
            var events = new ModEvents();
            friendship = new FriendshipService(() -> LEVELS, stage::day, events, new Afterlife(events));
            // Whom the mayor goes round: grown-ups, others in each colony.
            List<ICitizenData> people = new ArrayList<>(stage.citizens.stream().filter(citizen -> !citizen.isChild()).toList());
            Collections.shuffle(people, random);
            List<ICitizenData> circle = people.subList(0, Math.min(people.size(), CIRCLE));
            if (close >= 0) {
                for (int i = 0; i < circle.size(); i++) {
                    friendship.change(circle.get(i), alex, i < close ? 70 : 30);
                }
            }
            CareData data = new CareData();
            Speech speech = mock(Speech.class, org.mockito.Mockito.withSettings().stubOnly());
            Care.Hands hands = (player, helper, help) -> {
                switch (help.kind()) {
                    case Help.BOOST -> boosted++;
                    case Help.CHEER -> cheered++;
                    case Help.REPAIR -> {
                        return false;
                    }
                    default -> helped++;
                }
                return true;
            };
            Care care = new Care(() -> TABLE, friendship, stage.feed, speech, events, () -> true, stage::now, (colony, player) -> near, hands);
            FriendCheer cheer = new FriendCheer(() -> TABLE, friendship, speech, events, () -> true, stage::day, hands);
            care.attach(data);
            cheer.attach(data);
            int next = 0;
            for (int day = 1; day < from + 30; day++) {
                if (day == from) {
                    helped = 0;
                    boosted = 0;
                    cheered = 0;
                }
                for (int i = 0; i < Math.min(way.talks(), circle.size()); i++) {
                    friendship.talked(circle.get(next++ % circle.size()), alex);
                    cheer.closed(stage.player);
                }
                for (int i = 0; i < Math.min(way.gifts(), circle.size()); i++) {
                    if ((day + i) % 7 == 0 || (day + i) % 7 == 3) {
                        friendship.change(circle.get(i), alex, 4);
                    }
                }
                if (random.nextDouble() < FIGHT) {
                    boolean badly = random.nextDouble() < BADLY;
                    near = meet(random, circle, way, badly);
                    health = badly ? 6 : 14;
                    care.hurt(stage.player, Care.Blow.MONSTER, 8);
                    stage.skipTime(TABLE.calmTicks());
                    care.check(stage.player);
                    health = 20;
                }
                stage.skipTime(24000);
                friendship.newDay();
            }
            assertTrue(cheered <= 30, "one a day at most");
            // Mockito keeps every call to these: a long run would fill the memory.
            org.mockito.Mockito.clearInvocations(stage.player, stage.player.getFoodData(), stage.colony, stage.colony.getRaiderManager(), stage.level());
            stage.citizens.stream().filter(citizen -> citizen.getJob() != null).forEach(citizen -> org.mockito.Mockito.clearInvocations(
                    citizen.getJob(), citizen.getJob().getJobRegistryEntry()));
            sum[0] += (double) helped / RUNS;
            sum[1] += (double) boosted / RUNS;
            sum[2] += (double) cheered / RUNS;
            sum[3] = Math.max(sum[3], cheered);
        }
        return sum;
    }

    private List<Care.Near> meet(Random random, List<ICitizenData> circle, Way way, boolean badly) {
        List<ICitizenData> all = new ArrayList<>(stage.citizens);
        Collections.shuffle(all, random);
        List<Care.Near> met = new ArrayList<>();
        for (int i = 0; i < Math.min(MET.get(stage.citizens.size()), all.size()); i++) {
            if (random.nextDouble() >= ASLEEP) {
                met.add(new Care.Near(all.get(i), i % 2 == 0 ? 3 : 7));
            }
        }
        if (random.nextDouble() < way.seeks()) {
            List<ICitizenData> right = circle.stream().filter(citizen -> friendship.rapport(citizen, alex) >= 20
                    && (badly || TABLE.job(citizen.getJob().getJobRegistryEntry().getKey().getPath()).afterFight() != null)).toList();
            if (!right.isEmpty()) {
                met.add(new Care.Near(right.get(random.nextInt(right.size())), 2));
            }
        }
        return met;
    }

    private void line(int size, Way way, String friends, double[] month) {
        out.append(String.format(java.util.Locale.ROOT, "%4d %-10s %-22s %5.1f %6.1f %6.1f %4.0f%n", size, way.name(), friends, month[0], month[1], month[2], month[3]));
    }

    @Test
    void howOftenInAMonth() throws Exception {
        out.append("Times in 30 game days, mean of ").append(RUNS).append(" runs; most: the most cheers in a run\n")
                .append("size mayor      friends                 help effect  cheer most\n");
        for (int size : new int[] {5, 25, 100, 150}) {
            colony(size);
            try {
                double[] none = month(ABSENT, -1, 1);
                assertEquals(0, none[0] + none[1] + none[2], "nobody looks after a stranger");
                line(size, ABSENT, "days 1-30", none);
                for (Way way : List.of(USUAL, ATTENTIVE)) {
                    line(size, way, "days 1-30", month(way, -1, 1));
                    for (int close : size == 5 ? new int[] {0, 5} : new int[] {0, 5, 20}) {
                        line(size, way, Math.min(size, CIRCLE) + ", " + close + " close", month(new Way(way.name(), way.talks(), 0, way.seeks()), close, 1));
                    }
                }
            } finally {
                stage.close();
            }
        }
        BalanceSimulation.write("care.txt", out);
    }
}
