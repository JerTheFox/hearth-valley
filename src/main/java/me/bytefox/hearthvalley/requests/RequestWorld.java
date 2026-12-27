package me.bytefox.hearthvalley.requests;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import net.minecraft.server.level.ServerPlayer;

/** The colonists as requests meet them in the world. */
public interface RequestWorld {
    /** Whether players can answer at all: MineColonies took the mod's window. */
    boolean works();

    /** What the colonist asks has changed: their mark and MineColonies' window are to show it at once. */
    void show(ICitizenData citizen);

    /** Makes sure MineColonies still has the colonist's request, saved apart from the mod's data. */
    void keep(ICitizenData citizen);

    /** Whether the colonist is up and about. */
    boolean awake(ICitizenData citizen);

    /** Whether the player is close enough to talk. */
    boolean near(ICitizenData citizen, ServerPlayer player);

    /** Whether the player has been to the Nether, and it is still open on this server. */
    boolean beenToNether(ServerPlayer player);

    /** Whether monsters come by themselves where the colony is: not on peaceful, nor with their spawning turned off. */
    boolean monsters(IColony colony);
}
