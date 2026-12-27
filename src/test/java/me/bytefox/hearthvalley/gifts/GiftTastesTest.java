package me.bytefox.hearthvalley.gifts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import me.bytefox.hearthvalley.content.ContentLibrary;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

/**
 * Each colonist's own set of tastes, as in Stardew Valley: three things they love, five they like, nine they don't mind,
 * five they dislike, two they hate; half of it from their job, the rest from their character, everyone's tastes and an
 * odd love of their own. Anything else means nothing to them.
 */
class GiftTastesTest {
    private final GiftTastes tastes = GiftTastes.parse(ContentLibrary.bundled(GiftTastes.FILE));
    private static final List<String> JOBS = List.of("", "cook", "farmer", "blacksmith", "miner", "builder", "knight", "healer",
            "florist", "fisherman", "researcher", "deliveryman", "alchemist", "lumberjack", "composter", "sifter");
    private static final List<String> CHARACTERS = List.of("optimist", "joker", "dreamer", "grumbler", "idler", "workhorse", "quiet",
            "thinker", "worrier", "chatterbox", "gossip", "caring", "superstitious", "veteran", "proud", "curious", "simple", "child");

    /** The set as the game puts it together: their own half and the half from their job. */
    private static GiftSet set(GiftTastes tastes, String job, String character, String citizen) {
        var own = tastes.own(character, citizen);
        return GiftTastes.join(own, tastes.work(job, citizen, own));
    }

