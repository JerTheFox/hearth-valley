package me.bytefox.hearthvalley.gifts;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.content.ContentLibrary;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * How much the colonists' sets of tastes differ: what two of them share, and how many things please them both. Written to
 * {@code build/reports/tastes.txt}, without other mods and with every mod there are tastes for. A test has no other mods, so
 * a thing of theirs stands in the lists as one of Minecraft's that no list has. Run with
 * {@code ./gradlew test -PwithSlow --tests '*TasteVariety*'}.
 */
@Tag("slow")
class TasteVarietySimulation {
    private final StringBuilder out = new StringBuilder();

    @Test
    void report() throws Exception {
        String main = ContentLibrary.bundled(GiftTastes.FILE);
        List<String> mods = standIns(main);
        for (int[] size : new int[][] {{25, 120}, {100, 30}}) {
            differ("no other mods", GiftTastes.parse(main), size[0], size[1]);
            differ("every mod", GiftTastes.parse(main, mods), size[0], size[1]);
        }
        Path file = Path.of(System.getProperty("hearthvalley.source")).resolve("../../build/reports/tastes.txt").normalize();
        Files.createDirectories(file.getParent());
        Files.writeString(file, out);
    }

    /** The files of the other mods, each thing the game lacks replaced by a spare one, always the same. */
    private static List<String> standIns(String main) {
        List<String> files = GiftTastes.INTEGRATIONS.stream().map(ContentLibrary::bundled).toList();
        String all = main + files;
        var spare = BuiltInRegistries.ITEM.keySet().stream().filter(id -> id.getNamespace().equals("minecraft") && !all.contains("\"" + id + "\""))
                .map(ResourceLocation::toString).sorted().iterator();
        var other = java.util.regex.Pattern.compile("\"([a-z0-9_.-]+:[a-z0-9_./-]+)\"");
        java.util.Map<String, String> places = new java.util.HashMap<>();
        return files.stream().map(file -> other.matcher(file).replaceAll(found -> {
            String id = found.group(1);
            return "\"" + (GiftTastes.exists(id) ? id : places.computeIfAbsent(id, key -> spare.next())) + "\"";
        })).toList();
    }

    private void differ(String name, GiftTastes tastes, int people, int colonies) {
        JsonObject root = JsonParser.parseString(ContentLibrary.bundled(GiftTastes.FILE)).getAsJsonObject();
        List<String> jobs = root.getAsJsonObject("jobs").keySet().stream().sorted().toList();
        List<String> characters = root.getAsJsonObject("characters").keySet().stream().filter(one -> !one.equals("child")).sorted().toList();
        Random dice = new Random(1);
        long shared = 0;
        long glad = 0;
        long pairs = 0;
        for (int colony = 1; colony <= colonies; colony++) {
            List<Set<String>> sets = new ArrayList<>();
            List<Set<String>> pleasing = new ArrayList<>();
            for (int id = 1; id <= people; id++) {
                String who = colony + ":" + id;
                var own = tastes.own(characters.get(dice.nextInt(characters.size())), who);
                GiftSet set = GiftTastes.join(own, tastes.work(jobs.get(dice.nextInt(jobs.size())), who, own));
                sets.add(new HashSet<>(set.all()));
                Set<String> pleases = new HashSet<>(set.of(Taste.LOVE));
                pleases.addAll(set.of(Taste.LIKE));
                pleasing.add(pleases);
            }
            for (int one = 0; one < people; one++) {
                for (int two = 0; two < one; two++) {
                    shared += common(sets.get(one), sets.get(two));
                    glad += common(pleasing.get(one), pleasing.get(two));
                    pairs++;
                }
            }
        }
        double both = (double) shared / pairs;
        out.append(String.format(Locale.ROOT, "%d colonists, %d colonies, %s: two share %.2f things of 24, %.2f please both%n",
                people, colonies, name, both, (double) glad / pairs));
        assertTrue(both < 8, "two colonists share " + both + " things of 24");
    }

    private static long common(Set<String> one, Set<String> two) {
        return one.stream().filter(two::contains).count();
    }
}
