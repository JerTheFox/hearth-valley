package me.bytefox.hearthvalley.voice;

import java.util.ArrayList;
import java.util.List;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.personality.Archetype;

/**
 * Whose lines a colonist says: a child's first if they are one, then their character's, then their character's family's
 * (cheerful, grumpy, quiet, chatty), then the family's most typical character's (so a character a server adds without
 * lines of its own still speaks); a line nobody in the chain has falls back to anyone's.
 *
 * @param female says a line's feminine form where the language has one ({@link LineBook#FEMININE})
 */
public record Voice(String archetype, String family, boolean child, boolean female) {
    static final String CHILD = "child";
    /** The character whose lines stand for each family's. */
    private static final java.util.Map<String, String> TYPICAL = java.util.Map.of(
            "cheerful", "optimist", "grumpy", "grumbler", "quiet", "quiet", "chatty", "chatterbox");

    /** The voice of this colonist, who has this character. */
    public static Voice of(ICitizenData citizen, Archetype archetype) {
        return new Voice(archetype.id(), archetype.family(), citizen.isChild(), citizen.isFemale());
    }

    /** The voices to try, most particular first; "" stands for anyone. */
    List<String> chain() {
        List<String> chain = new ArrayList<>();
        if (child) {
            chain.add(CHILD);
        }
        chain.add(archetype);
        chain.add(family);
        // A family the mod doesn't know speaks like the cheerful one, so nobody stays silent.
        String typical = TYPICAL.getOrDefault(family, TYPICAL.get("cheerful"));
        if (typical != null && !typical.equals(archetype)) {
            chain.add(typical);
        }
        chain.add("");
        return chain;
    }
}
