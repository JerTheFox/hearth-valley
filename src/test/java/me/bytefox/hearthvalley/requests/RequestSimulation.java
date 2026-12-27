package me.bytefox.hearthvalley.requests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToDoubleFunction;
import java.util.stream.IntStream;

import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.content.ContentLibrary;
import me.bytefox.hearthvalley.friendship.FriendshipLevels;
import me.bytefox.hearthvalley.requests.RequestSchedule.Asked;
import me.bytefox.hearthvalley.requests.RequestSchedule.Asker;
import me.bytefox.hearthvalley.village.CohesionTable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Not a check but a report: twelve weeks of requests in colonies of 1 to 150 with 1 to 20 players, by the real schedule
 * and settings, without the stand. What players do with requests, how long each takes and how often they guess right are
 * assumptions, named here. Written to {@code build/reports/requests.txt}. Run with
 * {@code ./gradlew test -PwithSlow --tests '*RequestSimulation*'}.
 */
@Tag("slow")
public class RequestSimulation {
    private static final RequestTable TABLE = RequestTable.parse(ContentLibrary.bundled(RequestTable.FILE));
    private static final FriendshipLevels LEVELS = FriendshipLevels.parse(ContentLibrary.bundled(FriendshipLevels.FILE));
    private static final CohesionTable COHESION = CohesionTable.parse(ContentLibrary.bundled(CohesionTable.FILE));
    private static final HuntTargets HUNTS = HuntTargets.parse(ContentLibrary.bundled(HuntTargets.FILE));
    private static final int WEEKS = 12;
    private static final int DAYS = WEEKS * 7;
    private static final int SEEDS = 20;
    private static final int[] SIZES = {1, 5, 25, 100, 150};
    private static final int[] PLAYERS = {1, 2, 4, 20};
    /** Pairs of friends in a settled colony of each size, from the cohesion simulation of 24.12.2026. */
    private static final Map<Integer, Integer> FRIENDS = Map.of(1, 0, 5, 4, 25, 13, 100, 48, 150, 74);
    /** The mayor goes round this many people, those closest to them, as in BalanceSimulation. */
    private static final int CIRCLE = 20;
    private static final int GIFT = 4;

    /**
     * How a player lives with requests.
     *
     * @param talks   talks a day
     * @param notices the chance to notice a free request on a day
     * @param takes   the chance to take one noticed, by difficulty
     * @param refuses the chance to say no to one noticed and not taken; otherwise it is left without an answer
     * @param works   the chance to do requests on a day
     * @param minutes for requests on such a day
     * @param drops   the chance to give up one taken
     * @param guess   the chance to guess how to talk to someone, the first time and the second; the third is what is left
     * @param gifts   liked gifts a week, to compare
     */
    public record Way(String name, int talks, double notices, double[] takes, double refuses, double works, double minutes, double drops,
               double[] guess, int gifts) {
    }

    public static final Way ATTENTIVE = new Way("attentive", 10, 1, new double[] {1, 1, 1}, 0, 1, 14, 0, new double[] {0.8, 0.9}, 10);
    public static final Way USUAL = new Way("usual", 3, 0.6, new double[] {0.9, 0.7, 0.5}, 0.5, 0.6, 8, 0.05, new double[] {0.6, 0.75}, 2);
    /** In the game, but leaves the colony's people alone. */
    public static final Way ABSENT = new Way("absent", 0, 0, new double[] {0, 0, 0}, 0, 0, 0, 0, new double[] {0, 0}, 0);

    /** Minutes a request takes with the way there and back; so chosen that the mean is the 6.7 of balance.md. */
    public static double minutes(RequestKind kind, Difficulty difficulty) {
        return switch (kind) {
            case CHECK_ON -> 4;
            case DELIVER -> difficulty == Difficulty.EASY ? 4.5 : 7;
            case BRING -> difficulty == Difficulty.EASY ? 5 : difficulty == Difficulty.MEDIUM ? 8 : 14;
            case RECONCILE -> 8;
            case HUNT -> difficulty == Difficulty.MEDIUM ? 9 : 18;
        };
    }

    /** A second or a third visit to those not reconciled yet. */
    public static final double ANOTHER_VISIT = 4;

