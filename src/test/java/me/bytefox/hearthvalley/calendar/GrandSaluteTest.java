package me.bytefox.hearthvalley.calendar;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

class GrandSaluteTest {
    private static final int MINUTE = 1200;
    private final List<GrandSalute.Burst> bursts = GrandSalute.of(MINUTE);

    private long between(int from, int to) {
        return bursts.stream().filter(one -> one.tick() >= from && one.tick() < to).count();
    }

    @Test
    void itBeginsRarelyAndEndsInAVolley() {
        assertTrue(between(0, 300) <= 10, "now and then: " + between(0, 300));
        assertTrue(between(0, 300) < between(300, 600) && between(300, 600) < between(600, 900) && between(600, 900) < between(900, MINUTE));
        assertTrue(between(900, MINUTE) >= 50, "a volley: " + between(900, MINUTE));
        assertEquals(bursts.stream().sorted(Comparator.comparingInt(GrandSalute.Burst::tick)).toList(), bursts);
    }

    @Test
    void itGoesOnForTheWholeMinuteWithoutALongPause() {
        assertTrue(bursts.getFirst().tick() <= 60 && bursts.getLast().tick() >= MINUTE - 40 && bursts.getLast().tick() < MINUTE);
        for (int i = 1; i < bursts.size(); i++) {
            assertTrue(bursts.get(i).tick() - bursts.get(i - 1).tick() <= 40, "after " + bursts.get(i - 1));
        }
    }

    @Test
    void theColorsAndShapesChange() {
        List<Object> looks = List.of(0, 1, 2).stream().map(part -> (Object) bursts.stream().filter(one -> one.tick() / 320 == part)
                .map(one -> one.shape() + " " + one.color()).collect(Collectors.toSet())).toList();
        assertEquals(3, looks.stream().distinct().count());
        assertEquals(4, bursts.stream().map(GrandSalute.Burst::shape).distinct().count());
        assertTrue(bursts.stream().map(GrandSalute.Burst::color).distinct().count() >= 8);
    }

    @Test
    void itStaysOverThePlace() {
        assertTrue(bursts.stream().allMatch(one -> Math.hypot(one.x(), one.z()) <= 12 && one.up() >= 9 && one.up() <= 22));
    }
}