    @Test
    void everyoneHasTheirTwentyFourInFiveTastes() {
        for (String job : JOBS) {
            for (String character : CHARACTERS) {
                GiftSet set = set(tastes, job, character, "1:" + (job + character).hashCode());
                String who = job + "/" + character + ": " + set.items();
                assertEquals(3, set.of(Taste.LOVE).size(), who);
                assertEquals(5, set.of(Taste.LIKE).size(), who);
                assertEquals(9, set.of(Taste.NEUTRAL).size(), who);
                assertEquals(5, set.of(Taste.DISLIKE).size(), who);
                assertEquals(2, set.of(Taste.HATE).size(), who);
                assertEquals(24, new HashSet<>(set.all()).size(), "no item twice: " + who);
                set.all().forEach(id -> assertTrue(BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(id)), id + " in " + who));
            }
        }
    }

    @Test
    void theSetIsTheirsAndStaysTheSame() {
        assertEquals(set(tastes, "cook", "optimist", "1:5"), set(tastes, "cook", "optimist", "1:5"));
        assertEquals(set(tastes, "cook", "optimist", "1:5"),
                set(GiftTastes.parse(ContentLibrary.bundled(GiftTastes.FILE)), "cook", "optimist", "1:5"), "after a restart");
        assertNotEquals(set(tastes, "cook", "optimist", "1:5"), set(tastes, "cook", "optimist", "1:6"), "two cooks aren't alike");
    }

    @Test
    void halfOfItComesFromTheirJob() {
        GiftSet cook = set(tastes, "cook", "quiet", "1:7");
        GiftSet smith = set(tastes, "blacksmith", "quiet", "1:7");
        Set<String> kept = new HashSet<>(cook.all());
        kept.retainAll(smith.all());
        assertTrue(kept.size() >= 9 && kept.size() < 24, "a new job keeps their own half: " + kept.size() + " kept");
        assertTrue(smith.of(Taste.LOVE).stream().anyMatch(List.of("minecraft:anvil", "minecraft:iron_sword")::contains),
                "a smith loves something of the forge: " + smith.of(Taste.LOVE));
    }

    @Test
    void theOddLoveIsAlwaysOneOfTheirLoves() {
        for (int id = 1; id < 40; id++) {
            String key = "1:" + id;
            String odd = tastes.oddLoveId(key);
            assertTrue(set(tastes, "miner", "joker", key).of(Taste.LOVE).contains(odd), key + " " + odd);
        }
    }

    /** The mod's table with odd loves enough for 31, as the modpack has them. */
    private static GiftTastes thirtyOneOddLoves() {
        String extra = "{\"mod\": \"testmod\", \"oddLoves\": [\"minecraft:dirt\", \"minecraft:stick\", \"minecraft:bowl\", "
                + "\"minecraft:saddle\", \"minecraft:lead\", \"minecraft:name_tag\", \"minecraft:string\", \"minecraft:paper\", "
                + "\"minecraft:bell\", \"minecraft:kelp\", \"minecraft:egg\"]}";
        return GiftTastes.parse(ContentLibrary.bundled(GiftTastes.FILE), List.of(extra));
    }

    @Test
    void aVillageOfAHundredHasEveryOddLove() {
        GiftTastes many = thirtyOneOddLoves();
        for (int colony = 1; colony <= 5; colony++) {
            Set<String> loves = new HashSet<>();
            for (int id = 1; id <= 100; id++) {
                loves.add(many.oddLoveId(colony + ":" + id));
            }
            assertEquals(31, loves.size(), "in colony " + colony + ": " + loves);
        }
    }

    @Test
    void everyJobInTheListsIsOneOfMineColonies() throws ReflectiveOperationException {
        Set<String> known = new HashSet<>();
        for (var field : com.minecolonies.api.colony.jobs.ModJobs.class.getFields()) {
            if (field.getType() == ResourceLocation.class) {
                known.add(((ResourceLocation) field.get(null)).getPath());
            }
        }
        assertTrue(known.contains("ranger"), known.toString());
        List<String> files = new java.util.ArrayList<>(GiftTastes.INTEGRATIONS);
        files.add(GiftTastes.FILE);
        for (String file : files) {
            var root = com.google.gson.JsonParser.parseString(ContentLibrary.bundled(file)).getAsJsonObject();
            if (root.has("jobs")) {
                Set<String> extra = new HashSet<>(root.getAsJsonObject("jobs").keySet());
                extra.removeAll(known);
                assertEquals(Set.of(), extra, file);
            }
        }
    }

    @Test
    void cakeIsLikedByThoseItSuits() {
        for (String character : CHARACTERS) {
            Taste cake = List.of("child", "optimist", "caring", "idler", "simple").contains(character) ? Taste.LIKE
                    : character.equals("grumbler") ? Taste.DISLIKE : Taste.NEUTRAL;
            assertEquals(Optional.of(cake), set(tastes, "builder", character, "1:3").taste("minecraft:cake"), character);
        }
    }

    @Test
    void anythingElseMeansNothing() {
        assertEquals(Optional.empty(), set(tastes, "cook", "optimist", "1:5").taste("minecraft:command_block"));
    }

    @Test
    void anOldFormatFileFallsBackToTheModsOwn() {
        GiftTastes old = GiftTastes.parse("{\"everyone\": {\"love\": [\"minecraft:cake\"]}, \"jobs\": {}, \"archetypes\": {}, \"oddLoves\": []}");
        assertEquals(24, set(old, "cook", "optimist", "1:5").size());
    }

    @Test
    void aModsFileAddsToTheLists() {
        String extra = "{\"mod\": \"testmod\", \"jobs\": {\"tester\": {\"love\": [\"minecraft:command_block\"]}}}";
        GiftTastes withMod = GiftTastes.parse(ContentLibrary.bundled(GiftTastes.FILE), List.of(extra));
        assertTrue(set(withMod, "tester", "quiet", "1:9").of(Taste.LOVE).contains("minecraft:command_block"), "the job's love from the mod's file");
        assertEquals(24, set(withMod, "tester", "quiet", "1:9").size());
    }

    @Test
    void theModsOwnIntegrationsAreReadable() {
        for (String file : GiftTastes.INTEGRATIONS) {
            String json = ContentLibrary.bundled(file);
            assertTrue(json.contains("\"mod\""), file + " names its mod");
            GiftTastes.parse(ContentLibrary.bundled(GiftTastes.FILE), List.of(json));
        }
        assertEquals(21, GiftTastes.INTEGRATIONS.size());
    }

    @Test
    void howMuchEachTasteMoves() {
        assertEquals(List.of(6, 4, 1, -2, -4), java.util.Arrays.stream(Taste.values()).map(Taste::warmth).toList());
    }

    /** The lists of a file: "jobs/cook" to taste to items, with "everyone" and "characters/..." beside them. */
    private static java.util.Map<String, java.util.Map<Taste, List<String>>> lists(String file) {
        java.util.Map<String, java.util.Map<Taste, List<String>>> all = new java.util.TreeMap<>();
        var root = com.google.gson.JsonParser.parseString(ContentLibrary.bundled(file)).getAsJsonObject();
        if (root.has("everyone")) {
            all.put("everyone", tastes(root.getAsJsonObject("everyone")));
        }
        for (String group : List.of("characters", "jobs")) {
            if (root.has(group)) {
                root.getAsJsonObject(group).entrySet().forEach(one -> all.put(group + "/" + one.getKey(), tastes(one.getValue().getAsJsonObject())));
            }
        }
        return all;
    }

    private static java.util.Map<Taste, List<String>> tastes(com.google.gson.JsonObject lists) {
        java.util.Map<Taste, List<String>> tastes = new java.util.EnumMap<>(Taste.class);
        for (Taste taste : Taste.values()) {
            var list = lists.getAsJsonArray(taste.name().toLowerCase(java.util.Locale.ROOT));
            tastes.put(taste, list == null ? List.of() : list.asList().stream().map(com.google.gson.JsonElement::getAsString).toList());
        }
        return tastes;
    }

    private static List<String> files() {
        List<String> files = new java.util.ArrayList<>(List.of(GiftTastes.FILE));
        files.addAll(GiftTastes.INTEGRATIONS);
        return files;
    }

    @Test
    void everyJobOfMineColoniesHasTastesOfItsOwn() throws ReflectiveOperationException {
        var lists = lists(GiftTastes.FILE);
        List<String> without = new java.util.ArrayList<>();
        for (var field : com.minecolonies.api.colony.jobs.ModJobs.class.getFields()) {
            if (field.getType() == ResourceLocation.class) {
                String job = ((ResourceLocation) field.get(null)).getPath();
                var own = lists.get("jobs/" + job);
                // MineColonies' own stand-in for no job at all.
                if (!job.equals("placeholder") && (own == null || own.get(Taste.LOVE).size() < 2 || own.get(Taste.LIKE).size() < 3)) {
                    without.add(job);
                }
            }
        }
        assertEquals(List.of(), without);
        for (String character : CHARACTERS) {
            var own = lists.get("characters/" + character);
            assertTrue(own != null && own.get(Taste.LOVE).size() >= 2 && own.get(Taste.LIKE).size() >= 3, character);
        }
    }

    @Test
    void nothingIsListedTwiceOrInTwoTastes() {
        java.util.Map<String, Set<String>> seen = new java.util.HashMap<>();
        List<String> twice = new java.util.ArrayList<>();
        for (String file : files()) {
            lists(file).forEach((who, tastes) -> tastes.forEach((taste, ids) -> ids.forEach(id -> {
                if (!seen.computeIfAbsent(who, k -> new HashSet<>()).add(id)) {
                    twice.add(id + " of " + who + " in " + file);
                }
            })));
        }
        assertEquals(List.of(), twice);
        Set<String> odd = new HashSet<>();
        for (String file : files()) {
            var root = com.google.gson.JsonParser.parseString(ContentLibrary.bundled(file)).getAsJsonObject();
            if (root.has("oddLoves")) {
                root.getAsJsonArray("oddLoves").forEach(id -> assertTrue(odd.add(id.getAsString()), "an odd love twice: " + id));
            }
        }
    }

    @Test
    void whatEveryoneDislikesIsNobodysTradeOrPleasure() {
        Set<String> bad = new HashSet<>();
        files().forEach(file -> {
            var everyone = lists(file).getOrDefault("everyone", java.util.Map.of());
            bad.addAll(everyone.getOrDefault(Taste.DISLIKE, List.of()));
            bad.addAll(everyone.getOrDefault(Taste.HATE, List.of()));
        });
        List<String> offended = new java.util.ArrayList<>();
        files().forEach(file -> lists(file).forEach((who, tastes) -> {
            for (Taste taste : List.of(Taste.LOVE, Taste.LIKE, Taste.NEUTRAL)) {
                tastes.get(taste).stream().filter(bad::contains).forEach(id -> offended.add(id + " of " + who));
            }
        }));
        assertEquals(List.of(), offended);
    }

    @Test
    void everyItemOfTheGameAndMineColoniesInTheListsExists() {
        List<String> missing = new java.util.ArrayList<>();
        for (String file : files()) {
            Set<String> ids = new HashSet<>();
            lists(file).values().forEach(tastes -> tastes.values().forEach(ids::addAll));
            var root = com.google.gson.JsonParser.parseString(ContentLibrary.bundled(file)).getAsJsonObject();
            if (root.has("oddLoves")) {
                root.getAsJsonArray("oddLoves").forEach(id -> ids.add(id.getAsString()));
            }
            if (root.has("always")) {
                ids.addAll(root.getAsJsonObject("always").keySet());
            }
            ids.stream().filter(id -> id.startsWith("minecraft:") || id.startsWith("minecolonies:"))
                    .filter(id -> !BuiltInRegistries.ITEM.containsKey(ResourceLocation.parse(id))).forEach(missing::add);
        }
        assertEquals(List.of(), missing);
    }

    @Test
    void aWorkingGrownUpLovesSomethingOfTheirCharacterAndSomethingOfTheirTrade() {
        var lists = lists(GiftTastes.FILE);
        for (String who : lists.keySet()) {
            if (!who.startsWith("jobs/")) {
                continue;
            }
            String job = who.substring(5);
            for (String character : CHARACTERS) {
                List<String> loves = set(tastes, job, character, "1:" + ((job + character).hashCode() & 0xffff)).of(Taste.LOVE);
                assertTrue(loves.stream().anyMatch(lists.get("characters/" + character).get(Taste.LOVE)::contains), job + "/" + character + ": " + loves);
                // Now and then all of a trade's loves are taken by the character or are the odd love already.
                assertTrue(loves.stream().anyMatch(lists.get(who).get(Taste.LOVE)::contains)
                        || new HashSet<>(set(tastes, job, character, "1:" + ((job + character).hashCode() & 0xffff)).all()).containsAll(lists.get(who).get(Taste.LOVE)),
                        job + "/" + character + ": " + loves);
            }
        }
    }

    @Test
    void whatTheirTradeOrCharacterLovesOrLikesFitsThem() {
        assertTrue(tastes.fits("farmer", "grumbler", "minecraft:iron_hoe"), "a farmer's love");
        assertTrue(tastes.fits("farmer", "grumbler", "minecraft:bone_meal"), "a farmer's like");
        assertTrue(tastes.fits("", "grumbler", "minecraft:cooked_mutton"), "a grumbler's love, out of work");
        assertTrue(!tastes.fits("farmer", "grumbler", "minecraft:composter"), "a farmer only doesn't mind it");
        assertTrue(!tastes.fits("miner", "grumbler", "minecraft:iron_hoe"), "nothing to a miner");
        String extra = "{\"mod\": \"testmod\", \"jobs\": {\"farmer\": {\"like\": [\"minecraft:command_block\"]}}}";
        assertTrue(GiftTastes.parse(ContentLibrary.bundled(GiftTastes.FILE), List.of(extra)).fits("farmer", "quiet", "minecraft:command_block"),
                "another mod's lists count too");
    }
}
