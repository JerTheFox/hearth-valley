package me.bytefox.hearthvalley.dev;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.util.Tuple;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * Spike 005b, server side: a working colonist refuses to work after a quarrel. MineColonies' own pause keeps them off
 * work, {@link GrudgeInteraction} shows why; answering "Let's talk" in their window ends both.
 */
final class RefuseSpike {
    static final String INQUIRY = "We had a quarrel, mayor. I'm not working today.";
    static final String COLONIST = "[live run] colonist: ";
    private static final int TIMEOUT_TICKS = 20 * 180;

    private final ICitizenData colonist;
    private int ticks;

    private RefuseSpike(ICitizenData colonist) {
        this.colonist = colonist;
    }

    /** Puts the quarrel on a colonist in front of the player; null if there is nobody to take it. */
    static RefuseSpike start(ServerPlayer player, IColony colony) {
        ICitizenData colonist = colony.getCitizenManager().getCitizens().stream()
                .filter(c -> !c.isChild() && c.getJob() != null && c.getEntity().isPresent()).findFirst().orElse(null);
        if (colonist == null) {
            LiveRuns.report("FAIL, no working colonist loaded");
            return null;
        }
        var body = colonist.getEntity().get();
        Vec3 front = player.position().add(player.getLookAngle().multiply(4, 0, 4));
        body.teleportTo(front.x, player.getY(), front.z);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, body.getEyePosition());
        colonist.setPaused(true);
        GrudgeInteraction.HOLDING.add(colonist.getId());
        // MineColonies reads answers as translation keys: plain text breaks the click.
        colonist.triggerInteraction(new GrudgeInteraction(text("inquiry", INQUIRY),
                new Tuple<>(text("talk", "Let's talk it over"), text("talk.result", "Fine. Maybe I was too harsh.")),
                new Tuple<>(text("rest", "Take the day off then"), text("rest.result", "I will."))));
        LiveRuns.report("{} (id {}) refuses to work: paused {}", colonist.getName(), colonist.getId(), colonist.isPaused());
        player.sendSystemMessage(Component.literal(COLONIST + colonist.getId()));
        return new RefuseSpike(colonist);
    }

    private static Component text(String key, String fallback) {
        return Component.translatableWithFallback("hearthvalley.spike.grudge." + key, fallback);
    }

    void tick() {
        ticks++;
        if (GrudgeInteraction.answered != null) {
            boolean working = !colonist.isPaused();
            boolean cleared = !GrudgeInteraction.HOLDING.contains(colonist.getId());
            LiveRuns.report("answered '{}': unpaused {}, grudge gone {}", GrudgeInteraction.answered, working, cleared);
            LiveRuns.report(working && cleared ? "PASS, the answer in MineColonies' window ended the refusal"
                    : "FAIL, the refusal is still on");
            LiveRuns.done();
        } else if (ticks > TIMEOUT_TICKS) {
            LiveRuns.report("FAIL, no answer came from the window");
            LiveRuns.done();
        }
    }
}
