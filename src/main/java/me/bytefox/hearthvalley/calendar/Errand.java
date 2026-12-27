package me.bytefox.hearthvalley.calendar;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.colony.Citizens;
import net.minecraft.core.BlockPos;

/** A holiday has a colonist leave all else for a moment, and may lead them somewhere first. */
public interface Errand {
    /** How long they walk before they give up, in ticks. */
    int WALK = 60 * 20;
    /** Under this a colonist is hungry, as in the talk menu. */
    double HUNGRY = 6;

    /** Whether the colonist sleeps, lies ill, fights or runs from an enemy. */
    boolean busy(ICitizenData citizen);

    /** Whether the colonist eats or looks for food: the way is long, and hunger comes first. */
    boolean eating(ICitizenData citizen);

    /** Whether the sun is up over the colony and no raid is on. */
    boolean calm(IColony colony);

    /** Whether the colonist can set out now, or go on. */
    default boolean able(ICitizenData citizen) {
        return Citizens.fit(citizen) && Citizens.here(citizen) && !citizen.isAsleep() && citizen.getSaturation() >= HUNGRY && !busy(citizen) && !eating(citizen);
    }

    /** Sends the colonist on toward the place; true once they are by it. To be called again every second. */
    boolean walk(ICitizenData citizen, BlockPos at);

    /** The same toward a gift box, up to where they can reach into it: beside it and with nothing between. */
    boolean approach(ICitizenData citizen, BlockPos box);

    /**
     * Whether the colonist leaves all else, as long as they are on their way or by the place they came for: whatever they are at, their
     * work first of all, would lead them off again. An enemy's blow still sends them running.
     */
    void hold(ICitizenData citizen, boolean held);

    /** Whether they are on one now. */
    boolean held(ICitizenData citizen);
}
