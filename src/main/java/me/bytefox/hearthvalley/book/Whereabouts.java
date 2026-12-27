package me.bytefox.hearthvalley.book;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

/**
 * Where the colonists are now, seen from the player: the building they are in, how far and which way. Only of those in the
 * world at the moment; nothing is loaded to find anyone. Server thread only.
 */
public final class Whereabouts {
    private Whereabouts() {
    }

    /** A building, the ground it takes and what it is called. */
    private record Ground(IBuilding building, String name, long area) {
    }

    /** Finds the colony's people for the player; null for one who isn't in the world now. */
    public static Function<ICitizenData, MayorBook.Place> of(IColony colony, ServerPlayer player) {
        List<Ground> grounds = grounds(colony);
        return citizen -> {
            try {
                var body = citizen.getEntity().filter(entity -> entity.isAlive() && !entity.isRemoved()).orElse(null);
                if (body == null) {
                    return null;
                }
                BlockPos at = body.blockPosition();
                String building = grounds.stream().filter(ground -> ground.building.isInBuilding(at)).findFirst().map(Ground::name).orElse("");
                if (body.level() != player.level()) {
                    return building.isEmpty() ? null : new MayorBook.Place(building, -1, 0);
                }
                double east = body.getX() - player.getX();
                double south = body.getZ() - player.getZ();
                return new MayorBook.Place(building, (int) Math.round(Math.hypot(east, south)), direction(east, south));
            } catch (RuntimeException | LinkageError e) {
                HearthValley.LOGGER.debug("Where {} is can't be told: {}", citizen.getId(), e.toString());
                return null;
            }
        };
    }

    /** The buildings whose own chunk is loaded, the smallest first: a stall in a yard before the yard. */
    private static List<Ground> grounds(IColony colony) {
        List<Ground> grounds = new ArrayList<>();
        try {
            for (IBuilding building : colony.getServerBuildingManager().getBuildings().values()) {
                // MineColonies looks at the building's block when it doesn't know its corners yet.
                if (building.isBuilt() && colony.getWorld().isLoaded(building.getPosition())) {
                    var corners = building.getCorners();
                    BlockPos size = corners.getB().subtract(corners.getA());
                    grounds.add(new Ground(building, building.getBuildingType().getTranslationKey(),
                            (Math.abs(size.getX()) + 1L) * (Math.abs(size.getZ()) + 1L)));
                }
            }
        } catch (RuntimeException | LinkageError e) {
            HearthValley.LOGGER.debug("The buildings of {} can't be read: {}", colony.getName(), e.toString());
        }
        grounds.sort(Comparator.comparingLong(Ground::area));
        return grounds;
    }

    /** Which of the eight ways it is, clockwise from north: 0 north, 1 northeast … 7 northwest. */
    public static int direction(double east, double south) {
        return Math.floorMod(Math.round(Math.atan2(east, -south) / (Math.PI / 4)), 8);
    }
}
