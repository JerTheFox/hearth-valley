package me.bytefox.hearthvalley.personality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

import me.bytefox.hearthvalley.content.ContentLibrary;
import org.junit.jupiter.api.Test;

class PersonalityLogicTest {
    private static final Archetype BRUTE = new Archetype("brute", "grumpy", 10, 0.35,
            Map.of("Strength", 1.0, "Intelligence", -1.0));
    private static final Archetype THINKER = new Archetype("thinker", "quiet", 10, 0.35,
            Map.of("Intelligence", 1.0, "Strength", -1.0));
    private static final List<Archetype> BOTH = List.of(BRUTE, THINKER);

    private static final Map<String, Integer> STRONG = Map.of("Strength", 20, "Intelligence", 2, "Focus", 8);
    private static final Map<String, Integer> CLEVER = Map.of("Strength", 2, "Intelligence", 20, "Focus", 8);

    @Test
    void readsTheArchetypesFileAndSkipsABrokenEntry() {
        List<Archetype> read = Archetypes.parse("""
                [{"id": "grumbler", "family": "grumpy", "weight": 7,
                  "skills": {"Strength": 0.6, "Intelligence": -0.4}},
                 {"id": "broken"},
                 {"id": "quiet", "family": "quiet", "weight": 8}]""");
        assertEquals(List.of("grumbler", "quiet"), read.stream().map(Archetype::id).toList());
        assertEquals("grumpy", read.get(0).family());
        assertEquals(0.6, read.get(0).skills().get("Strength"));
        List<Archetype> own = Archetypes.parse(ContentLibrary.bundled(Archetypes.FILE));
        assertEquals(own, Archetypes.parse("not json"), "a character is picked for good: nobody becomes ordinary over a typo");
        assertEquals(own, Archetypes.parse("{}"));
        assertEquals(own, Archetypes.parse("[{\"id\": \"no family\"}]"));
    }

    @Test
    void theModBringsSeventeenCharactersInFourFamilies() {
        List<Archetype> bundled = Archetypes.parse(ContentLibrary.bundled(Archetypes.FILE));
        assertEquals(Set.of("optimist", "joker", "dreamer", "grumbler", "idler", "workhorse", "quiet", "thinker", "worrier",
                "chatterbox", "gossip", "caring", "superstitious", "veteran", "proud", "curious", "simple"),
                bundled.stream().map(Archetype::id).collect(Collectors.toSet()));
        assertEquals(Set.of("cheerful", "grumpy", "quiet", "chatty"),
                bundled.stream().map(Archetype::family).collect(Collectors.toSet()));
    }

    private static Map<String, Integer> pickMany(Map<String, Integer> skills, List<String> parents, double inherit) {
        Map<String, Integer> counts = new HashMap<>();
        Random random = new Random(42);
        for (int i = 0; i < 2000; i++) {
            counts.merge(ArchetypePicker.pick(BOTH, skills, parents, inherit, random).id(), 1, Integer::sum);
        }
        return counts;
    }

    @Test
    void skillsMostlyDecideButChanceStillPlaysAPart() {
        Map<String, Integer> strong = pickMany(STRONG, List.of(), 0);
        assertTrue(strong.get("brute") > 1400, strong.toString());
        assertTrue(strong.getOrDefault("thinker", 0) > 150, strong.toString());
        Map<String, Integer> clever = pickMany(CLEVER, List.of(), 0);
        assertTrue(clever.get("thinker") > 1400, clever.toString());
    }

    @Test
    void childrenSometimesTakeAfterAParent() {
        int thinkers = pickMany(STRONG, List.of("thinker"), 0.3).getOrDefault("thinker", 0);
        int without = pickMany(STRONG, List.of(), 0).getOrDefault("thinker", 0);
        assertTrue(thinkers > without + 400, thinkers + " vs " + without);
    }

    @Test
    void unknownParentArchetypesAreIgnored() {
        assertEquals(2000, pickMany(STRONG, List.of("deleted-archetype"), 1.0).values().stream().mapToInt(Integer::intValue).sum());
    }

    @Test
    void anEmptyListFallsBackToAnOrdinaryColonist() {
        assertEquals(Archetype.ORDINARY, ArchetypePicker.pick(List.of(), STRONG, List.of(), 0, new Random(1)));
    }
}
