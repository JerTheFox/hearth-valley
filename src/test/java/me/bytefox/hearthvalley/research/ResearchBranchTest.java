package me.bytefox.hearthvalley.research;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

/**
 * The mod's branch of MineColonies' research tree holds together: MineColonies quietly drops a node whose level isn't
 * one more than its parent's, and every child of it with it, so a slip only shows in the server log.
 */
class ResearchBranchTest {
    private static final String ROOT = "/data/hearthvalley/researches/";
    private static final List<String> NODES = List.of("get_togethers", "village_news", "strong_community", "strong_community2");
    private static final List<String> EFFECTS = List.of(Research.STRONG_COMMUNITY, Research.GET_TOGETHERS, Research.VILLAGE_NEWS);

    private static JsonObject json(String path) throws IOException {
        try (InputStream in = ResearchBranchTest.class.getResourceAsStream(path)) {
            assertTrue(in != null, "missing " + path);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static Map<String, JsonObject> nodes() throws IOException {
        Map<String, JsonObject> nodes = new TreeMap<>();
        for (String node : NODES) {
            nodes.put("hearthvalley:community/" + node, json(ROOT + "community/" + node + ".json"));
        }
        return nodes;
    }

    @Test
    void eachNodeSitsOneLevelBelowItsParent() throws IOException {
        Map<String, JsonObject> nodes = nodes();
        for (var entry : nodes.entrySet()) {
            JsonObject node = entry.getValue();
            assertEquals("hearthvalley:community", node.get("branch").getAsString(), entry.getKey());
            int level = node.get("researchLevel").getAsInt();
            if (node.has("parentResearch")) {
                JsonObject parent = nodes.get(node.get("parentResearch").getAsString());
                assertTrue(parent != null, entry.getKey() + ": no such parent");
                assertEquals(parent.get("researchLevel").getAsInt() + 1, level, entry.getKey());
            } else {
                assertEquals(1, level, entry.getKey() + ": a node without a parent is on the first level");
            }
            assertTrue(level <= 6, entry.getKey());
        }
        assertTrue(json(ROOT + "community.json").has("branch-name"));
    }

    @Test
    void noNodeIsLeftOverAndStrongCommunityStartsFromGetTogethers() throws Exception {
        Path folder = Path.of(ResearchBranchTest.class.getResource(ROOT + "community/").toURI());
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.toList()) {
                String name = file.getFileName().toString();
                if (name.endsWith(".json")) {
                    assertTrue(NODES.contains(name.substring(0, name.length() - ".json".length())), "leftover node: " + name);
                }
            }
        }
        assertEquals("hearthvalley:community/get_togethers",
                json(ROOT + "community/strong_community.json").get("parentResearch").getAsString());
        assertTrue(!json(ROOT + "community/get_togethers.json").has("parentResearch"), "get_togethers has no parent");
    }

    @Test
    void everyEffectANodeGivesExistsAndIsReadByTheMod() throws IOException {
        List<String> given = new ArrayList<>();
        for (JsonObject node : nodes().values()) {
            for (JsonElement effect : node.getAsJsonArray("effects")) {
                String id = effect.getAsJsonObject().get("id").getAsString();
                assertTrue(id.startsWith("hearthvalley:effects/"), id);
                String name = id.substring("hearthvalley:effects/".length());
                JsonObject levels = json(ROOT + "effects/" + name + ".json");
                assertTrue(levels.getAsJsonArray("levels").size() >= effect.getAsJsonObject().get("level").getAsInt(), id);
                given.add(name);
            }
        }
        assertTrue(given.containsAll(EFFECTS), "every effect the mod reads has a node: " + given);
    }

    @Test
    void namesAndDescriptionsAreInBothLanguages() throws IOException {
        for (String language : List.of("en_us", "ru_ru")) {
            JsonObject lang = json("/assets/hearthvalley/lang/" + language + ".json");
            assertTrue(lang.has("com.hearthvalley.research.community.name"), language);
            for (String node : NODES) {
                assertTrue(lang.has("com.hearthvalley.research.community." + node + ".name"), language + " " + node);
            }
            for (String effect : EFFECTS) {
                assertTrue(lang.has("com.hearthvalley.research.effects." + effect + ".description"), language + " " + effect);
            }
        }
    }
}
