package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenAddedModEvent.CitizenAddedSource;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.afterlife.Afterlife;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.ColonistDied;
import me.bytefox.hearthvalley.calendar.CalendarPages;
import me.bytefox.hearthvalley.calendar.ColonyCalendar;
import me.bytefox.hearthvalley.calendar.PastHolidays;
import me.bytefox.hearthvalley.chronicle.Kind;
import me.bytefox.hearthvalley.chronicle.VillageChronicle;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.recollection.Recollection;
import me.bytefox.hearthvalley.recollection.Recollections;
import me.bytefox.hearthvalley.voice.LineBook;
import me.bytefox.hearthvalley.voice.Telling;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * How often a village remembers aloud in its first three calendar years. The chronicle, the calendar and the recollections are the
 * mod's own; how often things happen, and how much of the day the mayor spends among the people, is made up, see {@link #lives}.
 */
@Tag("slow")
class RecollectionSimulation {
    private static final int YEAR = 96;
    private static final int YEARS = 3;

    /**
     * @param talks    colonists talked to in a day
     * @param remarks  words in passing heard in a day: about one a minute among people, so many minutes of twenty
     * @param personal of the three private things, in a year
     */
    private record Way(String name, int talks, int remarks, int personal) {
    }

    private static final List<Way> WAYS = List.of(new Way("absent", 0, 1, 0), new Way("usual", 3, 6, 4), new Way("attentive", 10, 12, 8));

    private static final class Life {
        final Stage stage;
        final Random dice;
        final ModEvents events = new ModEvents();
        final ColonyCalendar calendar;
        final VillageChronicle chronicle;
        final Recollections past;
        final UUID alex;
        final int size;
        boolean trouble;
        int id;
        /** By year: in talks, on a holiday, in passing. */
        final int[][] told = new int[YEARS][3];
        final Map<String, Integer> occasions = new TreeMap<>();
        long longest;

        Life(int size, int seed) throws Exception {
            this.size = size;
            stage = new Stage();
            dice = new Random(seed);
            Dice.use(new Random(seed));
            calendar = new ColonyCalendar(stage.calendar::table, stage::day, events);
            chronicle = new VillageChronicle(calendar, citizen -> "grumbler", citizen -> 0, LineBook.bundled(), events, new Afterlife(events));
            past = new Recollections(chronicle, calendar, new CalendarPages(calendar, null, List.of(), null)::past, stage.requests.memory,
                    // Once best friends, always best friends: as many recollections of it as there can be.
                    (citizen, player) -> true, (citizen, player) -> trouble, occasion -> true, stage::day, events);
            alex = stage.player.getUUID();
            chronicle.founded(stage.colony);
        }

        /** As likely as this many times a year. */
        private boolean happens(double aYear) {
            return dice.nextDouble() < aYear / YEAR;
        }

        private ICitizenData any() {
            return stage.citizens.get(dice.nextInt(stage.citizens.size()));
        }

        private void wrote(Kind kind, UUID mayor, ICitizenData... people) {
            chronicle.write(stage.colony, kind, java.util.Arrays.stream(people).map(one -> chronicle.person(one).number()).toList(), mayor, 0);
        }

        /**
         * Four settlers, the rest come in the first half-year. Then in a year one of ten is replaced by a newcomer after a death and
         * one of twenty is brought back, two of ten fall out and make up, one of ten has a child, and one of ten grows up.
         */
        private void lives(int day, Way way) {
            int people = stage.citizens.size();
            int wanted = day == 0 ? 4 : Math.min(size, 4 + (size - 4) * day / (YEAR / 2));
            for (int i = people; i < wanted; i++) {
                chronicle.arrived(stage.newcomer(++id, "C" + id + " X"), day == 0 ? CitizenAddedSource.INITIAL : CitizenAddedSource.HIRED);
            }
            if (happens(size * 0.15)) {
                ICitizenData dead = any();
                stage.citizens.remove(dead);
                chronicle.struck(dead, OptionalInt.empty());
                events.post(new ColonistDied(dead, ""));
                ICitizenData next = stage.newcomer(++id, dice.nextInt(3) == 0 ? dead.getName() : "C" + id + " X");
                if (next.getName().equals(dead.getName())) {
                    events.post(new CitizenCameBack(Citizens.key(dead), Citizens.key(next), next));
                } else {
                    chronicle.arrived(next, CitizenAddedSource.HIRED);
                }
            }
            ICitizenData one = any();
            ICitizenData other = any();
            if (one != other && happens(size * 0.1)) {
                wrote(Kind.QUARREL, null, one, other);
                wrote(Kind.RECONCILED, alex, one, other);
            }
            if (one != other && happens(size * 0.1)) {
                wrote(Kind.BORN, null, one, other);
            }
            if (happens(size * 0.1)) {
                wrote(Kind.GREW_UP, null, any());
            }
            for (Kind kind : List.of(Kind.BEST_FRIEND, Kind.DEFENDED, Kind.HARD_REQUEST)) {
                if (happens(way.personal())) {
                    wrote(kind, alex, any());
                }
            }
            calendar.holiday(Stage.COLONY).ifPresent(holiday -> {
                switch (holiday.id()) {
                    case "founding" -> {
                        wrote(Kind.HELPED, alex, one, other);
                        PastHolidays.record(calendar, stage.colony, "founding", "founding.craft", one.getName(), other.getName(), "Alex");
                    }
                    case "flowers" -> PastHolidays.record(calendar, stage.colony, "flowers", "flowers.friends", one.getName(), other.getName(), "Alex");
                    case "fair" -> {
                        wrote(Kind.FAIR, null, one);
                        PastHolidays.record(calendar, stage.colony, "fair", "fair.won", one.getName(), "miner");
                    }
                    case "tournament" -> {
                        wrote(Kind.TOURNAMENT, null, one);
                        PastHolidays.record(calendar, stage.colony, "tournament", "tournament.winner", one.getName());
                    }
                    case "harvest" -> PastHolidays.record(calendar, stage.colony, "harvest", "harvest.shared", one.getName(), other.getName(), "Alex");
                    case "gift_exchange" -> PastHolidays.record(calendar, stage.colony, "gift_exchange", "gift_exchange.found", one.getName(), "Alex", "x");
                    default -> {
                    }
                }
            });
        }

