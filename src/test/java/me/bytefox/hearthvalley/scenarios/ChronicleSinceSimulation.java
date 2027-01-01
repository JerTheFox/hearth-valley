package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

import me.bytefox.hearthvalley.chronicle.Kind;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** How long it takes to ask what happened lately in a village of 150 after twelve years, five things a day. */
@Tag("slow")
class ChronicleSinceSimulation {
    private static final int YEARS = 12;
    private static final int TIMES = 2000;

    @Test
    void twelveYearsOfAHundredAndFifty() throws Exception {
        try (Stage stage = new Stage(IntStream.range(0, 150).mapToObj(i -> "Colonist " + i).toArray(String[]::new))) {
            stage.calendar.next(stage.colony);
            int people = stage.citizens.stream().mapToInt(one -> stage.chronicle.person(one).number()).max().orElseThrow();
            // Twelve years of the whole mod take long: the calendar alone is put forward.
            int written = 0;
            for (int year = 0; year < YEARS; year++) {
                for (int day = 0; day < 96; day++) {
                    stage.calendar.set(stage.colony, day / 24, day % 24 + 1);
                    for (int i = 0; i < 5; i++) {
                        int one = 1 + (written * 7) % people;
                        written += stage.chronicle.write(stage.colony, i % 2 == 0 ? Kind.QUARREL : Kind.RECONCILED, List.of(one, one % people + 1), null, written) ? 1 : 0;
                    }
                }
                stage.calendar.next(stage.colony);
            }
            int today = stage.calendar.date(Stage.COLONY).orElseThrow().day();
            long[] took = new long[TIMES];
            int found = 0;
            for (int i = 0; i < TIMES; i++) {
                long from = System.nanoTime();
                found = stage.chronicle.since(Stage.COLONY, today - 1).size();
                took[i] = System.nanoTime() - from;
            }
            long first = took[0];
            Arrays.sort(took);
            System.out.printf("%d entries, %d since yesterday: the first call %.3f ms, half of them under %.3f ms, 99 of 100 under %.3f ms%n",
                    written, found, first / 1e6, took[TIMES / 2] / 1e6, took[TIMES * 99 / 100] / 1e6);
            assertTrue(written > 5000 && found == 5, written + " written, " + found + " found");
        }
    }
}
