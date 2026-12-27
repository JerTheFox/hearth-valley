package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.api.event.ColonistDied;
import me.bytefox.hearthvalley.calendar.Candles;
import me.bytefox.hearthvalley.calendar.Holiday;
import me.bytefox.hearthvalley.calendar.HolidayItem;
import me.bytefox.hearthvalley.calendar.HolidayNote;
import me.bytefox.hearthvalley.village.CohesionTable.Outcomes;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A year with all seven holidays in colonies of 5, 25, 100 and 150, for a usual, an attentive and an absent mayor: one
 * colonist dies on day 62, so there is a candle to light, and one comes on day 72, so there is a newcomer to help on
 * Founding Day. Each mayor has the same year three times, with no holidays at all, with the holidays let pass, and with
 * everything done (the absent one is in the game, as in balance.md, but talks to nobody; one more is not even that). Letting them pass must cost nothing. Reports go to
 * {@code build/minecraft-junit/build/reports/festivals-<mayor>-<size>.txt}. Run with
 * {@code ./gradlew test -PwithSlow --tests '*FestivalYearMayors*'}. A file for each mayor of the big colonies: Gradle finds the slow
 * classes by their files.
 */
@Tag("slow")
class FestivalYearMayorsSimulation {
    private static final int[] DAYS = {14, 30, 60, 90, 96, 101};
    private static final BalanceSimulation.Way AWAY = new BalanceSimulation.Way("away: not in the game", 0, 0);
    private static final int DEATH = 62;
    private static final int NEWCOMER = 72;
    private static final String OFF = "no holidays";
    private static final String PASS = "holidays let pass";
    private static final String KEPT = "holidays kept";
    /** What a year of a random colony differs by from another, in points of cohesion. */
    private static final double CHANCE = 2.5;
    private static final String[] JOBS = {"farmer", "miner", "builder", "baker", "fisherman", "knight", "lumberjack", "cook", "florist"};

    /** What balance.md expects of the cohesion on days 14, 30, 60 and 90. */
    private static final Map<BalanceSimulation.Way, String> EXPECTED = Map.of(BalanceSimulation.USUAL, "67-70/83-92/86-94/90-96",
            BalanceSimulation.ATTENTIVE, "78/91/94/95", BalanceSimulation.ABSENT, "49/55/55/55");

    @ParameterizedTest
    @ValueSource(ints = {5, 25})
    void usual(int size) throws Exception {
        year(size, BalanceSimulation.USUAL);
    }

    @ParameterizedTest
    @ValueSource(ints = {5, 25})
    void attentive(int size) throws Exception {
        year(size, BalanceSimulation.ATTENTIVE);
    }

    @ParameterizedTest
    @ValueSource(ints = {5, 25})
    void absent(int size) throws Exception {
        year(size, BalanceSimulation.ABSENT);
    }

    /** Not even in the game: the days pass on the server, but no mayor sees any of them. */
    @ParameterizedTest
    @ValueSource(ints = {5, 25})
    void away(int size) throws Exception {
        year(size, AWAY);
    }

    static void year(int size, BalanceSimulation.Way mayor) throws Exception {
        int runs = size <= 25 ? 6 : 3;
        StringBuilder out = new StringBuilder("A year with all seven holidays in a colony of " + size + ", mean of " + runs + " colonies.\n"
                + "A colonist dies on day " + DEATH + ", a newcomer comes on day " + NEWCOMER + ". now: as the game counts it, H: with the requests done counted.\n"
                + "friends: pairs of colonists; relations: all rapport between colonists; mayor: all rapport with the mayor; drop: the most a colonist's fell in a day.\n");
        boolean absent = mayor.talks() == 0;
        Map<String, double[][]> years = new HashMap<>();
        Map<String, Integer> drops = new HashMap<>();
        out.append(String.format("%n== %s; balance.md on days 14/30/60/90: %s%n", mayor.name(), EXPECTED.getOrDefault(mayor, "nothing said")));
        for (String way : absent ? List.of(OFF, PASS) : List.of(OFF, PASS, KEPT)) {
            double[][] sum = new double[DAYS.length][9];
            for (int run = 0; run < runs; run++) {
                drops.merge(way, one(size, 700 + run, mayor, way, sum, runs), Math::max);
            }
            years.put(way, sum);
            out.append(String.format("%n%s%nday    now      H  friends relations  mayor  over 20/40/60/80%n", way));
            for (int i = 0; i < DAYS.length; i++) {
                double[] s = sum[i];
                out.append(String.format("%3d %6.1f %6.1f %8.1f %9.0f %6.0f  %.1f/%.1f/%.1f/%.1f%n", DAYS[i], s[0], s[1], s[2], s[3], s[4], s[5], s[6], s[7], s[8]));
            }
            out.append("drop ").append(drops.get(way)).append('\n');
        }
        BalanceSimulation.write("festivals-" + (mayor == AWAY ? "away" : absent ? "absent" : mayor == BalanceSimulation.USUAL ? "usual" : "attentive") + "-" + size + ".txt", out);
        for (int i = 0; i < DAYS.length; i++) {
            double[] off = years.get(OFF)[i];
            double[] pass = years.get(PASS)[i];
            String when = size + " colonists, " + mayor.name() + ", day " + DAYS[i];
            assertTrue(pass[0] >= off[0] - CHANCE, when + ": cohesion " + pass[0] + " with the holidays let pass, " + off[0] + " with none");
            if (absent) {
                assertEquals(0, pass[4], when + ": nobody holds it against a mayor who wasn't there");
            }
        }
        assertTrue(drops.get(PASS) <= drops.get(OFF), "a holiday let pass takes friendship: " + drops);
    }

