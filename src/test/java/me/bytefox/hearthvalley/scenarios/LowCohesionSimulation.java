package me.bytefox.hearthvalley.scenarios;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.api.event.ColonistDied;
import me.bytefox.hearthvalley.requests.RequestSimulation;
import me.bytefox.hearthvalley.village.Cohesion;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * How low cohesion gets, and for how many days a colony is below {@link #LINE}, where its work slows down: 90 days of a
 * new colony with each kind of mayor, in quiet and through raids with deaths and people leaving. Those closest to the
 * mayor are the ones to go, as that costs the most. Reports go to {@code build/reports/low-cohesion-<size>.txt}. Run with
 * {@code ./gradlew test -PwithSlow --tests '*LowCohesion*'}.
 */
@Tag("slow")
class LowCohesionSimulation {
    /** Below this the colony works slower. */
    private static final int LINE = 40;
    private static final int DAYS = 90;
    /** The usual mayor who has had enough stops on this day, with whatever they had taken left undone. */
    private static final int STOPS = 31;

    /** What befalls the colony. */
    private enum Trouble {
        QUIET("nothing happens"),
        RAID("a raid on day 5 kills a fifth, nobody comes instead"),
        RAIDS("a raid every 15 days kills a fifth, newcomers take their place"),
        LEAVING("half of the people leave on day 30"),
        EARLY_LEAVING("half of the people leave on day 7");

        final String words;

        Trouble(String words) {
            this.words = words;
        }
    }

    /** Takes everything asked and does none of it: what the slowdown is for. */
    private static final RequestSimulation.Way CARELESS = new RequestSimulation.Way("takes every request and does none", 0, 1,
            new double[] {1, 1, 1}, 0, 0, 0, 0, new double[] {0, 0}, 0);
    private static final RequestSimulation.Way STOPPED = new RequestSimulation.Way("usual, in the game but does nothing from day " + STOPS,
            RequestSimulation.USUAL.talks(), RequestSimulation.USUAL.notices(), RequestSimulation.USUAL.takes(), RequestSimulation.USUAL.refuses(),
            RequestSimulation.USUAL.works(), RequestSimulation.USUAL.minutes(), RequestSimulation.USUAL.drops(), RequestSimulation.USUAL.guess(), 0);
    private static final List<RequestSimulation.Way> WAYS = List.of(RequestSimulation.USUAL, RequestSimulation.ATTENTIVE,
            RequestSimulation.ABSENT, STOPPED, CARELESS);

    static void sizes(int size, int runs) throws Exception {
        StringBuilder out = new StringBuilder("The lowest cohesion of a new colony of " + size + " over " + DAYS + " days, " + runs + " colonies each.\n"
                + "lowest: of any colony on any day, and the day; below " + LINE + ": days a colony, on average and at most; days 1-21: the same for the first weeks.\n");
        for (Trouble trouble : Trouble.values()) {
            out.append(String.format("%n%s%n%-48s lowest (day)  mean of lowest  below: mean most  days 1-21: lowest below  grudges%n", trouble.words, "mayor"));
            for (RequestSimulation.Way way : WAYS) {
                int lowest = 100;
                int when = 0;
                int early = 100;
                int earlyBelow = 0;
                int most = 0;
                int grudges = 0;
                double below = 0;
                double mean = 0;
                for (int run = 0; run < runs; run++) {
                    int own = 100;
                    int days = 0;
                    List<Cohesion.Score> scores = colony(size, way, trouble, run);
                    for (int day = 1; day <= DAYS; day++) {
                        Cohesion.Score score = scores.get(day - 1);
                        own = Math.min(own, score.value());
                        days += score.value() < LINE ? 1 : 0;
                        grudges = Math.max(grudges, score.grudges());
                        if (score.value() < lowest) {
                            lowest = score.value();
                            when = day;
                        }
                        if (day <= 21) {
                            early = Math.min(early, score.value());
                            earlyBelow += score.value() < LINE ? 1 : 0;
                        }
                    }
                    mean += (double) own / runs;
                    below += (double) days / runs;
                    most = Math.max(most, days);
                }
                out.append(String.format(Locale.ROOT, "%-48s %6d (%2d) %15.1f %12.1f %4d %18d %5d %8d%n", way.name(), lowest, when, mean, below, most, early,
                        earlyBelow, grudges));
                // What is ready so far: the big colonies take long.
                BalanceSimulation.write("low-cohesion-" + size + ".txt", out);
            }
        }
    }

    private static List<Cohesion.Score> colony(int size, RequestSimulation.Way way, Trouble trouble, int run) throws Exception {
        List<Cohesion.Score> scores = new ArrayList<>();
        try (Stage stage = BalanceSimulation.colony(size, 100 + run)) {
            RequestPlayer requests = new RequestPlayer(stage, way, 1000 + run);
            BalanceSimulation.Mayor mayor = new BalanceSimulation.Mayor(stage.player.getUUID(), new BalanceSimulation.Way(way.name(), way.talks(), 0), 0);
            int id = size;
            for (int day = 1; day <= DAYS; day++) {
                if (way == STOPPED && day >= STOPS) {
                    stage.requests.days.stayed(stage.player, stage.calendarTable.nearTicks());
                } else {
                    mayor.day(stage, day);
                    requests.day();
                }
                int fifth = Math.max(1, size / 5);
                if (trouble == Trouble.RAID && day == 5) {
                    go(stage, fifth, true);
                } else if (trouble == Trouble.RAIDS && day % 15 == 5) {
                    go(stage, fifth, true);
                    for (int i = 0; i < fifth; i++) {
                        id++;
                        stage.newcomer(id, "C" + id + " X");
                    }
                } else if (trouble == Trouble.LEAVING && day == 30 || trouble == Trouble.EARLY_LEAVING && day == 7) {
                    go(stage, size / 2, false);
                }
                stage.nextDay();
                stage.requests.days.check();
                scores.add(stage.cohesion.score(stage.colony));
            }
        }
        return scores;
    }

    /** Those the mayor is closest to are gone, dead or moved out. */
    private static void go(Stage stage, int count, boolean dead) {
        List<ICitizenData> closest = stage.citizens.stream().sorted(java.util.Comparator.comparingInt(
                (ICitizenData citizen) -> stage.friendship.rapport(citizen, stage.player.getUUID())).reversed()).limit(count).toList();
        for (ICitizenData citizen : closest) {
            stage.citizens.remove(citizen);
            if (dead) {
                stage.events.post(new ColonistDied(citizen));
            }
        }
    }

    @Test
    void five() throws Exception {
        sizes(5, 10);
    }
}
