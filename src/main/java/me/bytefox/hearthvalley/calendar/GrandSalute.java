package me.bytefox.hearthvalley.calendar;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.world.item.component.FireworkExplosion;

/**
 * How the big salute goes: small golden bursts now and then, larger ones in other colors, shapes that crackle and trail,
 * then a volley without a pause and a golden ring as the last. Only the plan of it, {@link WorldSights} shows it.
 */
final class GrandSalute {
    /**
     * One burst: when, in ticks, how far from the place and how high over the roofs, and how it looks.
     *
     * @param color and {@code other} are its two colors, {@code fade} the one it goes out in
     */
    record Burst(int tick, double x, double z, int up, FireworkExplosion.Shape shape, int color, int other, int fade, boolean trail, boolean twinkle) {
    }

    /** A part of it: up to this share of the time, with so many ticks between bursts, in these shapes and colors. */
    private record Part(double until, int gap, List<FireworkExplosion.Shape> shapes, int[] colors) {
    }

    private static final int GOLD = 0xFFC83A;
    private static final int CREAM = 0xFFF1C4;
    private static final int RED = 0xE8372C;
    private static final int ORANGE = 0xFF8A1F;
    private static final int GREEN = 0x4FD66A;
    private static final int BLUE = 0x3F8CFF;
    private static final int CYAN = 0x5FE6E0;
    private static final int VIOLET = 0xB45CFF;
    private static final int PINK = 0xFF7AC0;

    private static final List<Part> PARTS = List.of(
            new Part(0.28, 34, List.of(FireworkExplosion.Shape.SMALL_BALL), new int[] {GOLD, CREAM}),
            new Part(0.53, 17, List.of(FireworkExplosion.Shape.LARGE_BALL, FireworkExplosion.Shape.STAR), new int[] {RED, GOLD, ORANGE}),
            new Part(0.78, 10, List.of(FireworkExplosion.Shape.BURST, FireworkExplosion.Shape.LARGE_BALL, FireworkExplosion.Shape.SMALL_BALL),
                    new int[] {BLUE, CYAN, GREEN, VIOLET}),
            new Part(1, 4, List.of(FireworkExplosion.Shape.LARGE_BALL, FireworkExplosion.Shape.STAR, FireworkExplosion.Shape.LARGE_BALL,
                    FireworkExplosion.Shape.BURST), new int[] {RED, GOLD, GREEN, BLUE, PINK, VIOLET, CYAN, ORANGE}));
    /** The first tolls of the bell come before the first burst. */
    static final int BELL = 40;
    /** What the last ring is of, and how long before the end it bursts. */
    private static final int RING = 8;
    private static final int LAST = 30;

    private GrandSalute() {
    }

    /** The bursts of a salute of so many ticks, in order. */
    static List<Burst> of(int ticks) {
        List<Burst> bursts = new ArrayList<>();
        int end = ticks - LAST;
        int tick = BELL;
        for (Part part : PARTS) {
            for (; tick < Math.min(end - 10, part.until() * ticks); tick += part.gap()) {
                int number = bursts.size();
                // Never where the last one was: a step around by the golden angle.
                double around = number * 2.4;
                double away = 2 + number % 4 * 3;
                int[] colors = part.colors();
                bursts.add(new Burst(tick, Math.cos(around) * away, Math.sin(around) * away, 9 + number * 7 % 12,
                        part.shapes().get(number % part.shapes().size()), colors[number % colors.length], colors[(number + 1) % colors.length],
                        CREAM, number % 2 == 0 && part.gap() < 30, number % 3 == 0));
            }
        }
        for (int i = 0; i < RING; i++) {
            double around = 2 * Math.PI * i / RING;
            bursts.add(new Burst(end, Math.cos(around) * 10, Math.sin(around) * 10, 16, FireworkExplosion.Shape.LARGE_BALL, GOLD, CREAM, GOLD, true, true));
        }
        return bursts;
    }
}