    /** Someone to visit or take things to takes another person, three of them three, a pair to reconcile two. */
    public static boolean possible(RequestKind kind, Difficulty difficulty, int size) {
        return switch (kind) {
            case CHECK_ON -> size >= 2;
            case DELIVER -> size >= (difficulty == Difficulty.MEDIUM ? 4 : 2);
            case RECONCILE -> size >= 3;
            case BRING, HUNT -> true;
        };
    }

    private enum End {
        DONE, FAILED, GIVEN_UP, REFUSED, IGNORED
    }

    private static final class Request {
        final Asked asked;
        final int day;
        final Set<Integer> refused = new HashSet<>();
        int player = -1;
        int last;
        double left;
        boolean dropped;
        final int[] wrong = new int[2];
        final boolean[] right = new boolean[2];

        Request(Asked asked, int day) {
            this.asked = asked;
            this.day = day;
            this.left = minutes(asked.kind(), asked.difficulty());
        }

        RequestTable.Terms terms() {
            return TABLE.difficulties().get(asked.difficulty());
        }
    }

    /** What twelve weeks of one colony came to; sums over them, the longest waits in days. */
    private static final class Outcome {
        int asked;
        final Map<End, Integer> ends = new EnumMap<>(End.class);
        final Map<RequestKind, Integer> kinds = new EnumMap<>(RequestKind.class);
        final Map<RequestKind, Integer> pause = new EnumMap<>(RequestKind.class);
        int taken;
        int quiet;
        double minutes;
        double busiestWeek;
        int emeralds;
        /** What each player was paid each week. */
        final List<Integer> weeks = new ArrayList<>();
        int things;
        int good;
        int points;
        int talkPoints;
        final double[] cohesion = new double[4];

        int end(End end) {
            return ends.getOrDefault(end, 0);
        }
    }

    private static final class Colony {
        final RequestTable table;
        final int size;
        final int players;
        final Way way;
        final Random random;
        final boolean reconcile;
        final boolean requests;
        /** The part of the colonists who ask to hunt more often. */
        final double eager;
        final RequestSchedule schedule = new RequestSchedule();
        final List<UUID> ids;
        final List<Request> open = new ArrayList<>();
        /** Rapport and days since the last contact, by player and colonist. */
        final int[][] rapport;
        final int[][] silent;
        final int[] next;
        final double[] week;
        /** Emeralds paid to each player this week. */
        final int[] paid;
        final Deque<Set<Integer>> talks = new ArrayDeque<>();
        final Deque<Map<End, Integer>> lately = new ArrayDeque<>();
        final Outcome out = new Outcome();

        Colony(RequestTable table, int size, int players, Way way, int seed, boolean reconcile, boolean requests, double eager) {
            this.table = table;
            this.size = size;
            this.players = players;
            this.way = way;
            this.random = new Random(1000 + seed);
            this.reconcile = reconcile;
            this.requests = requests;
            this.eager = eager;
            this.ids = IntStream.range(0, players).mapToObj(i -> new UUID(0, i + 1)).toList();
            this.rapport = new int[players][size];
            this.silent = new int[players][size];
            this.next = new int[players];
            this.week = new double[players];
            this.paid = new int[players];
            Dice.use(new Random(seed));
        }

        boolean chance(double chance) {
            return random.nextDouble() < chance;
        }

        boolean possible(RequestKind kind, Difficulty difficulty) {
            return (reconcile || kind != RequestKind.RECONCILE) && RequestSimulation.possible(kind, difficulty, size);
        }

        void end(Request request, End end) {
            open.remove(request);
            out.ends.merge(end, 1, Integer::sum);
            lately.getLast().merge(end, 1, Integer::sum);
            if (request.player < 0) {
                return;
            }
            RequestTable.Terms terms = request.terms();
            int change = end == End.DONE ? terms.done() : end == End.FAILED ? terms.failed() : terms.givenUp();
            change(request.player, request.asked.citizen(), change);
            out.points += change;
            if (end == End.DONE) {
                RewardDraw draw = RewardDraw.of(terms, random);
                if (draw.thing()) {
                    out.things += terms.thing().good() ? 0 : 1;
                    out.good += terms.thing().good() ? 1 : 0;
                }
                out.emeralds += draw.emeralds();
                paid[request.player] += draw.emeralds();
            }
        }

