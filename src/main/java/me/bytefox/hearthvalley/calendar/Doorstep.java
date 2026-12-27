package me.bytefox.hearthvalley.calendar;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.core.BlockPos;

/**
 * Where a present is hidden for a colonist: at their home; for the homeless at the town hall, and without one at the middle
 * of the colony.
 *
 * @param place what it is called, a lang key
 * @param at    the building's own block
 * @param low   the corners of the ground it takes
 */
record Doorstep(String place, BlockPos at, BlockPos low, BlockPos high) {
    static final String MIDDLE = "hearthvalley.box.middle";
    /** How far from it a box may stand, in blocks. */
    static final int NEAR = 8;

    static Doorstep of(ICitizenData citizen) {
        IColony colony = citizen.getColony();
        Doorstep home = of(citizen.getHomeBuilding());
        if (home == null) {
            home = of(colony.getServerBuildingManager().getTownHall());
        }
        return home != null ? home : new Doorstep(MIDDLE, colony.getCenter(), colony.getCenter(), colony.getCenter());
    }

    private static Doorstep of(IBuilding building) {
        if (building == null || building.getPosition() == null) {
            return null;
        }
        String place = building.getBuildingType() == null ? MIDDLE : building.getBuildingType().getTranslationKey();
        BlockPos at = building.getPosition();
        try {
            // MineColonies looks at the building's block when it doesn't know its corners yet.
            var corners = building.getCorners();
            if (corners != null) {
                return new Doorstep(place, at, BlockPos.min(corners.getA(), corners.getB()), BlockPos.max(corners.getA(), corners.getB()));
            }
        } catch (RuntimeException | LinkageError e) {
            HearthValley.LOGGER.debug("The corners of the building at {} can't be read: {}", at, e.toString());
        }
        return new Doorstep(place, at, at, at);
    }

    /** Whether the place is in the building or so near to it. */
    boolean near(BlockPos pos) {
        long x = off(pos.getX(), low.getX(), high.getX());
        long y = off(pos.getY(), low.getY(), high.getY());
        long z = off(pos.getZ(), low.getZ(), high.getZ());
        return x * x + y * y + z * z <= NEAR * NEAR;
    }

    private static long off(int at, int low, int high) {
        return at < low ? low - at : Math.max(0, at - high);
    }
}
