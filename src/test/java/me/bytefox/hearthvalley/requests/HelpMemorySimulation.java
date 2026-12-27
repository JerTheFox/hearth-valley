package me.bytefox.hearthvalley.requests;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.content.ContentLibrary;
import me.bytefox.hearthvalley.memory.HelpMemory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Not a check but a report: how often one player hears of their help over twelve weeks, in colonies of 5, 25 and 100, by the
 * real schedule of requests, with other chances and pauses beside those of the mod. Who does how much is as in
 * {@link RequestSimulation}. Written to {@code build/reports/help-memory.txt}. Run with
 * {@code ./gradlew test -PwithSlow --tests '*HelpMemorySimulation*'}.
 */
@Tag("slow")
class HelpMemorySimulation {
    private static final RequestTable TABLE = RequestTable.parse(ContentLibrary.bundled(RequestTable.FILE));
    private static final int DAYS = 84;
    /** The first four weeks there is little to remember yet; they aren't counted. */
    private static final int FROM = 28;
    private static final int SEEDS = 40;
    /** The mayor goes round this many people, those closest to them, as in BalanceSimulation. */
    private static final int CIRCLE = 20;
    private static final UUID PLAYER = new UUID(0, 1);
    private static final int KINDS = RequestKind.values().length;

    /**
     * @param talks colonists greeted a day
     * @param does  the share of requests they take and do
     */
    private record Way(String name, int talks, double does) {
    }

    private record Rule(double chance, int quiet) {
    }

    /** @param most lines from one colonist, and the same line from one, in the eight weeks */
    private record Heard(int greetings, int lines, int most, int same) {
    }

    private static Heard play(int size, Way way, Rule rule, int seed) {
        Random random = new Random(seed);
        Dice.use(new Random(1000 + seed));
        RequestSchedule schedule = new RequestSchedule();
        int[][] count = new int[size][KINDS];
        int[][] since = new int[size][KINDS];
        boolean[][] tells = new boolean[size][KINDS];
        int[] said = new int[size];
        Arrays.fill(said, -1000);
        int[] lines = new int[size];
        int[][] same = new int[size][KINDS];
        int greetings = 0;
        int next = 0;
        for (int day = 1; day <= DAYS; day++) {
            int today = day;
            List<RequestSchedule.Asker> askers = IntStream.range(0, size)
                    .mapToObj(id -> new RequestSchedule.Asker(id, id < CIRCLE, id % 10 == 9)).toList();
            for (RequestSchedule.Asked asked : schedule.day(TABLE, day, List.of(PLAYER), size, 0, askers, (citizen, kind, difficulty) -> true)) {
                if (random.nextDouble() >= way.does()) {
                    continue;
                }
                int kind = asked.kind().ordinal();
                int others = switch (asked.kind()) {
                    case BRING, HUNT -> 0;
                    case CHECK_ON -> 1;
                    case DELIVER -> asked.difficulty() == Difficulty.EASY ? 1 : 3;
                    case RECONCILE -> random.nextInt(3) == 0 ? 2 : 1;
                };
                Set<Integer> about = new HashSet<>(List.of(asked.citizen()));
                while (about.size() <= others) {
                    about.add(random.nextInt(size));
                }
                for (int who : about) {
                    int left = left(count, since, who, kind, today);
                    boolean speaks = asked.kind() == RequestKind.RECONCILE ? others == 1 || who != asked.citizen() : who == asked.citizen();
                    tells[who][kind] = speaks || left > 0 && tells[who][kind];
                    count[who][kind] = Math.min(HelpMemory.MOST, left + 1);
                    since[who][kind] = today;
                }
            }
            int circle = Math.min(size, CIRCLE);
            for (int i = 0; i < Math.min(way.talks(), circle); i++) {
                int who = next++ % circle;
                greetings += day > FROM ? 1 : 0;
                List<Integer> weighed = new ArrayList<>();
                int best = 0;
                for (int kind = 0; kind < KINDS; kind++) {
                    int left = tells[who][kind] ? left(count, since, who, kind, today) : 0;
                    best = Math.max(best, left);
                    for (int point = 0; point < left; point++) {
                        weighed.add(kind);
                    }
                }
                if (day - said[who] < rule.quiet() || random.nextDouble() >= rule.chance() * best) {
                    continue;
                }
                said[who] = day;
                if (day > FROM) {
                    lines[who]++;
                    same[who][weighed.get(random.nextInt(weighed.size()))]++;
                }
            }
        }
        return new Heard(greetings, Arrays.stream(lines).sum(), Arrays.stream(lines).max().orElse(0),
                Arrays.stream(same).flatMapToInt(Arrays::stream).max().orElse(0));
    }

    private static int left(int[][] count, int[][] since, int who, int kind, int today) {
        return Math.max(0, count[who][kind] - (today - since[who][kind]) / HelpMemory.FADES);
    }

    @AfterEach
    void plainDice() {
        Dice.use(null);
    }

    @Test
    void howOftenHelpComesUp() throws Exception {
        StringBuilder out = new StringBuilder("Weeks 5 to 12, mean of " + SEEDS + " colonies. Most: lines from one colonist in those eight weeks, "
                + "Same: the same line from one.\n| Way | Colonists | Chance | Quiet days | Lines a week | Of greetings | Most | Same |\n|---|---:|---:|---:|---:|---:|---:|---:|\n");
        Rule own = new Rule(HelpMemory.CHANCE, HelpMemory.QUIET_DAYS);
        List<Rule> rules = new ArrayList<>(List.of(own));
        for (double chance : new double[] {0.05, 0.1, 0.15, 0.2}) {
            for (int quiet : new int[] {1, 7, 14}) {
                rules.add(new Rule(chance, quiet));
            }
        }
        for (Rule rule : rules) {
            for (Way way : List.of(new Way("usual", 3, 0.54), new Way("attentive", 10, 1))) {
                for (int size : new int[] {5, 25, 100}) {
                    List<Heard> all = IntStream.range(0, SEEDS).mapToObj(seed -> play(size, way, rule, seed)).toList();
                    double lines = all.stream().mapToInt(Heard::lines).average().orElse(0);
                    double greetings = all.stream().mapToInt(Heard::greetings).average().orElse(1);
                    out.append(String.format(Locale.ROOT, "| %s | %d | %.2f | %d | %.2f | %.0f %% | %.1f | %.1f |%n", way.name(), size, rule.chance(), rule.quiet(),
                            lines / 8, 100 * lines / greetings, all.stream().mapToInt(Heard::most).average().orElse(0),
                            all.stream().mapToInt(Heard::same).average().orElse(0)));
                    if (rule == own) {
                        assertTrue(lines / greetings < 0.15, "one greeting in seven at most");
                    }
                }
            }
        }
        Path reports = Path.of("build", "reports");
        Files.createDirectories(reports);
        Files.writeString(reports.resolve("help-memory.txt"), out.toString());
    }
}