        void change(int player, int citizen, int by) {
            rapport[player][citizen] = Math.max(-100, Math.min(100, rapport[player][citizen] + by));
            silent[player][citizen] = 0;
        }

        Outcome play() {
            return play(DAYS);
        }

        Outcome play(int days) {
            Map<RequestKind, Integer> lastOf = new EnumMap<>(RequestKind.class);
            int lastAsked = 0;
            for (int day = 1; day <= days; day++) {
                int today = day;
                talks.add(new HashSet<>());
                lately.add(new EnumMap<>(End.class));
                if (talks.size() > 28) {
                    talks.removeFirst();
                    lately.removeFirst();
                }
                for (Request request : List.copyOf(open)) {
                    if (request.player < 0 && table.gone(request.day, day)) {
                        end(request, request.refused.isEmpty() ? End.IGNORED : End.REFUSED);
                    } else if (request.player >= 0 && day > request.last) {
                        schedule.failed(table, request.asked.citizen(), ids.get(request.player), day);
                        end(request, End.FAILED);
                    }
                }
                if (requests) {
                    int free = (int) open.stream().filter(request -> request.player < 0).count();
                    List<Asked> asked = schedule.day(table, day, ids, size, free, askers(), new RequestSchedule.Possible() {
                        @Override
                        public boolean test(int citizen, RequestKind kind, Difficulty difficulty) {
                            return possible(kind, difficulty);
                        }

                        @Override
                        public double eagerness(int citizen, RequestKind kind) {
                            return kind == RequestKind.HUNT && citizen < eager * size ? HUNTS.eager().times() : 1;
                        }
                    });
                    assertTrue(free + asked.size() <= table.freeAtOnce(players));
                    for (Asked each : asked) {
                        open.add(new Request(each, day));
                        out.asked++;
                        out.kinds.merge(each.kind(), 1, Integer::sum);
                        out.pause.merge(each.kind(), day - lastOf.getOrDefault(each.kind(), 0), Math::max);
                        lastOf.put(each.kind(), day);
                        out.quiet = Math.max(out.quiet, day - lastAsked);
                        lastAsked = day;
                    }
                }
                List<Integer> order = new ArrayList<>(IntStream.range(0, players).boxed().toList());
                Collections.shuffle(order, random);
                for (int player : order) {
                    talk(player);
                    choose(player, today);
                    work(player, today);
                }
                night(day);
            }
            int quiet = days - lastAsked;
            out.quiet = Math.max(out.quiet, quiet);
            for (RequestKind kind : RequestKind.values()) {
                out.pause.merge(kind, days - lastOf.getOrDefault(kind, 0), Math::max);
            }
            return out;
        }

        List<Asker> askers() {
            Set<Integer> busy = new HashSet<>();
            open.forEach(request -> busy.add(request.asked.citizen()));
            return IntStream.range(0, size).filter(id -> !busy.contains(id)).mapToObj(id -> new Asker(id,
                    IntStream.range(0, players).anyMatch(player -> rapport[player][id] >= 5), id % 10 == 9)).toList();
        }

        void talk(int player) {
            int circle = Math.min(size, CIRCLE);
            for (int i = 0; i < Math.min(way.talks(), circle); i++) {
                int citizen = next[player]++ % circle;
                int gives = LEVELS.talk(rapport[player][citizen]);
                change(player, citizen, gives);
                out.talkPoints += gives;
                silent[player][citizen] = 0;
                Set<Integer> today = talks.getLast();
                long week = talks.stream().skip(Math.max(0, talks.size() - 7)).filter(day -> day.contains(citizen)).count();
                if (today.size() < COHESION.talks().aDay() && week < COHESION.talks().aWeekWithOne()) {
                    today.add(citizen);
                }
            }
        }

        void choose(int player, int day) {
            for (Request request : List.copyOf(open)) {
                int citizen = request.asked.citizen();
                long taken = open.stream().filter(each -> each.player == player).count();
                if (request.player >= 0 || request.refused.contains(player) || !schedule.asks(citizen, ids.get(player), day)
                        || !chance(way.notices())) {
                    continue;
                }
                if (!chance(way.takes()[request.asked.difficulty().ordinal()])) {
                    if (chance(way.refuses())) {
                        request.refused.add(player);
                    }
                } else if (table.mayTake((int) taken)) {
                    request.player = player;
                    request.last = day + request.terms().days();
                    request.dropped = chance(way.drops());
                    silent[player][citizen] = 0;
                    out.taken++;
                }
            }
        }

