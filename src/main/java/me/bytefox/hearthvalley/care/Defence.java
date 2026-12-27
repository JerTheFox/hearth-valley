package me.bytefox.hearthvalley.care;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.entity.ai.combat.threat.IThreatTableEntity;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.core.entity.ai.workers.guard.AbstractEntityAIGuard;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.Guarded;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * Guards who are the player's friends against whoever hurt the player. A guard is asked once a fight, and only about an
 * enemy MineColonies lets them hit: any other would stay first on their list, never be hit, and hide the real ones for
 * two minutes. An enemy the guard hasn't taken on in a moment (too far from their post) is taken back for the same
 * reason. Only a guard who took the enemy on has helped. Server thread only.
 */
final class Defence {
    /** How much a friend-guard minds the attacker: well above what a passing mob earns. */
    private static final int THREAT = 100;
    /** How long a guard has to take the enemy on, in ticks: they look at their list four times a second. */
    private static final int ANSWER = 40;
    /** How long after the last blow, or the guard's no, the fight is remembered, in ticks. */
    private static final int REMEMBERED = 200;

    private enum State { ASKED, HELPS, REFUSED }

    private record Fight(ColonyKey colony, int guard, UUID player, UUID enemy) {
    }

    private record Answer(State state, long until) {
    }

    private final Care care;
    private final Guarded guarded = new Guarded("Friends among the guards");
    private final Map<Fight, Answer> fights = new HashMap<>();

    Defence(Care care) {
        this.care = care;
    }

    /** The enemy hurt the player: every friend among the guards near is asked to step in. */
    void hurt(ServerPlayer player, LivingEntity enemy) {
        guarded.run(() -> care.defenders(player).forEach(guard -> guarded.run(() -> ask(guard, player, enemy))));
    }

    private void ask(ICitizenData guard, ServerPlayer player, LivingEntity enemy) {
        Fight fight = new Fight(ColonyKey.of(guard.getColony()), guard.getId(), player.getUUID(), enemy.getUUID());
        Answer answer = fights.get(fight);
        if (answer != null && care.now() < answer.until()) {
            if (answer.state() == State.HELPS) {
                fights.put(fight, new Answer(State.HELPS, care.now() + REMEMBERED));
            }
            return;
        }
        AbstractEntityCitizen body = guard.getEntity().orElse(null);
        if (guard.getWorkBuilding() == null || !(body instanceof IThreatTableEntity threats)
                || !AbstractEntityAIGuard.isAttackableTarget(body, enemy)) {
            return;
        }
        int missing = THREAT - Math.max(0, threats.getThreatTable().getThreatFor(enemy));
        if (missing > 0) {
            threats.getThreatTable().addThreat(enemy, missing);
        }
        fights.put(fight, new Answer(State.ASKED, care.now() + ANSWER));
    }

    /** Looks at who has taken their enemy on. */
    void tick(MinecraftServer server) {
        long time = care.now();
        for (Iterator<Map.Entry<Fight, Answer>> all = fights.entrySet().iterator(); all.hasNext(); ) {
            Map.Entry<Fight, Answer> one = all.next();
            Answer answer = one.getValue();
            if (answer.state() != State.ASKED) {
                if (time >= answer.until()) {
                    all.remove();
                }
                continue;
            }
            guarded.run(() -> {
                Fight fight = one.getKey();
                ICitizenData guard = guard(fight);
                AbstractEntityCitizen body = guard == null ? null : guard.getEntity().orElse(null);
                if (body != null && body.getTarget() != null && body.getTarget().getUUID().equals(fight.enemy())) {
                    // Against several enemies, or with several guards, the player reads of the first.
                    boolean known = fights.entrySet().stream().anyMatch(other -> other.getKey().player().equals(fight.player())
                            && other.getValue().state() == State.HELPS && time < other.getValue().until());
                    one.setValue(new Answer(State.HELPS, time + REMEMBERED));
                    ServerPlayer player = server.getPlayerList().getPlayer(fight.player());
                    if (player != null) {
                        if (!known) {
                            player.displayClientMessage(Component.translatable("hearthvalley.care.defend", guard.getName()), true);
                        }
                        care.defended(guard, player);
                    }
                } else if (time >= answer.until()) {
                    one.setValue(new Answer(State.REFUSED, time + REMEMBERED));
                    takeBack(body, fight.enemy());
                }
            });
        }
    }

    /** The enemy goes to the end of the guard's list, as MineColonies does with one it finds it can't fight. */
    private static void takeBack(AbstractEntityCitizen body, UUID enemy) {
        if (body instanceof IThreatTableEntity threats) {
            LivingEntity first = threats.getThreatTable().getTargetMob();
            if (first != null && first.getUUID().equals(enemy)) {
                threats.getThreatTable().markInvalidTarget();
            }
        }
    }

    private static ICitizenData guard(Fight fight) {
        IColony colony = Citizens.colony(fight.colony());
        return colony != null && colony.getCitizenManager().getCivilian(fight.guard()) instanceof ICitizenData citizen ? citizen : null;
    }

    void clear() {
        fights.clear();
    }
}
