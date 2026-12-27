package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.buildings.IBuilding;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.content.ContentLibrary;
import me.bytefox.hearthvalley.requests.RequestSimulation;
import me.bytefox.hearthvalley.village.Cohesion;
import me.bytefox.hearthvalley.village.CohesionTable;
import me.bytefox.hearthvalley.village.CohesionTable.Outcomes;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The approved balance played out over 90 days in colonies of 5, 25, 100 and 150: how close-knit each gets with a usual,
 * an attentive and an absent mayor, with two mayors, after a month away, and when the mod joins a big colony. Colonists
 * live and work by threes; each number is the mean of {@link #RUNS} colonies. Reports go to {@code build/reports/}.
 */
@Tag("slow")
class BalanceSimulation {
    private static final int RUNS = 3;
    /** The mayor goes round this many people, those closest to them. */
    private static final int CIRCLE = 20;
    /** What a request done gives with whoever asked, for the mayors who do one every so many days without the mod's own requests. */
    private static final int REQUEST = 8;

    /** A mayor's way: talks a day and a request done every so many days, 0 for none. */
    record Way(String name, int talks, int requestEvery) {
    }

    static final Way ABSENT = new Way("absent", 0, 0);
    static final Way TALKS = new Way("3 talks a day", 3, 0);
    static final Way USUAL = new Way("3 talks a day, a request a week", 3, 7);
    static final Way ATTENTIVE = new Way("10 talks a day, a request every 3 days", 10, 3);

    static Stage colony(int size, int seed) throws Exception {
        String[] names = new String[size];
        for (int i = 0; i < size; i++) {
            names[i] = "C" + i + " X";
        }
        Stage stage = new Stage(names);
        Dice.use(new Random(seed));
        for (int i = 0; i < size; i += 3) {
            IBuilding work = mock(IBuilding.class);
            IBuilding home = mock(IBuilding.class);
            for (int j = i; j < Math.min(size, i + 3); j++) {
                when(stage.citizens.get(j).getWorkBuilding()).thenReturn(work);
                when(stage.citizens.get(j).getHomeBuilding()).thenReturn(home);
            }
        }
        return stage;
    }

    /** One mayor's days: whom they talk to next, and when they did requests. */
    static final class Mayor {
        final UUID id;
        private final Way way;
        private int next;
        private int asked;
        private final Deque<Long> done = new ArrayDeque<>();

        Mayor(UUID id, Way way, int from) {
            this.id = id;
            this.way = way;
            this.next = from;
        }

        void day(Stage stage, int day) {
            int circle = Math.min(stage.citizens.size(), CIRCLE);
            for (int i = 0; i < Math.min(way.talks(), circle); i++) {
                stage.friendship.talked(stage.citizens.get(next++ % circle), id);
            }
            if (way.requestEvery() > 0 && day % way.requestEvery() == 0) {
                stage.friendship.change(stage.citizens.get(asked++ % circle), id, REQUEST);
                done.add(stage.day());
            }
        }

        Outcomes requests(Stage stage) {
            int lately = (int) done.stream().filter(day -> day > stage.day() - 28).count();
            return new Outcomes(lately, 0, 0, lately);
        }
    }

    static void write(String name, StringBuilder out) throws Exception {
        Path reports = Path.of("build", "reports");
        Files.createDirectories(reports);
        Files.writeString(reports.resolve(name), out.toString());
    }

    static int rapportOver(Stage stage, UUID player, int from) {
        return (int) stage.citizens.stream().filter(citizen -> stage.friendship.rapport(citizen, player) >= from).count();
    }

    /** How a mayor lives with the colony, and with its requests by the mod's own code. */
    private static final List<RequestSimulation.Way> MAYORS = List.of(RequestSimulation.ABSENT, RequestSimulation.USUAL, RequestSimulation.ATTENTIVE,
            new RequestSimulation.Way("3 talks, requests left without an answer", 3, 0, new double[] {0, 0, 0}, 0, 0, 0, 0, new double[] {0, 0}, 0));
    private static final int[] REQUEST_DAYS = {7, 14, 28, 60, 90};

    /** Other numbers for the same days, to compare. */
    private static Map<String, CohesionTable> variants() {
        Map<String, CohesionTable> variants = new java.util.LinkedHashMap<>();
        variants.put("as it is", CohesionTable.DEFAULT);
        variants.put("at least 15", with("\"atLeast\": 10", "\"atLeast\": 15"));
        variants.put("at least 20", with("\"atLeast\": 10", "\"atLeast\": 20"));
        variants.put("done to +10", with("\"done\": 15", "\"done\": 10"));
        variants.put("all at 3/4 done", with("\"doneShare\": 0.5", "\"doneShare\": 0.75"));
        variants.put("warmth full at 80", with("\"full\": 60", "\"full\": 80"));
        return variants;
    }

    private static CohesionTable with(String from, String to) {
        String json = ContentLibrary.bundled(CohesionTable.FILE);
        assertTrue(json.contains(from), from);
        return CohesionTable.parse(json.replace(from, to));
    }

    static void sizes(int size) throws Exception {
        int runs = size <= 25 ? 10 : RUNS;
        Map<String, CohesionTable> variants = variants();
        StringBuilder out = new StringBuilder("Cohesion of a colony of " + size + " with one player, mean of " + runs + " colonies, requests as the mod itself has them.\n"
                + "least-most: of the colonies; points: what each part adds; ended: done/no answer/failed/all over 28 days; T, V, F: fondness, talks, pairs of friends.\n");
        for (RequestSimulation.Way way : MAYORS) {
            double[][] sum = new double[91][18];
            double[][] other = new double[91][variants.size()];
            int[][] span = new int[91][2];
            List<String> steps = new java.util.ArrayList<>();
            List<Integer> whole = new java.util.ArrayList<>();
            for (int run = 0; run < runs; run++) {
                try (Stage stage = colony(size, 100 + run)) {
                    RequestPlayer requests = new RequestPlayer(stage, way, 1000 + run);
                    Mayor mayor = new Mayor(stage.player.getUUID(), new Way(way.name(), way.talks(), 0), 0);
                    int good = 0;
                    int top = 0;
                    int full = 0;
                    for (int day = 1; day <= 90; day++) {
                        mayor.day(stage, day);
                        requests.day();
                        stage.nextDay();
                        stage.requests.days.check();
                        Cohesion.Score score = stage.cohesion.score(stage.colony);
                        assertEquals(0, score.grudges(), "nobody bears a grudge for not being visited");
                        good = good == 0 && score.value() >= 65 ? day : good;
                        top = top == 0 && score.value() >= 90 ? day : top;
                        CohesionTable.Points points = score.points();
                        CohesionTable.Outcomes ended = score.requests();
                        full = full == 0 && points.done() >= 15 ? day : full;
                        double[] row = {score.value(), points.fondness(), points.talks(), points.friends(), points.done(), points.ignored(), points.failed(),
                                ended.done(), ended.ignored(), ended.failed(), ended.all(), score.fondness(), score.talks(), score.friends()};
                        for (int i = 0; i < row.length; i++) {
                            sum[day][i] += row[i] / runs;
                        }
                        int at = 0;
                        for (CohesionTable table : variants.values()) {
                            other[day][at++] += table.points(size, score.fondness(), score.talks(), score.friends(), ended, 0).value() / runs;
                        }
                        span[day][0] = run == 0 ? score.value() : Math.min(span[day][0], score.value());
                        span[day][1] = Math.max(span[day][1], score.value());
                    }
                    steps.add((good == 0 ? "-" : good) + "/" + (top == 0 ? "-" : top));
                    whole.add(full);
                }
            }
            out.append(String.format("%n%s%n day cohesion least-most  fond talks friends  done ignored failed   ended           T   V   F%n", way.name()));
            for (int day : new int[] {1, 2, 3, 4, 5, 7, 10, 14, 21, 28, 60, 90}) {
                double[] s = sum[day];
                out.append(String.format(java.util.Locale.ROOT, "%4d %8.0f %5d-%-5d %5.1f %5.1f %7.1f %5.1f %7.1f %6.1f   %4.1f/%.1f/%.1f/%.1f  %3.0f %3.0f %3.0f%n", day, s[0],
                        span[day][0], span[day][1], s[1], s[2], s[3], s[4], s[5], s[6], s[7], s[8], s[9], s[10], s[11], s[12], s[13]));
            }
            out.append("first day at 65/90 in each colony: ").append(steps).append("\nfirst day with all of the bonus for requests: ").append(whole).append('\n');
            int at = 0;
            for (String name : variants.keySet()) {
                out.append(String.format("%-20s", name));
                for (int day : REQUEST_DAYS) {
                    out.append(String.format(java.util.Locale.ROOT, " %3.0f", other[day][at]));
                }
                out.append('\n');
                at++;
            }
        }
        write("balance-" + size + ".txt", out);
    }

    @Test
    void five() throws Exception {
        sizes(5);
    }

    @Test
    void twentyFive() throws Exception {
        sizes(25);
    }

    @Test
    void talksAloneStopAtForty() throws Exception {
        try (Stage stage = colony(5, 1)) {
            UUID alex = stage.player.getUUID();
            StringBuilder out = new StringBuilder("Talks alone, a colonist talked to every day for 120 days through the menu\nday rapport\n");
            for (int day = 1; day <= 120; day++) {
                for (ICitizenData citizen : stage.citizens) {
                    stage.talk.open(stage.player, citizen);
                    for (String option : List.of("how", "work", "likes", "news", "bye")) {
                        stage.talk.answer(stage.player, citizen, option);
                    }
                }
                stage.nextDay();
                int most = stage.citizens.stream().mapToInt(citizen -> stage.friendship.rapport(citizen, alex)).max().orElseThrow();
                assertTrue(most <= 40, "day " + day + ": " + most);
                if (day % 10 == 0) {
                    out.append(String.format("%3d %d%n", day, most));
                }
            }
            write("balance-talks.txt", out);
        }
    }

    static void report(StringBuilder out, Stage stage, int day, UUID one, UUID two) {
        Cohesion.Score score = stage.cohesion.score(stage.colony);
        out.append(String.format("%3d %8d %2d %2d  %d/%d  %d/%d%n", day, score.value(), score.fondness(), score.talks(),
                rapportOver(stage, one, 20), rapportOver(stage, one, 40), rapportOver(stage, two, 20), rapportOver(stage, two, 40)));
    }

    /** The whole formula on a colony of 24, requests and grudges set by hand: the best mayor and the worst. */
    @Test
    void theWholeFormula() throws Exception {
        StringBuilder out = new StringBuilder("The whole formula, a colony of 24 with 12 pairs of friends; requests done, ignored, failed of all, and grudges set by hand\n"
                + "mayor  done ignored failed all  G  cohesion\n");
        try (Stage stage = colony(24, 5)) {
            UUID alex = stage.player.getUUID();
            for (int i = 0; i < 24; i += 2) {
                stage.bonds.nudge(stage.citizens.get(i), stage.citizens.get(i + 1), 60);
            }
            Outcomes[] hand = {Outcomes.NONE};
            stage.cohesion.requests(colony -> hand[0]);
            Map<List<Integer>, Integer> got = new java.util.LinkedHashMap<>();
            for (int[] row : new int[][] {{0, 0, 0, 0, 0}, {0, 20, 0, 20, 0}, {0, 15, 5, 20, 0}, {0, 0, 0, 0, 6}, {0, 15, 5, 20, 6}, {0, 0, 20, 20, 12},
                    {1, 0, 0, 1, 0}, {5, 0, 0, 5, 0}, {20, 0, 0, 20, 0}}) {
                hand[0] = new Outcomes(row[0], row[1], row[2], row[3]);
                for (int i = 0; i < 24; i++) {
                    stage.friendship.change(stage.citizens.get(i), alex, (i < row[4] ? -30 : 0) - stage.friendship.rapport(stage.citizens.get(i), alex));
                }
                int value = stage.cohesion.score(stage.colony).value();
                got.put(Arrays.stream(row).boxed().toList(), value);
                out.append(String.format("none  %5d %7d %6d %3d %2d  %d%n", row[0], row[1], row[2], row[3], row[4], value));
            }
            assertEquals(55, got.get(List.of(0, 0, 0, 0, 0)));
            assertEquals(50, got.get(List.of(0, 20, 0, 20, 0)), "nobody answered any");
            assertEquals(33, got.get(List.of(0, 15, 5, 20, 6)), "the worst mayor");
            assertEquals(35, got.get(List.of(0, 0, 20, 20, 12)));
            assertEquals(58, got.get(List.of(1, 0, 0, 1, 0)));
            assertEquals(70, got.get(List.of(5, 0, 0, 5, 0)));
            assertEquals(70, got.get(List.of(20, 0, 0, 20, 0)));
            hand[0] = new Outcomes(5, 0, 0, 5);
            stage.citizens.forEach(citizen -> stage.friendship.change(citizen, alex, 80 - stage.friendship.rapport(citizen, alex)));
            for (int day = 0; day < 28; day++) {
                for (int i = 0; i < 5; i++) {
                    stage.friendship.talked(stage.citizens.get((day * 5 + i) % 24), alex);
                }
                stage.passDays(1);
            }
            int best = stage.cohesion.score(stage.colony).value();
            out.append(String.format("best      5       0      0   5  0  %d%n", best));
            assertEquals(100, best);
        }
        write("balance-formula.txt", out);
    }

    /** As a player plays it: three people a day through the menu, two gifts a week, praise whenever there is a reason. */
    @Test
    void aMayorWithGiftsAndPraise() throws Exception {
        StringBuilder out = new StringBuilder("Three people a day through the menu, a liked gift for two of the closest five every week, praise when it is offered.\n"
                + "Skills and buildings don't grow on the stand: praise here comes of long work only.\n");
        for (int size : new int[] {25, 100}) {
            try (Stage stage = colony(size, 9)) {
                UUID alex = stage.player.getUUID();
                stage.citizens.forEach(citizen -> stage.job(citizen, "miner"));
                out.append(String.format("%n%d colonists%nday cohesion bonus-walk  over 20/40/60/80  praised gifts%n", size));
                int praised = 0;
                int gifts = 0;
                for (int day = 1; day <= 90; day++) {
                    for (int i = 0; i < 3; i++) {
                        ICitizenData citizen = stage.citizens.get((day * 3 + i) % Math.min(size, CIRCLE));
                        stage.talk.answer(stage.player, citizen, "how");
                        if (stage.talk.answer(stage.player, citizen, "praise").occasion().matches("praise(\\.(help|child|well|raid))?")) {
                            praised++;
                        }
                    }
                    for (int i = 0; i < 5; i++) {
                        ICitizenData citizen = stage.citizens.get(i);
                        if ((day + i) % 3 == 0 && stage.gifts.nextGiftIn(citizen, alex) == 0) {
                            var liked = stage.gifts.set(citizen).of(me.bytefox.hearthvalley.gifts.Taste.LIKE);
                            var gift = liked.stream().sorted().skip(gifts % liked.size()).findFirst().orElseThrow();
                            stage.gifts.gave(citizen, alex, Map.of(new net.minecraft.world.item.ItemStack(
                                    net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(gift))), 1));
                            gifts++;
                        }
                    }
                    stage.nextDay();
                    if (day % 10 == 0 || day == 14) {
                        out.append(String.format("%3d %8d %10.2f  %d/%d/%d/%d  %d %d%n", day, stage.cohesion.score(stage.colony).value(),
                                stage.village.report(stage.colony, alex).effect().walk(), rapportOver(stage, alex, 20), rapportOver(stage, alex, 40),
                                rapportOver(stage, alex, 60), rapportOver(stage, alex, 80), praised, gifts));
                    }
                }
            }
        }
        write("balance-gifts.txt", out);
    }
}