        void work(int player, int day) {
            double minutes = chance(way.works()) ? way.minutes() : 0;
            for (Request request : open.stream().filter(each -> each.player == player).sorted((a, b) -> Integer.compare(a.last, b.last)).toList()) {
                if (request.dropped) {
                    end(request, End.GIVEN_UP);
                    continue;
                }
                double spent = Math.min(minutes, request.left);
                minutes -= spent;
                request.left -= spent;
                out.minutes += spent;
                week[player] += spent;
                if (spent > 0 && request.left <= 0 && (request.asked.kind() != RequestKind.RECONCILE || reconciled(request, day))) {
                    silent[player][request.asked.citizen()] = 0;
                    end(request, End.DONE);
                }
            }
        }

        /** A visit to both: each guessed or not; the third wrong guess fails it. */
        boolean reconciled(Request request, int day) {
            for (int i = 0; i < 2; i++) {
                if (!request.right[i]) {
                    request.right[i] = request.wrong[i] >= 2 || chance(way.guess()[request.wrong[i]]);
                    request.wrong[i] += request.right[i] ? 0 : 1;
                }
            }
            if (request.wrong[0] + request.wrong[1] >= 3) {
                schedule.failed(table, request.asked.citizen(), ids.get(request.player), day);
                end(request, End.FAILED);
                return false;
            }
            request.left = ANOTHER_VISIT;
            return request.right[0] && request.right[1];
        }

        void night(int day) {
            for (int player = 0; player < players; player++) {
                for (int citizen = 0; citizen < size; citizen++) {
                    if (rapport[player][citizen] == 0) {
                        continue;
                    }
                    silent[player][citizen]++;
                    int now = LEVELS.cooled(rapport[player][citizen], silent[player][citizen]);
                    rapport[player][citizen] = LEVELS.forgiven(now, silent[player][citizen]);
                }
            }
            if (day % 7 == 0) {
                out.busiestWeek = Math.max(out.busiestWeek, Arrays.stream(week).max().orElse(0));
                Arrays.fill(week, 0);
                Arrays.stream(paid).forEach(out.weeks::add);
                Arrays.fill(paid, 0);
            }
            int at = day == 7 ? 0 : day == 28 ? 1 : day == 56 ? 2 : day == 84 ? 3 : -1;
            if (at >= 0) {
                out.cohesion[at] = cohesion();
            }
        }

        double cohesion() {
            double fondness = IntStream.range(0, size).map(citizen -> IntStream.range(0, players).map(player -> rapport[player][citizen]).max().orElse(0))
                    .boxed().sorted(Collections.reverseOrder()).limit(COHESION.fondness().circle()).mapToInt(Integer::intValue).average().orElse(0);
            int grudges = (int) IntStream.range(0, size).filter(citizen -> IntStream.range(0, players).map(player -> rapport[player][citizen])
                    .average().orElse(0) <= COHESION.grudges().from()).count();
            int talked = talks.stream().mapToInt(Set::size).sum();
            return COHESION.points(size, fondness, talked, FRIENDS.get(size), ended(), grudges).value();
        }

        private CohesionTable.Outcomes ended() {
            Map<End, Integer> sum = new EnumMap<>(End.class);
            lately.forEach(day -> day.forEach((end, count) -> sum.merge(end, count, Integer::sum)));
            return new CohesionTable.Outcomes(sum.getOrDefault(End.DONE, 0), sum.getOrDefault(End.IGNORED, 0), sum.getOrDefault(End.FAILED, 0),
                    sum.values().stream().mapToInt(Integer::intValue).sum());
        }
    }

    private final StringBuilder out = new StringBuilder();

    @AfterEach
    void plainDice() {
        Dice.use(null);
    }

    private void line(String format, Object... args) {
        out.append(String.format(Locale.ROOT, format, args)).append('\n');
    }

    private final Map<List<Object>, List<Outcome>> played = new HashMap<>();

