package me.bytefox.hearthvalley.personality;

import java.util.Map;

/**
 * A kind of character, from {@code content/archetypes.json}. Its name and album text are lang keys
 * {@code hearthvalley.character.<id>} and {@code hearthvalley.character.<id>.album}.
 *
 * @param family        the voice family whose lines a character falls back to: cheerful, grumpy, quiet or chatty
 * @param weight        how common the archetype is, relative to the others
 * @param contrariness  0 to 1: how often the colonist disagrees
 * @param skills        MineColonies skill name to affinity: positive values make the archetype likelier for colonists
 *                      strong in that skill, negative ones for those weak in it
 */
public record Archetype(String id, String family, double weight, double contrariness,
                        Map<String, Double> skills) {

    /** Used when no archetypes are left in the file. */
    public static final Archetype ORDINARY = new Archetype("ordinary", "cheerful", 1, 0.35, Map.of());

    public Archetype {
        skills = Map.copyOf(skills);
    }
}
