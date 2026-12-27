package me.bytefox.hearthvalley.dev;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.minecolonies.api.colony.ICitizen;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.interactionhandling.ChatPriority;
import com.minecolonies.api.colony.interactionhandling.IInteractionResponseHandler;
import com.minecolonies.api.util.Tuple;
import com.minecolonies.core.colony.interactionhandling.ServerCitizenInteraction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

/**
 * Spike 005b: a colonist who refuses to work, shown the way MineColonies shows a blocking problem: the red cog with
 * "!" over the head, the reason and our answers in MineColonies' own citizen window. The client view casts every
 * interaction to {@link ServerCitizenInteraction}, so ours extends it. MineColonies looks interaction types up in its
 * own namespace: the type is registered as {@code minecolonies:hearthvalley_grudge} ({@link GrudgeRegistration}).
 */
public final class GrudgeInteraction extends ServerCitizenInteraction {
    static final String TYPE = "hearthvalley_grudge";
    /** The validator's key: MineColonies finds the check by it again after loading the world. */
    static final Component VALIDATOR = Component.literal("hearthvalley:grudge");
    /** Colonists who hold a grudge right now: the interaction stays while the id is here. */
    static final Set<Integer> HOLDING = ConcurrentHashMap.newKeySet();
    /** The answer the server got last, for the spike to report. */
    static volatile String answered;

    public GrudgeInteraction(ICitizen citizen) {
        super(citizen);
    }

    @SafeVarargs
    GrudgeInteraction(Component inquiry, Tuple<Component, Component>... responses) {
        super(inquiry, true, ChatPriority.BLOCKING, citizen -> HOLDING.contains(citizen.getId()), VALIDATOR, responses);
    }

    @Override
    public void onServerResponseTriggered(int response, Player player, ICitizenData citizen) {
        answered = getPossibleResponses().get(response).getString();
        if (response == 0) {
            HOLDING.remove(citizen.getId());
            citizen.setPaused(false);
        }
    }

    @Override
    public List<IInteractionResponseHandler> genChildInteractions() {
        return List.of();
    }

    @Override
    public String getType() {
        return TYPE;
    }
}