    private List<Outcome> runs(RequestTable table, int size, int players, Way way, boolean reconcile, boolean requests) {
        return runs(table, size, players, way, reconcile, requests, 0);
    }

    private List<Outcome> runs(RequestTable table, int size, int players, Way way, boolean reconcile, boolean requests, double eager) {
        return played.computeIfAbsent(List.of(table, size, players, way.name(), reconcile, requests, eager), key -> IntStream.rangeClosed(1, SEEDS)
                .mapToObj(seed -> new Colony(table, size, players, way, seed, reconcile, requests, eager).play()).toList());
    }

    private static RequestTable with(String from, String to) {
        String json = ContentLibrary.bundled(RequestTable.FILE);
        assertTrue(json.contains(from), from);
        return RequestTable.parse(json.replace(from, to));
    }

    private static double mean(List<Outcome> runs, ToDoubleFunction<Outcome> of) {
        return runs.stream().mapToDouble(of).average().orElse(0);
    }

    private static double most(List<Outcome> runs, ToDoubleFunction<Outcome> of) {
        return runs.stream().mapToDouble(of).max().orElse(0);
    }

    @Test
    void twelveWeeks() throws Exception {
        assertEquals(6.7, meanMinutes(), 0.05, "a request takes as long as balance.md reckons");
        for (Way way : List.of(ATTENTIVE, USUAL, ABSENT)) {
            line("## %s: per player per week, mean of %d colonies over %d weeks", way.name(), SEEDS, WEEKS);
            line("| Colonists | Players | Asked | Taken | Done | Failed | Given up | Refused | Ignored | Minutes | Busiest week | Emeralds | Things | Good things | Rapport | Talks rapport | Gifts rapport |");
            line("|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|");
            for (int size : SIZES) {
                for (int players : PLAYERS) {
                    List<Outcome> runs = runs(TABLE, size, players, way, true, true);
                    double per = players * WEEKS;
                    line("| %d | %d | %.1f | %.1f | %.1f | %.2f | %.2f | %.1f | %.1f | %.0f | %.0f | %.0f | %.2f | %.2f | %.0f | %.0f | %d |", size, players,
                            mean(runs, r -> r.asked) / per, mean(runs, r -> r.taken) / per, mean(runs, r -> r.end(End.DONE)) / per,
                            mean(runs, r -> r.end(End.FAILED)) / per, mean(runs, r -> r.end(End.GIVEN_UP)) / per,
                            mean(runs, r -> r.end(End.REFUSED)) / per, mean(runs, r -> r.end(End.IGNORED)) / per,
                            mean(runs, r -> r.minutes) / per, mean(runs, r -> r.busiestWeek), mean(runs, r -> r.emeralds) / per,
                            mean(runs, r -> r.things) / per, mean(runs, r -> r.good) / per, mean(runs, r -> r.points) / per,
                            mean(runs, r -> r.talkPoints) / per, way.gifts() * GIFT);
                }
            }
            line("");
        }
        kinds("a pair to reconcile whenever there are three", TABLE, true, SIZES, PLAYERS);
        kinds("nobody to reconcile", TABLE, false, SIZES, new int[] {1});
        kinds("reconcile weighs as the others, as before decision-68",
                with("\"reconcile\": {\"weight\": 2", "\"reconcile\": {\"weight\": 1"), true, new int[] {25}, PLAYERS);
        kinds("whoever was let down asks again in 7 days", with("\"waryDays\": 14", "\"waryDays\": 7"), true, new int[] {1, 5}, new int[] {1});
        line("## Cohesion on days 7, 28, 56 and 84: without requests -> with them");
        line("| Colonists | Players | Way | 7 | 28 | 56 | 84 |");
        line("|---:|---:|---|---|---|---|---|");
        for (int size : SIZES) {
            for (int players : new int[] {1, 4, 20}) {
                for (Way way : List.of(ATTENTIVE, USUAL, ABSENT, new Way("3 talks, no requests", 3, 0, ABSENT.takes(), 0, 0, 0, 0, ABSENT.guess(), 0))) {
                    List<Outcome> without = runs(TABLE, size, players, way, true, false);
                    List<Outcome> with = runs(TABLE, size, players, way, true, true);
                    StringBuilder row = new StringBuilder(String.format("| %d | %d | %s |", size, players, way.name()));
                    for (int i = 0; i < 4; i++) {
                        int at = i;
                        row.append(String.format(Locale.ROOT, " %.0f -> %.0f |", mean(without, r -> r.cohesion[at]), mean(with, r -> r.cohesion[at])));
                    }
                    out.append(row).append('\n');
                }
            }
        }
        Path reports = Path.of("build", "reports");
        Files.createDirectories(reports);
        Files.writeString(reports.resolve("requests.txt"), out.toString());
    }

