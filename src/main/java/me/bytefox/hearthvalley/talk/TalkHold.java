package me.bytefox.hearthvalley.talk;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.world.entity.LivingEntity;

/**
 * Who talks to whom through the menu: the colonist stays and looks at the player while it is open, so they don't walk
 * off while the player thinks. Let go when the menu closes, when somebody hits them, or after a good while with it left
 * open. Server thread only.
 */
public final class TalkHold {
    /** Ticks a colonist waits after the menu opens or the player's last choice: two minutes. */
    public static final long MAX_TICKS = 20 * 60 * 2;

    public record Hold(ColonyKey colony, int citizen, long until) {
    }

    /** Whose menu a player has open; the colonist may have gone back to work meanwhile. */
    private record Talk(ColonyKey colony, int citizen) {
    }

    private final Map<UUID, Hold> holds = new HashMap<>();
    private final Map<UUID, Talk> talks = new HashMap<>();

    public void hold(UUID player, ColonyKey colony, int citizen, long now) {
        talks.put(player, new Talk(colony, citizen));
        holds.put(player, new Hold(colony, citizen, now + MAX_TICKS));
    }

    /** The player closed the menu with this colonist; a menu with someone else since keeps its hold. */
    public void release(UUID player, ColonyKey colony, int citizen) {
        if (talking(player, colony, citizen)) {
            release(player);
        }
    }

    public void release(UUID player) {
        holds.remove(player);
        talks.remove(player);
    }

    /** The colonist goes about their day, though the player still has the menu open. */
    public void letGo(UUID player) {
        holds.remove(player);
    }

    /** Whether the player has the menu open with this colonist, held or not. */
    public boolean talking(UUID player, ColonyKey colony, int citizen) {
        return new Talk(colony, citizen).equals(talks.get(player));
    }

    /** Whether this colonist stands by the player. */
    public boolean holding(UUID player, ColonyKey colony, int citizen) {
        Hold hold = holds.get(player);
        return hold != null && hold.colony().equals(colony) && hold.citizen() == citizen;
    }

    /** A colonist somebody has just hit can't stand and listen: they have to fight or run. */
    static boolean hit(LivingEntity body) {
        return body.hurtTime > 0 && body.getLastHurtByMob() != null;
    }

    public boolean holding(UUID player) {
        return holds.containsKey(player);
    }

    /** The holds still on, by player; the ones past their time are dropped. */
    public Map<UUID, Hold> active(long now) {
        holds.values().removeIf(hold -> hold.until() < now);
        return Map.copyOf(holds);
    }

    public void clear() {
        holds.clear();
        talks.clear();
    }
}
