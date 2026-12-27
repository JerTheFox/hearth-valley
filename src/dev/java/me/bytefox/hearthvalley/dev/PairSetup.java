package me.bytefox.hearthvalley.dev;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.permissions.IPermissions;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Server side of {@code pair}: two real players, the owner {@code Dev} and {@code Sam}. Each game says when it has come to
 * a place in the scenario and with what; once both have, both are told to go on, so they click in the same moment, and each
 * knows what the other has got.
 */
final class PairSetup {
    static final String OWNER = "Dev";
    static final String OTHER = "Sam";
    /** From a game: {@code <place>|<what the server does once both are here, or nothing>|<what this player has>}. */
    static final String HERE = "[live run] here ";
    /** To both games: {@code <place>|<the owner's>|<the other's>}. */
    static final String GO = "[live run] go ";

    private static final Map<String, Map<String, String>> PLACES = new HashMap<>();
    /** What the server does at a place, as whichever of the two came first or second asked for it. */
    private static final Map<String, String> DOES = new HashMap<>();
    private static IColony colony;
    private static Vec3 base;

    private PairSetup() {
    }

    /** A run of two games. */
    static boolean running() {
        return LiveRuns.run().equals("pair") || LiveRuns.run().equals("admin") || LiveRuns.run().equals("request-pair");
    }

    static boolean both(List<ServerPlayer> players) {
        return List.of(OWNER, OTHER).stream().allMatch(name -> players.stream().anyMatch(one -> name(one).equals(name)));
    }

    private static String name(ServerPlayer player) {
        return player.getGameProfile().getName();
    }

    static void start(ServerPlayer owner, IColony colony) {
        PairSetup.colony = colony;
        base = owner.position();
        rank(owner, "officer");
        LiveRuns.report("{} is {}, {} is {}", OWNER, colony.getPermissions().getRank(owner).getName(), OTHER, colony.getPermissions().getRank(other(owner)).getName());
    }

    private static ServerPlayer other(ServerPlayer owner) {
        return owner.server.getPlayerList().getPlayerByName(OTHER);
    }

    private static void rank(ServerPlayer owner, String rank) {
        IPermissions permissions = colony.getPermissions();
        ServerPlayer other = other(owner);
        var given = rank.equals("officer") ? permissions.getRankOfficer() : permissions.getRankFriend();
        if (!permissions.getPlayers().containsKey(other.getUUID())) {
            permissions.addPlayer(other.getGameProfile(), given);
        }
        permissions.setPlayerRank(other.getUUID(), given, owner.level());
        // Commands are for whoever plays an officer; a friend is a player like any.
        if (rank.equals("officer")) {
            owner.server.getPlayerList().op(other.getGameProfile());
        } else {
            owner.server.getPlayerList().deop(other.getGameProfile());
        }
    }

    static void here(ServerPlayer player, String words) {
        String[] parts = words.split("\\|", 3);
        Map<String, String> come = PLACES.computeIfAbsent(parts[0], place -> new LinkedHashMap<>());
        come.put(name(player), parts[2]);
        if (!parts[1].isEmpty()) {
            DOES.put(parts[0], parts[1]);
        }
        if (come.size() < 2) {
            return;
        }
        PLACES.remove(parts[0]);
        ServerPlayer owner = player.server.getPlayerList().getPlayerByName(OWNER);
        String does = DOES.remove(parts[0]);
        if (does != null) {
            does(owner, does);
        }
        LiveRuns.report("{}: {}", parts[0], come.entrySet().stream().map(one -> one.getKey() + " '" + one.getValue() + "'").collect(Collectors.joining(", ")));
        for (ServerPlayer one : List.of(owner, other(owner))) {
            one.sendSystemMessage(Component.literal(GO + parts[0] + "|" + come.get(OWNER) + "|" + come.get(OTHER)));
        }
    }

    private static void does(ServerPlayer owner, String what) {
        switch (what) {
            case "stand" -> {
                // Side by side, looking the same way.
                owner.connection.teleport(base.x, base.y, base.z, 0, 0);
                other(owner).connection.teleport(base.x - 2, base.y, base.z, 0, 0);
            }
            // As far as a helper doesn't help any more, whatever the ground is like.
            case "far" -> {
                BlockPos there = owner.serverLevel().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, BlockPos.containing(base.x - 40, base.y, base.z));
                other(owner).connection.teleport(there.getX() + 0.5, there.getY(), there.getZ() + 0.5, 0, 0);
            }
            case "prey" -> RequestSetup.prey(other(owner), "hand");
            case "officer", "friend" -> rank(owner, what);
            case String request when request.startsWith("request ") -> RequestSetup.asked(owner, request.substring("request ".length()));
            default -> owner.server.getCommands().performPrefixedCommand(owner.createCommandSourceStack().withPermission(4), what);
        }
    }
}
