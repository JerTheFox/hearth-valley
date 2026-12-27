package me.bytefox.hearthvalley.care;

import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import me.bytefox.hearthvalley.events.Guarded;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Where {@link Care} and {@link Defence} meet the game: what hurts players, and the check every second. */
public final class CareHooks {
    private CareHooks() {
    }

    public static void register(IEventBus bus, Care care) {
        Guarded tick = new Guarded("Care");
        Defence defence = new Defence(care);
        bus.addListener((ServerTickEvent.Post event) -> {
            tick.run(() -> care.tick(event.getServer()));
            defence.tick(event.getServer());
        });
        bus.addListener((ServerStoppedEvent event) -> defence.clear());
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> care.forget(event.getEntity().getUUID()));
        bus.addListener((PlayerEvent.PlayerRespawnEvent event) -> {
            // Coming back from the End is a respawn too, but the player didn't die.
            if (!event.isEndConquered()) {
                care.forget(event.getEntity().getUUID());
            }
        });
        bus.addListener((LivingDamageEvent.Post event) -> {
            if (!(event.getEntity() instanceof ServerPlayer player)) {
                return;
            }
            care.hurt(player, blow(event.getSource()), event.getNewDamage());
            // Players and colonists are left alone: a guard turning on them would start more trouble than it ends.
            if (event.getSource().getEntity() instanceof LivingEntity attacker && !(attacker instanceof Player)
                    && !(attacker instanceof AbstractEntityCitizen)) {
                defence.hurt(player, attacker);
            }
        });
    }

    /** Monsters, MineColonies' raiders among them; an arrow or a blast is whoever is behind it. */
    private static Care.Blow blow(DamageSource source) {
        if (source.is(Tags.DamageTypes.IS_POISON) || source.is(DamageTypes.WITHER) || source.is(DamageTypes.STARVE)) {
            return Care.Blow.LINGERING;
        }
        return source.getEntity() instanceof Enemy ? Care.Blow.MONSTER : Care.Blow.OTHER;
    }
}
