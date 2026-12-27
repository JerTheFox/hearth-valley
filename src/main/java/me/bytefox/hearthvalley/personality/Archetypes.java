package me.bytefox.hearthvalley.personality;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.content.ContentLibrary;

/**
 * Reads {@code content/archetypes.json}: a list of archetypes; a broken entry is skipped with a warning. With none left the
 * mod's own are used: a character is picked once, and all would be ordinary for good.
 */
public final class Archetypes {
    public static final String FILE = "archetypes.json";

    private Archetypes() {
    }

    public static List<Archetype> parse(String json) {
        List<Archetype> archetypes = read(json);
        if (archetypes.isEmpty()) {
            HearthValley.LOGGER.warn("{} has no archetype to use, so the mod's own are used", FILE);
            return read(ContentLibrary.bundled(FILE));
        }
        return archetypes;
    }

    private static List<Archetype> read(String json) {
        List<Archetype> archetypes = new ArrayList<>();
        JsonElement root;
        try {
            root = JsonParser.parseString(json);
        } catch (RuntimeException e) {
            HearthValley.LOGGER.warn("{} is not valid JSON: {}", FILE, e.getMessage());
            return archetypes;
        }
        if (!root.isJsonArray()) {
            HearthValley.LOGGER.warn("{} should be a list of archetypes", FILE);
            return archetypes;
        }
        for (JsonElement element : root.getAsJsonArray()) {
            try {
                archetypes.add(one(element.getAsJsonObject()));
            } catch (RuntimeException e) {
                HearthValley.LOGGER.warn("Skipping an archetype in {}: {}", FILE, e.getMessage());
            }
        }
        return archetypes;
    }

    private static Archetype one(JsonObject json) {
        if (!json.has("id") || !json.has("family")) {
            throw new IllegalArgumentException("an archetype needs an id and a family: " + json);
        }
        Map<String, Double> skills = new HashMap<>();
        if (json.has("skills")) {
            json.getAsJsonObject("skills").entrySet().forEach(e -> skills.put(e.getKey(), e.getValue().getAsDouble()));
        }
        return new Archetype(json.get("id").getAsString(), json.get("family").getAsString(),
                number(json, "weight", 1), number(json, "contrariness", 0.35), skills);
    }

    private static double number(JsonObject json, String key, double fallback) {
        return json.has(key) ? json.get(key).getAsDouble() : fallback;
    }
}
