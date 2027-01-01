package me.bytefox.hearthvalley.chronicle;

import java.util.OptionalInt;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.colonyEvents.IColonyRaidEvent;
import com.minecolonies.api.entity.mobs.AbstractEntityMinecoloniesRaider;
import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.world.damagesource.DamageSource;

/** Whether a colonist fell in a raid: only at the hand of a raider who came for their own colony. */
public final class Raids {
    private Raids() {
    }

    /** MineColonies' number of the raid; empty if it can't be proved that there was one. */
    public static OptionalInt of(ICitizenData citizen, DamageSource source) {
        if (!(source.getEntity() instanceof AbstractEntityMinecoloniesRaider raider)) {
            return OptionalInt.empty();
        }
        IColony colony = citizen.getColony();
        return raider.getColony() != null && ColonyKey.of(raider.getColony()).equals(ColonyKey.of(colony))
                && colony.getEventManager().getEventByID(raider.getEventID()) instanceof IColonyRaidEvent
                ? OptionalInt.of(raider.getEventID()) : OptionalInt.empty();
    }
}
