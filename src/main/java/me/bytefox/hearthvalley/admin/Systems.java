package me.bytefox.hearthvalley.admin;

import java.util.List;
import java.util.function.Supplier;

import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.parts.Parts;
import me.bytefox.hearthvalley.personality.Archetype;

/**
 * What the commands work on.
 *
 * @param characters the ids of the characters a colonist can have, as the content files say now
 * @param reload     reads the content files again
 */
public record Systems(Parts parts, Supplier<List<String>> characters, Runnable reload) {
    public static Systems of(HearthValley.Running running) {
        var tables = running.game().tables();
        return new Systems(running.parts(), () -> tables.archetypes().stream().map(Archetype::id).toList(), tables::reload);
    }

    public Hands hands() {
        return new Hands(parts.people.personalities, parts.people.friendship, parts.people.gifts);
    }
}