    /** The money of a week against balance.md: 7.7 emeralds a request, 5, 4.5 and 4.25 requests for each of 1, 2 and 4 players. */
    @Test
    void moneyOfAWeek() throws Exception {
        line("## Emeralds per player per week, everything done and as usual, %d colonies of 25 over %d weeks", SEEDS, WEEKS);
        line("| Way | Players | Requests | balance.md | Mean | Leanest tenth | Middle | Richest tenth | Most | Things | Good things |");
        line("|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|");
        for (Way way : List.of(ATTENTIVE, USUAL)) {
            for (int players : new int[] {1, 2, 4}) {
                List<Outcome> runs = runs(TABLE, 25, players, way, true, true);
                List<Integer> weeks = runs.stream().flatMap(run -> run.weeks.stream()).sorted().toList();
                double per = players * WEEKS;
                double mean = weeks.stream().mapToInt(Integer::intValue).average().orElseThrow();
                double reckoned = 7.7 * (4 * players + 1) / players;
                line("| %s | %d | %.1f | %.1f | %.1f | %d | %d | %d | %d | %.2f | %.2f |", way.name(), players, mean(runs, r -> r.end(End.DONE)) / per,
                        reckoned, mean, weeks.get(weeks.size() / 10), weeks.get(weeks.size() / 2), weeks.get(weeks.size() * 9 / 10),
                        weeks.get(weeks.size() - 1), mean(runs, r -> r.things) / per, mean(runs, r -> r.good) / per);
                if (way == ATTENTIVE) {
                    assertEquals(reckoned, mean, 0.1 * reckoned, players + " players");
                }
            }
        }
        Path reports = Path.of("build", "reports");
        Files.createDirectories(reports);
        Files.writeString(reports.resolve("request-money.txt"), out.toString());
    }

    /**
     * The first month of a colony against balance.md: (4 x players + 1) / 7 requests a day but no more than a third of the
     * adults ask, 6.7 minutes and 7.7 emeralds each, for whoever does everything; whoever plays as usual spends less.
     */
    @Test
    void firstMonth() throws Exception {
        int colonies = 200;
        int weeks = 4;
        line("## The first %d weeks, per player per week, mean of %d colonies", weeks, colonies);
        line("| Colonists | Players | Requests reckoned | Asked | Done | Minutes reckoned | Minutes | Busiest week | Emeralds reckoned | Emeralds | Usual: done | Minutes | Emeralds |");
        line("|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|");
        for (int size : new int[] {5, 25, 100, 150}) {
            for (int players : new int[] {1, 2, 4}) {
                double per = players * weeks;
                List<Outcome> all = month(size, players, ATTENTIVE, colonies, 7 * weeks);
                List<Outcome> usual = month(size, players, USUAL, colonies, 7 * weeks);
                double requests = Math.min(4 * players + 1, 7 * size / 3.0) / players;
                double asked = mean(all, r -> r.asked) / per;
                double minutes = mean(all, r -> r.minutes) / per;
                double emeralds = mean(all, r -> r.emeralds) / per;
                line("| %d | %d | %.1f | %.1f | %.1f | %.0f | %.0f | %.0f | %.0f | %.0f | %.1f | %.0f | %.0f |", size, players, requests, asked,
                        mean(all, r -> r.end(End.DONE)) / per, 6.7 * requests, minutes, mean(all, r -> r.busiestWeek), 7.7 * requests, emeralds,
                        mean(usual, r -> r.end(End.DONE)) / per, mean(usual, r -> r.minutes) / per, mean(usual, r -> r.emeralds) / per);
                String who = size + " colonists, " + players + " players: ";
                assertEquals(requests, asked, 0.1 * requests, who + "requests");
                assertEquals(6.7 * requests, minutes, 0.67 * requests, who + "minutes");
                assertEquals(7.7 * requests, emeralds, 0.77 * requests, who + "emeralds");
            }
        }
        Path reports = Path.of("build", "reports");
        Files.createDirectories(reports);
        Files.writeString(reports.resolve("request-month.txt"), out.toString());
    }

