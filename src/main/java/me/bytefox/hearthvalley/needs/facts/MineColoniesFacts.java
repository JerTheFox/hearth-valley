package me.bytefox.hearthvalley.needs.facts;

import java.util.ArrayList;
import java.util.List;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.modules.IAssignsJob;
import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.core.BlockPos;

/**
 * Reads a colony from MineColonies into {@link ColonyFacts}. A colonist or a building that can't be read (another
 * MineColonies version, a strange state) is left out with a warning. Server thread only.
 */
public final class MineColoniesFacts {
    private MineColoniesFacts() {
    }

    public static ColonyFacts read(IColony colony) {
        return new ColonyFacts(citizens(colony), huts(colony));
    }

    private static List<ColonyFacts.Citizen> citizens(IColony colony) {
        List<ColonyFacts.Citizen> citizens = new ArrayList<>();
        for (ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
            try {
                IBuilding work = citizen.getWorkBuilding();
                var open = work == null ? List.<com.minecolonies.api.colony.requestsystem.request.IRequest<?>>of()
                        : List.copyOf(work.getOpenRequests(citizen.getId()));
                List<String> requests = open.stream().map(request -> String.valueOf(request.getId().getIdentifier())).toList();
                List<String> items = open.stream().map(MineColoniesFacts::item).toList();
                citizens.add(new ColonyFacts.Citizen(citizen.getId(), citizen.getName(), citizen.isChild(), job(citizen),
                        citizen.getHomeBuilding() != null, citizen.getCitizenDiseaseHandler().isSick(), work == null ? null : pos(work.getPosition()),
                        requests, items));
            } catch (RuntimeException | LinkageError e) {
                HearthValley.LOGGER.warn("Needs: could not read colonist {} of {}", citizen.getId(), colony.getName(), e);
            }
        }
        return citizens;
    }

    /** The first item a request shows, "" for none. */
    private static String item(com.minecolonies.api.colony.requestsystem.request.IRequest<?> request) {
        try {
            return request.getDisplayStacks().stream().filter(stack -> !stack.isEmpty()).findFirst()
                    .map(stack -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()).orElse("");
        } catch (RuntimeException | LinkageError e) {
            return "";
        }
    }

    private static String job(ICitizenData citizen) {
        return citizen.getJob() == null ? "" : citizen.getJob().getJobRegistryEntry().getTranslationKey();
    }

    private static List<ColonyFacts.Hut> huts(IColony colony) {
        List<ColonyFacts.Hut> huts = new ArrayList<>();
        for (IBuilding building : colony.getServerBuildingManager().getBuildings().values()) {
            try {
                huts.add(new ColonyFacts.Hut(pos(building.getPosition()), building.getBuildingType().getRegistryName().toString(),
                        building.getBuildingType().getTranslationKey(), building.getBuildingLevel(), workers(building)));
            } catch (RuntimeException | LinkageError e) {
                HearthValley.LOGGER.warn("Needs: could not read the building at {} of {}", building.getPosition(), colony.getName(), e);
            }
        }
        return huts;
    }

    /** Who works there; nobody if MineColonies' own classes, which aren't its API, can't say. */
    static List<Integer> workers(IBuilding building) {
        List<Integer> workers = new ArrayList<>();
        try {
            if (building instanceof com.minecolonies.core.colony.buildings.AbstractBuilding modules) {
                for (var module : modules.getModules()) {
                    if (module instanceof IAssignsJob jobs) {
                        jobs.getAssignedCitizen().forEach(worker -> workers.add(worker.getId()));
                    }
                }
            }
        } catch (RuntimeException | LinkageError e) {
            HearthValley.LOGGER.warn("Needs: could not tell who works at {}", building.getPosition(), e);
        }
        return workers;
    }

    private static ColonyFacts.Pos pos(BlockPos pos) {
        return new ColonyFacts.Pos(pos.getX(), pos.getY(), pos.getZ());
    }
}
