package me.bytefox.hearthvalley.dev;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import com.minecolonies.api.blocks.ModBlocks;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.HiringMode;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.tileentities.AbstractTileEntityColonyBuilding;
import com.minecolonies.core.colony.buildings.modules.BuildingModules;
import com.minecolonies.core.colony.buildings.modules.GuardBuildingModule;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;

/** Server side of the tournament's check: the colony's guards are exactly those the client names, each in a guard tower of their own. */
final class GuardSetup {
    /** What the server understands: colonists' ids with the levels of their towers, {@code 3:5,4:1}. */
    static final String ASK = "[live run] guards ";
    private static final int FAR = 30;

    private GuardSetup() {
    }

    static void asked(ServerPlayer player, String words) {
        IColony colony = IColonyManager.getInstance().getColonyByPosFromWorld(player.level(), player.blockPosition());
        // Nobody is hired on their own meanwhile.
        colony.getServerBuildingManager().getBuildings().values().forEach(building -> building.getModulesByType(GuardBuildingModule.class)
                .forEach(module -> module.setHiringMode(HiringMode.MANUAL)));
        for (ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
            if (citizen.getJob() != null && citizen.getJob().isGuard()) {
                leave(citizen);
            }
        }
        List<String> asked = Arrays.stream(words.split(",")).filter(one -> !one.isBlank()).toList();
        for (int i = 0; i < asked.size(); i++) {
            String[] one = asked.get(i).split(":");
            ICitizenData citizen = colony.getCitizenManager().getCivilian(Integer.parseInt(one[0]));
            leave(citizen);
            IBuilding tower = tower(player, colony, i);
            tower.setBuildingLevel(Integer.parseInt(one[1]));
            if (!tower.getModule(BuildingModules.KNIGHT_TOWER_WORK).assignCitizen(citizen)) {
                LiveRuns.report("{} can't serve in the tower at {}", citizen.getName(), tower.getPosition());
            }
        }
        LiveRuns.report("the guards are {}", colony.getCitizenManager().getCitizens().stream().filter(one -> one.getJob() != null && one.getJob().isGuard())
                .map(one -> one.getName() + " in a tower of level " + (one.getWorkBuilding() == null ? "?" : one.getWorkBuilding().getBuildingLevel()))
                .collect(Collectors.joining(", ")));
    }

    private static void leave(ICitizenData citizen) {
        if (citizen.getWorkBuilding() != null) {
            citizen.getWorkBuilding().getModulesByType(WorkerBuildingModule.class).forEach(module -> module.removeCitizen(citizen));
        }
    }

    /** A tower out of the player's sight, the same one next time. */
    private static IBuilding tower(ServerPlayer player, IColony colony, int number) {
        BlockPos side = colony.getCenter().offset(FAR, 0, number * 3);
        IBuilding there = colony.getServerBuildingManager().getBuildings().values().stream()
                .filter(one -> one.getPosition().getX() == side.getX() && one.getPosition().getZ() == side.getZ()).findFirst().orElse(null);
        if (there != null) {
            return there;
        }
        BlockPos at = player.level().getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, side);
        player.level().setBlockAndUpdate(at, ModBlocks.blockHutGuardTower.defaultBlockState());
        return colony.getServerBuildingManager().addNewBuilding((AbstractTileEntityColonyBuilding) player.level().getBlockEntity(at), player.level());
    }
}
