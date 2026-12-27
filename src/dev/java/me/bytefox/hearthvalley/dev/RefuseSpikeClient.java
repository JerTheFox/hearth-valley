package me.bytefox.hearthvalley.dev;

import com.minecolonies.api.colony.ICitizenDataView;
import com.minecolonies.api.colony.IColonyManager;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;

/**
 * Spike 005b, client side: looks at the refusing colonist (the cog over the head), opens their window the way a
 * player does, by right-clicking them, and answers. Screenshots {@code live-refuse-*.png}.
 */
final class RefuseSpikeClient {
    private final int colonyId;
    private final int citizenId;
    private int ticks;

    RefuseSpikeClient(int colonyId, int citizenId) {
        this.colonyId = colonyId;
        this.citizenId = citizenId;
    }

    /** One client tick; true when the client's part is over (the server reports the result). */
    boolean tick(Minecraft minecraft) {
        ticks++;
        var colony = IColonyManager.getInstance().getColonyView(colonyId, minecraft.level.dimension());
        ICitizenDataView view = colony == null ? null : colony.getCitizen(citizenId);
        if (view == null) {
            LiveRunsClient.report("FAIL, no view of colonist {}", citizenId);
            return true;
        }
        if (ticks == 60) {
            LiveRunsClient.report("client: blocking interactions {}, interactions {}", view.hasBlockingInteractions(),
                    view.getOrderedInteractions().stream().map(i -> i.getType()).toList());
            LiveRunsClient.shot(minecraft, "live-refuse-1-icon");
        } else if (ticks == 80) {
            var body = minecraft.level.getEntity(view.getEntityId());
            if (body == null) {
                LiveRunsClient.report("FAIL, the colonist's body isn't loaded on the client");
                return true;
            }
            var result = minecraft.gameMode.interact(minecraft.player, body, InteractionHand.MAIN_HAND);
            LiveRunsClient.report("right click on {}: {}", view.getName(), result);
        } else if (ticks == 140) {
            LiveRunsClient.report("screen {}", minecraft.screen == null ? "none" : minecraft.screen.getClass().getSimpleName());
            LiveRunsClient.shot(minecraft, "live-refuse-2-window");
        } else if (ticks == 160) {
            var grudge = view.getOrderedInteractions().stream().filter(i -> GrudgeInteraction.TYPE.equals(i.getType())).findFirst();
            if (grudge.isEmpty()) {
                LiveRunsClient.report("FAIL, the client has no grudge interaction");
                return true;
            }
            grudge.get().onClientResponseTriggered(0, minecraft.player, view, null);
            minecraft.setScreen(null);
        } else if (ticks == 260) {
            LiveRunsClient.report("after the answer: blocking interactions {}", view.hasBlockingInteractions());
            LiveRunsClient.shot(minecraft, "live-refuse-3-after");
            return true;
        }
        return false;
    }
}
