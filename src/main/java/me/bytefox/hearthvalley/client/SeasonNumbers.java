package me.bytefox.hearthvalley.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

import me.bytefox.hearthvalley.book.ChroniclePages;
import me.bytefox.hearthvalley.chronicle.VillageChronicle.Numbers;
import net.minecraft.network.chat.Component;

/** What a season came to in a line: only what there was any of. */
final class SeasonNumbers {
    private SeasonNumbers() {
    }

    /**
     * "Arrived: 2, died: 1", or that nothing changed, in as many lines as it takes, none of them broken between a word and
     * its number. Nothing of a season older than the chronicle: what is known of it may not be all there was.
     */
    static List<Component> lines(ChroniclePages.Season season, int width, ToIntFunction<Component> measure) {
        if (season.residents() < 0) {
            return List.of();
        }
        List<Component> all = all(season.numbers());
        if (all.isEmpty()) {
            return List.of(Component.translatable("hearthvalley.book.chronicle.unchanged"));
        }
        List<Component> lines = new ArrayList<>();
        Component line = BookStyle.capital(all.getFirst());
        for (Component one : all.subList(1, all.size())) {
            Component longer = Component.empty().append(line).append(", ").append(one);
            if (measure.applyAsInt(longer) + measure.applyAsInt(Component.literal(",")) > width) {
                lines.add(Component.empty().append(line).append(","));
                longer = one;
            }
            line = longer;
        }
        lines.add(line);
        return lines;
    }

    private static List<Component> all(Numbers numbers) {
        List<Component> all = new ArrayList<>();
        add(all, "arrived", numbers.arrived());
        add(all, "born", numbers.born());
        add(all, "grown_up", numbers.grownUp());
        add(all, "died", numbers.died());
        add(all, "returned", numbers.returned());
        return all;
    }

    /** That, and how many lived there then. */
    static List<Component> whole(ChroniclePages.Season season, int width, ToIntFunction<Component> measure) {
        List<Component> lines = new ArrayList<>(lines(season, width, measure));
        if (!lines.isEmpty()) {
            Component citizens = Component.translatable("hearthvalley.book.chronicle.citizens", season.residents());
            Component last = Component.empty().append(lines.removeLast()).append(".");
            Component longer = Component.empty().append(last).append(" ").append(citizens);
            lines.addAll(measure.applyAsInt(longer) > width ? List.of(last, citizens) : List.of(longer));
        }
        return lines;
    }

    private static void add(List<Component> all, String what, int count) {
        if (count > 0) {
            all.add(Component.translatable("hearthvalley.book.chronicle." + what, count));
        }
    }
}
