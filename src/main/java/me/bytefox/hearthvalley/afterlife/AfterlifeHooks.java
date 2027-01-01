package me.bytefox.hearthvalley.afterlife;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IVisitorData;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.data.DataVersions;
import me.bytefox.hearthvalley.events.Guarded;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Where the game tells {@link Afterlife} about deaths and time; MineColonies calls are kept from breaking the server. */
public final class AfterlifeHooks {
    private static final int SWEEP_TICKS = 100;

    private AfterlifeHooks() {
    }

    /** Someone of the colony; a guest at the tavern has data of the same kind but isn't one of them. */
    public static boolean colonist(ICitizenData data) {
        return data != null && !(data instanceof IVisitorData);
    }

    public static void register(IEventBus game, Afterlife afterlife) {
        Guarded death = new Guarded("Remembering the dead");
        Guarded sweep = new Guarded("Colonists back from the dead");
        game.addListener((ServerStartedEvent event) ->
                afterlife.attach(DataVersions.open(event.getServer(), AfterlifeData.factory(), AfterlifeData.NAME)));
        // One that another mod cancels too: MineColonies has taken the colonist out of the colony by then.
        game.addListener(EventPriority.NORMAL, true, LivingDeathEvent.class, event -> {
            if (event.getEntity() instanceof AbstractEntityCitizen citizen && !citizen.level().isClientSide()
                    && colonist(citizen.getCitizenData())) {
                death.run(() -> afterlife.died(citizen.getCitizenData(), citizen.level().getGameTime()));
            }
        });
        game.addListener((ServerTickEvent.Post event) -> {
            if (event.getServer().getTickCount() % SWEEP_TICKS != 0) {
                return;
            }
            long now = event.getServer().overworld().getGameTime();
            sweep.run(() -> {
                Colonies.all().forEach(colony -> afterlife.sweep(colony, now));
                afterlife.forgetGone(now);
            });
        });
    }
}
