package me.bytefox.hearthvalley.book;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.server.level.ServerPlayer;

/**
 * Which colony's book each player opened last: the client names a colony by its number alone, and the book opens in any
 * dimension. Server thread only.
 */
public final class OpenBooks {
    private final Map<UUID, ColonyKey> open = new HashMap<>();

    public void opened(ServerPlayer player, IColony colony) {
        open.put(player.getUUID(), ColonyKey.of(colony));
    }

    /** The colony the player means by the number: the one of their book, or else the one of the dimension they're in. */
    public ColonyKey colony(ServerPlayer player, int id) {
        ColonyKey book = open.get(player.getUUID());
        return book != null && book.id() == id ? book : new ColonyKey(id, player.level().dimension());
    }

    /** The server stopped. */
    public void clear() {
        open.clear();
    }
}