    private static List<Outcome> month(int size, int players, Way way, int colonies, int days) {
        return IntStream.rangeClosed(1, colonies).mapToObj(seed -> new Colony(TABLE, size, players, way, seed, true, true, 0).play(days)).toList();
    }

    /** Guards, alchemists and the worried ask to hunt more often: whether that crowds out the other kinds. */
    @Test
    void eagerHunters() throws Exception {
        line("## Kinds by the part of the colonists who ask to hunt %s times as often, usual, %d colonies over %d weeks", HUNTS.eager().times(), SEEDS, WEEKS);
        line("| Colonists | Players | Eager | Requests a week | Check on | Deliver | Bring | Reconcile | Hunt | Minutes a player a week |");
        line("|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|");
        for (int size : new int[] {5, 25, 100}) {
            for (int players : new int[] {1, 4}) {
                double usual = 0;
                for (double eager : new double[] {0, 0.2, 0.4, 1}) {
                    List<Outcome> runs = runs(TABLE, size, players, USUAL, true, true, eager);
                    double all = mean(runs, r -> r.asked);
                    usual = eager == 0 ? all : usual;
                    StringBuilder row = new StringBuilder(String.format(Locale.ROOT, "| %d | %d | %.0f %% | %.1f |", size, players, 100 * eager, all / WEEKS));
                    for (RequestKind kind : RequestKind.values()) {
                        row.append(String.format(Locale.ROOT, " %.1f %% |", 100 * mean(runs, r -> r.kinds.getOrDefault(kind, 0)) / all));
                    }
                    line("%s %.0f |", row, mean(runs, r -> r.minutes) / players / WEEKS);
                    assertEquals(usual, all, 0.05 * usual, "as many requests as without the eager");
                }
            }
        }
        Path reports = Path.of("build", "reports");
        Files.createDirectories(reports);
        Files.writeString(reports.resolve("request-hunts.txt"), out.toString());
    }

    private void kinds(String name, RequestTable table, boolean reconcile, int[] sizes, int[] players) {
        line("## Kinds, usual: %s", name);
        line("Share of requests; longest wait for the kind in 84 days: mean of colonies / the worst one.");
        line("| Colonists | Players | Check on | Deliver | Bring | Reconcile | Hunt | Longest with no new one |");
        line("|---:|---:|---|---|---|---|---|---|");
        for (int size : sizes) {
            for (int count : players) {
                List<Outcome> runs = runs(table, size, count, USUAL, reconcile, true);
                StringBuilder row = new StringBuilder(String.format("| %d | %d |", size, count));
                double all = mean(runs, r -> r.asked);
                for (RequestKind kind : RequestKind.values()) {
                    double share = mean(runs, r -> r.kinds.getOrDefault(kind, 0)) / all;
                    row.append(share == 0 ? " — |" : String.format(Locale.ROOT, " %.0f %%, %.0f / %.0f |", 100 * share,
                            mean(runs, r -> r.pause.get(kind)), most(runs, r -> r.pause.get(kind))));
                }
                line("%s %.1f / %.0f |", row, mean(runs, r -> r.quiet), most(runs, r -> r.quiet));
            }
        }
        line("");
    }

    /** A request's mean time with the kinds of each difficulty as often as they weigh. */
    private static double meanMinutes() {
        double sum = 0;
        int bag = 0;
        for (Difficulty difficulty : Difficulty.values()) {
            int many = TABLE.difficulties().get(difficulty).bag();
            List<RequestKind> can = Arrays.stream(RequestKind.values()).filter(kind -> TABLE.has(kind, difficulty)).toList();
            bag += many;
            sum += many * can.stream().mapToDouble(kind -> TABLE.kinds().get(kind).weight() * minutes(kind, difficulty)).sum()
                    / can.stream().mapToInt(kind -> TABLE.kinds().get(kind).weight()).sum();
        }
        return sum / bag;
    }
}