        private void told(int year, int how, ICitizenData citizen, Recollection one) {
            Telling telling = past.telling(citizen, one);
            telling.begins();
            telling.ended(true);
            told[year][how]++;
            occasions.merge(one.occasion(), 1, Integer::sum);
        }

        private void day(int day, Way way) {
            stage.skipTime(24000);
            calendar.next(stage.colony);
            lives(day, way);
            // A raid, an illness or a death keeps one day of ten.
            trouble = dice.nextInt(10) == 0;
            boolean holiday = calendar.holiday(Stage.COLONY).isPresent();
            int all = 0;
            // Those they know best, as in the simulation of the cohesion, and whoever is on the way.
            Set<ICitizenData> talked = new HashSet<>();
            for (int i = 0; i < way.talks(); i++) {
                ICitizenData citizen = stage.citizens.get(dice.nextInt(Math.min(25, stage.citizens.size())));
                if (talked.add(citizen)) {
                    long from = System.nanoTime();
                    Optional<Recollection> one = past.inTalk(citizen, alex);
                    longest = Math.max(longest, System.nanoTime() - from);
                    one.ifPresent(said -> told(day / YEAR, said.occasion().startsWith("past.holiday.") ? 1 : 0, citizen, said));
                    all += one.isPresent() ? 1 : 0;
                }
            }
            // Nobody speaks in passing much more than once a day, and on a holiday it is what they speak of.
            for (int i = 0; !holiday && i < Math.min(way.remarks(), stage.citizens.size() * 3 / 2); i++) {
                ICitizenData citizen = any();
                Optional<Recollection> one = past.inPassing(citizen, alex, "bark.day");
                one.ifPresent(said -> told(day / YEAR, 2, citizen, said));
                all += one.isPresent() ? 1 : 0;
            }
            assertTrue(all <= 1, "day " + day + ": " + all);
        }
    }

    static void village(int size) throws Exception {
        int runs = size <= 25 ? 10 : 3;
        StringBuilder out = new StringBuilder("Recollections a week in a village of " + size + ", mean of " + runs + " villages\n"
                + "mayor      year: in talks, on holidays (a year), in passing, all\n");
        for (Way way : WAYS) {
            double[][] mean = new double[YEARS][3];
            Map<String, Integer> occasions = new TreeMap<>();
            long longest = 0;
            for (int run = 0; run < runs; run++) {
                Life life = new Life(size, 100 + run);
                try (Stage stage = life.stage) {
                    for (int day = 0; day < YEARS * YEAR; day++) {
                        life.day(day, way);
                    }
                }
                for (int year = 0; year < YEARS; year++) {
                    for (int how = 0; how < 3; how++) {
                        mean[year][how] += life.told[year][how] / (double) runs;
                    }
                }
                life.occasions.forEach((occasion, count) -> occasions.merge(occasion, count, Integer::sum));
                longest = Math.max(longest, life.longest);
            }
            out.append(String.format("%-10s", way.name()));
            for (int year = 0; year < YEARS; year++) {
                double[] of = mean[year];
                out.append(String.format(Locale.ROOT, " %d: %.2f, %.1f, %.2f, %.2f;", year + 1, of[0] * 7 / YEAR, of[1], of[2] * 7 / YEAR,
                        (of[0] + of[1] + of[2]) * 7 / YEAR));
            }
            out.append(String.format(Locale.ROOT, " the longest look %.1f ms%n  %s%n", longest / 1e6, occasions));
        }
        BalanceSimulation.write("recollections-" + size + ".txt", out);
    }

    @Test
    void five() throws Exception {
        village(5);
    }

    @Test
    void twentyFive() throws Exception {
        village(25);
    }
}
