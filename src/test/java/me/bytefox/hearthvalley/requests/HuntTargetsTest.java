package me.bytefox.hearthvalley.requests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.content.ContentLibrary;
import me.bytefox.hearthvalley.gifts.GiftTastes;
import me.bytefox.hearthvalley.personality.Archetype;
import me.bytefox.hearthvalley.personality.Archetypes;
import me.bytefox.hearthvalley.requests.HuntTargets.Target;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What is hunted is what was agreed on, and all of it is in the game and has its line. */
class HuntTargetsTest {
    private static final String BUNDLED = ContentLibrary.bundled(HuntTargets.FILE);

    private static HuntTargets hunts;

    @BeforeAll
    static void game() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        hunts = HuntTargets.parse(BUNDLED);
    }

    private static Map<String, Integer> counts(boolean loot, Difficulty difficulty) {
        return hunts.of(difficulty).stream().filter(target -> target.loot() == loot).collect(Collectors.toMap(Target::id, Target::count));
    }

    private static List<Target> all() {
        return Stream.of(Difficulty.values()).flatMap(difficulty -> hunts.of(difficulty).stream()).toList();
    }

    @Test
    void theListsAreThoseAgreedOn() {
        assertEquals(List.of(), hunts.of(Difficulty.EASY));
        assertEquals(Map.of("minecraft:zombie", 10, "minecraft:skeleton", 8, "minecraft:spider", 6, "minecraft:creeper", 4), counts(false, Difficulty.MEDIUM));
        assertEquals(Map.of("hostile", 25, "minecraft:enderman", 2, "minecraft:blaze", 6, "minecraft:wither_skeleton", 3), counts(false, Difficulty.HARD));
        assertEquals(Map.of("minecraft:rotten_flesh", 16, "minecraft:bone", 12, "minecraft:spider_eye", 4, "minecraft:gunpowder", 5), counts(true, Difficulty.MEDIUM));
        assertEquals(Map.of("minecraft:ender_pearl", 2, "minecraft:blaze_rod", 3, "minecraft:ghast_tear", 1), counts(true, Difficulty.HARD));
        assertEquals(Set.of("minecraft:blaze", "minecraft:wither_skeleton", "minecraft:blaze_rod", "minecraft:ghast_tear"),
                all().stream().filter(target -> hunts.nether().contains(target.id())).map(Target::id).collect(Collectors.toSet()));
        assertEquals(4, hunts.nether().size());
        assertEquals(14, hunts.restDays());
        assertEquals(32, hunts.helperBlocks());
    }

    @Test
    void theirKinCountAndNobodyElse() {
        Map<String, Set<String>> also = all().stream().filter(target -> !target.also().isEmpty()).collect(Collectors.toMap(Target::id, Target::also));
        assertEquals(Map.of("minecraft:zombie", Set.of("minecraft:husk", "minecraft:drowned", "minecraft:zombie_villager"),
                "minecraft:skeleton", Set.of("minecraft:stray", "minecraft:bogged"), "minecraft:spider", Set.of("minecraft:cave_spider")), also);
    }

    @Test
    void allOfItIsInTheGame() {
        all().forEach(target -> assertTrue(target.exists(), target.id()));
        assertTrue(all().stream().flatMap(target -> target.also().stream())
                .allMatch(id -> net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.containsKey(net.minecraft.resources.ResourceLocation.parse(id))));
    }

    @Test
    void theEagerAreThereInTheColony() {
        Set<String> jobs = new TreeSet<>(JsonParser.parseString(ContentLibrary.bundled(GiftTastes.FILE)).getAsJsonObject().getAsJsonObject("jobs").keySet());
        assertTrue(jobs.containsAll(hunts.eager().jobs()), "" + hunts.eager().jobs());
        assertTrue(hunts.eager().jobs().containsAll(Set.of("knight", "ranger", "alchemist")));
        Set<String> characters = Archetypes.parse(ContentLibrary.bundled(Archetypes.FILE)).stream().map(Archetype::id).collect(Collectors.toSet());
        assertTrue(characters.containsAll(hunts.eager().characters()));
        assertEquals(Set.of("worrier"), hunts.eager().characters());
        assertTrue(hunts.eager().times() > 1);
    }

    @Test
    void eachHasItsLines() throws java.io.IOException {
        for (String language : new String[] {"en_us", "ru_ru"}) {
            JsonObject lang;
            try (var in = new InputStreamReader(getClass().getResourceAsStream("/assets/hearthvalley/lang/" + language + ".json"), StandardCharsets.UTF_8)) {
                lang = JsonParser.parseReader(in).getAsJsonObject();
            }
            Set<String> without = new HashSet<>();
            all().stream().map(HuntErrand::topic).filter(topic -> !lang.has("hearthvalley.line.request.offer." + topic + ".1")).forEach(without::add);
            assertEquals(Set.of(), without, language);
            for (String key : new String[] {Need.TARGET, "hearthvalley.request.hunt.hostile", "hearthvalley.book.request.killed", "hearthvalley.book.request.closed.monsters"}) {
                assertTrue(lang.has(key), language + " " + key);
            }
        }
    }

    @Test
    void aBrokenFileOrOneForOtherRulesGivesWayToTheModsOwn() {
        assertEquals(hunts, HuntTargets.parse("{"));
        assertEquals(hunts, HuntTargets.parse("{}"));
        assertEquals(hunts, HuntTargets.parse(BUNDLED.replace("\"format\": 1", "\"format\": 2")));
        assertEquals(hunts, HuntTargets.parse(BUNDLED.replace("\"count\": 10", "\"count\": 0")));
        assertEquals(hunts, HuntTargets.parse(BUNDLED.replace("\"count\": 10", "\"count\": 100")));
        assertEquals(hunts, HuntTargets.parse(BUNDLED.replace("\"times\": 2", "\"times\": -1")));
    }

    @Test
    void whatNoModHasIsLeftOut() {
        HuntTargets edited = HuntTargets.parse(BUNDLED.replace("\"minecraft:creeper\"", "\"nosuchmod:ogre\""));
        assertEquals(List.of("nosuchmod:ogre"), edited.of(Difficulty.MEDIUM).stream().filter(target -> !target.exists()).map(Target::id).toList());
    }
}
