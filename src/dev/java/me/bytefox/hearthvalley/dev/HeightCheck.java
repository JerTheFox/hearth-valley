package me.bytefox.hearthvalley.dev;

import java.util.Comparator;
import java.util.List;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import me.bytefox.hearthvalley.bubbles.SpeechBubbles;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Where a bubble sits over colonists of different heights (MineColonies draws them 0.85 to 1.15 of the usual size, while
 * the entity's own height stays): a short and a tall one side by side. Screenshot {@code live-heights.png}.
 */
final class HeightCheck {
    private static final double[] HEIGHTS = {0.85, 1.15};
    private static final double DISTANCE = 5;
    private static final int TIMEOUT = 600;

    private int ticks;
    private int said = -1;

    /** Server side: two working colonists set to the two heights and held in a row in front of the player. */
    static Runnable start(ServerPlayer player, IColony colony) {
        List<ICitizenData> row = colony.getCitizenManager().getCitizens().stream()
                .filter(c -> !c.isChild() && c.getJob() != null && c.getEntity().isPresent())
                .sorted(Comparator.comparingDouble(c -> c.getEntity().get().distanceToSqr(player)))
                .limit(HEIGHTS.length).toList();
        if (row.size() < HEIGHTS.length) {
            LiveRuns.report("FAIL, only {} working colonists loaded", row.size());
            return () -> { };
        }
        for (int i = 0; i < HEIGHTS.length; i++) {
            LiveRuns.report("{}: height {} set to {}", row.get(i).getName(), row.get(i).getHeightModifier(), HEIGHTS[i]);
            row.get(i).setHeightModifier(HEIGHTS[i]);
        }
        Vec3 look = player.getLookAngle().multiply(1, 0, 1).normalize();
        Vec3 side = new Vec3(-look.z, 0, look.x);
        Vec3 middle = player.position().add(look.scale(DISTANCE));
        player.lookAt(EntityAnchorArgument.Anchor.EYES, middle.add(0, 2, 0));
        int[] wait = {0};
        return () -> {
            if (wait[0]++ % 5 != 0) {
                return;
            }
            // The client learns a height with the rest of the colonist's data, sent when marked dirty.
            if (wait[0] % 100 == 1) {
                row.forEach(c -> c.markDirty(0));
            }
            for (int i = 0; i < HEIGHTS.length; i++) {
                Vec3 at = middle.add(side.scale((i - 0.5) * 3));
                row.get(i).getEntity().ifPresent(body -> {
                    body.getNavigation().stop();
                    if (body.position().distanceTo(at) > 0.3) {
                        body.teleportTo(at.x, at.y, at.z);
                    }
                });
            }
        };
    }

    /** Client side: once both heights have arrived, a line over each; true when the check is over. */
    boolean tick(Minecraft minecraft) {
        ticks++;
        List<AbstractEntityCitizen> row = minecraft.level.getEntitiesOfClass(AbstractEntityCitizen.class,
                minecraft.player.getBoundingBox().inflate(DISTANCE + 3), c -> c.getCitizenDataView() != null);
        if (said < 0 && ticks > 60 && row.stream().anyMatch(c -> c.getCitizenDataView().getHeightModifier() == HEIGHTS[0])
                && row.stream().anyMatch(c -> c.getCitizenDataView().getHeightModifier() == HEIGHTS[1])) {
            said = ticks;
            for (AbstractEntityCitizen colonist : row) {
                double height = colonist.getCitizenDataView().getHeightModifier();
                SpeechBubbles.say(colonist.getId(), Component.literal("My height is " + height));
                LiveRunsClient.report("{}: height {}, getBbHeight {}", colonist.getName().getString(), height, colonist.getBbHeight());
            }
        }
        if (said >= 0 && ticks - said == 20) {
            LiveRunsClient.shot(minecraft, "live-heights");
            LiveRunsClient.report("PASS, the bubbles are on the screenshot");
            return true;
        }
        if (ticks > TIMEOUT) {
            LiveRunsClient.report("FAIL, the heights never arrived, seen {}", row.stream()
                    .map(c -> c.getName().getString() + " " + c.getCitizenDataView().getHeightModifier()).toList());
            return true;
        }
        return false;
    }
}
