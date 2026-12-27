package me.bytefox.hearthvalley.friendship;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Who has been in the game on the current day: a day nobody played doesn't count against them. Friendships of an absent
 * player wait, a colony none of whose mayors played stands still. Also the last day each player was seen, to tell a
 * mayor still playing from one long gone; not saved, so after a restart a mayor counts again once they come in. Server
 * thread only.
 */
public final class Presence {
    private final Set<UUID> today = new HashSet<>();
    private final Map<UUID, Long> lastSeen = new HashMap<>();

    public void seen(UUID player) {
        today.add(player);
    }

    public boolean present(UUID player) {
        return today.contains(player);
    }

    /** A new day, {@code day}, begins: those seen on the one that ended were last seen then; nobody is yet. */
    public void newDay(long day) {
        today.forEach(player -> lastSeen.put(player, day));
        today.clear();
    }

    /** The server stopped: another world has its own days. */
    public void clear() {
        today.clear();
        lastSeen.clear();
    }

    /** Whether the player has been in the game today or within the last {@code days} days. */
    public boolean active(UUID player, long now, int days) {
        Long seen = lastSeen.get(player);
        return today.contains(player) || seen != null && now - seen < days;
    }
}