    /** One colony's year; the most a colonist's rapport with the mayor fell from one day to the next. */
    private static int one(int size, int seed, BalanceSimulation.Way way, String holidays, double[][] sum, int runs) throws Exception {
        try (Stage stage = BalanceSimulation.colony(size, seed)) {
            UUID mayor = stage.player.getUUID();
            for (int i = 0; i < size; i++) {
                FestivalYearSimulation.works(stage, stage.citizens.get(i), JOBS[i % JOBS.length], 10 + i % 30);
            }
            stage.calendar.festive(() -> !holidays.equals(OFF));
            stage.offline = way == AWAY;
            List<Long> done = new ArrayList<>();
            Map<Integer, Integer> before = new HashMap<>();
            List<String> kept = new ArrayList<>();
            ICitizenData newcomer = null;
            String dead = "";
            int drop = 0;
            int at = 0;
            for (int day = 1; day <= DAYS[DAYS.length - 1]; day++) {
                if (day == DEATH) {
                    ICitizenData last = stage.citizens.getLast();
                    dead = last.getName();
                    stage.events.post(new ColonistDied(last));
                    stage.citizens.remove(last);
                }
                if (day == NEWCOMER) {
                    newcomer = stage.newcomer(size + 1, "N X");
                    FestivalYearSimulation.works(stage, newcomer, "farmer", 5);
                    var home = stage.citizens.getFirst().getHomeBuilding();
                    var work = stage.citizens.getFirst().getWorkBuilding();
                    when(newcomer.getHomeBuilding()).thenReturn(home);
                    when(newcomer.getWorkBuilding()).thenReturn(work);
                }
                stage.calendar.next(stage.colony);
                if (way.talks() > 0) {
                    FestivalYearSimulation.usual(stage, day, way.talks());
                }
                if (way.requestEvery() > 0 && day % way.requestEvery() == 0) {
                    stage.friendship.change(stage.citizens.get(done.size() % Math.min(20, stage.citizens.size())), mayor, 8);
                    done.add(stage.day());
                }
                if (holidays.equals(KEPT)) {
                    String today = stage.holidays.today(stage.colony).map(Holiday::id).orElse("");
                    int friendship = total(stage, mayor);
                    FestivalYearSimulation.holiday(stage, true);
                    if (today.equals("founding")) {
                        FestivalYearSimulation.help(stage, newcomer, false);
                    }
                    if (today.equals("remembrance")) {
                        candle(stage, mayor, dead);
                    }
                    if (!today.isEmpty()) {
                        kept.add(day + " " + today + " " + (total(stage, mayor) - friendship));
                    }
                }
                for (ICitizenData citizen : stage.citizens) {
                    int rapport = stage.friendship.rapport(citizen, mayor);
                    drop = Math.max(drop, before.getOrDefault(citizen.getId(), rapport) - rapport);
                    before.put(citizen.getId(), rapport);
                }
                if (day == DAYS[at]) {
                    long today = stage.day();
                    stage.cohesion.requests(colony -> Outcomes.NONE);
                    double now = stage.cohesion.score(stage.colony).value();
                    int lately = (int) done.stream().filter(one -> one > today - 28).count();
                    stage.cohesion.requests(colony -> new Outcomes(lately, 0, 0, lately));
                    double counted = stage.cohesion.score(stage.colony).value();
                    double relations = stage.citizens.stream().flatMap(one -> stage.bonds.relationsOf(one).values().stream()).mapToInt(Integer::intValue).sum() / 2.0;
                    double[] row = {now, counted, FestivalYearSimulation.pairs(stage), relations, total(stage, mayor), BalanceSimulation.rapportOver(stage, mayor, 20),
                            BalanceSimulation.rapportOver(stage, mayor, 40), BalanceSimulation.rapportOver(stage, mayor, 60),
                            BalanceSimulation.rapportOver(stage, mayor, 80)};
                    for (int i = 0; i < row.length; i++) {
                        sum[at][i] += row[i] / runs;
                    }
                    at = Math.min(at + 1, DAYS.length - 1);
                }
                stage.nextDay();
                // The mocks keep every call made to them: a year of a big colony would not fit in memory.
                org.mockito.Mockito.clearInvocations(stage.colony, stage.colony.getCitizenManager(), stage.colony.getPermissions(), stage.player);
            }
            if (holidays.equals(KEPT)) {
                assertEquals(7, kept.size(), "seven holidays in a year: " + kept);
                assertTrue(stage.calendarPages.page(stage.colony, mayor).past().stream().anyMatch(past -> past.event().equals("gift_exchange.found")), "the present was opened");
            }
            return drop;
        }
    }

    private static int total(Stage stage, UUID mayor) {
        return stage.citizens.stream().mapToInt(citizen -> stage.friendship.rapport(citizen, mayor)).sum();
    }

    /** For the one who died this year, by the place they are remembered at. */
    private static void candle(Stage stage, UUID mayor, String dead) {
        var pockets = stage.inventory(mayor);
        pockets.clearContent();
        assertTrue(stage.calendarPages.ask(stage.colony, stage.player, "candle:" + Candles.id(stage.calendar, stage.colony, dead)));
        HolidayNote note = HolidayItem.read(pockets.getItem(0)).orElseThrow();
        stage.candles.put(stage.remembrance, stage.level(), new BlockPos(10, 0, 0), note, "Alex");
        pockets.clearContent();
        assertEquals(1, Candles.standing(stage.calendar, stage.colony));
    }
}
