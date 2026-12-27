package me.bytefox.hearthvalley.colony;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.colony.permissions.Rank;
import net.minecraft.server.level.ServerPlayer;

/** The one place the mod asks MineColonies about colonies and players in them. */
public final class Colonies {
    /** A player's standing in a colony, as MineColonies ranks it: friends look, officers act, the owner does all. */
    public enum Role {
        OWNER, OFFICER, FRIEND, OTHER;

        /** Whether the role may act in the colony, not only look. */
        public boolean acts() {
            return this == OWNER || this == OFFICER;
        }
    }

    private Colonies() {
    }

    /** The colony whose land the player stands on, or null. */
    public static IColony at(ServerPlayer player) {
        return IColonyManager.getInstance().getColonyByPosFromWorld(player.level(), player.blockPosition());
    }

    public static List<IColony> all() {
        return IColonyManager.getInstance().getAllColonies();
    }

    public static Role role(ServerPlayer player, IColony colony) {
        return role(colony.getPermissions().getRank(player));
    }

    /** A rank of the server's own that may manage the colony is as good as an officer's; its other own ranks are nobody. */
    private static Role role(Rank rank) {
        if (rank == null) {
            return Role.OTHER;
        }
        return switch (rank.getId()) {
            case IPermissions.OWNER_RANK_ID -> Role.OWNER;
            case IPermissions.OFFICER_RANK_ID -> Role.OFFICER;
            case IPermissions.FRIEND_RANK_ID -> Role.FRIEND;
            case IPermissions.NEUTRAL_RANK_ID, IPermissions.HOSTILE_RANK_ID -> Role.OTHER;
            default -> rank.isColonyManager() && !rank.isHostile() ? Role.OFFICER : Role.OTHER;
        };
    }

    /** Whether the colony holds the player for an enemy: its people don't talk to them. */
    public static boolean hostile(ServerPlayer player, IColony colony) {
        Rank rank = colony.getPermissions().getRank(player);
        return rank != null && (rank.getId() == IPermissions.HOSTILE_RANK_ID || rank.isHostile());
    }

    /** The colony's mayors: its owner and officers, by player id. */
    public static Set<UUID> mayors(IColony colony) {
        try {
            IPermissions permissions = colony.getPermissions();
            return permissions.getPlayers().keySet().stream().filter(id -> role(permissions.getRank(id)).acts()).collect(Collectors.toSet());
        } catch (RuntimeException e) {
            return Set.of();
        }
    }

    /** Whether the player, in the game or not, is one of the colony's: its owner, an officer or a friend. */
    public static boolean member(IColony colony, UUID player) {
        return role(colony.getPermissions().getRank(player)) != Role.OTHER;
    }

    /** Whether the colonist is up and about: not asleep, alive and loaded. */
    public static boolean awake(ICitizenData citizen) {
        var entity = citizen.getEntity();
        return !citizen.isAsleep() && entity.isPresent() && entity.get().isAlive() && !entity.get().isSleeping();
    }
}
