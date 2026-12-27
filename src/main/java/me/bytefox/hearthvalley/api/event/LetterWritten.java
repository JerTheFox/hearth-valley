package me.bytefox.hearthvalley.api.event;

import java.util.UUID;

import me.bytefox.hearthvalley.colony.ColonyKey;

/**
 * A colonist wrote to a player: the letter waits in the player's book. {@code author} is "" for a present with no name
 * on it, and when a present the player hid at the Gift Exchange comes back to them; {@code key} is the lang key of the text ({@code <key>.f} for a line's feminine
 * form, which only some languages have). Experimental until 1.0.
 */
public record LetterWritten(ColonyKey colony, String author, UUID player, String key, String present) {
}
