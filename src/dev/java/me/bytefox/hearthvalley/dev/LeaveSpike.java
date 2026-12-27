package me.bytefox.hearthvalley.dev;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import net.minecraft.server.MinecraftServer;

/**
 * Spike 005: a colonist refuses to work for a while, then leaves the colony for good, through MineColonies' own API.
 * Pause: {@code setPaused}, the same switch as the pause button in the colonist's window. Leaving:
 * {@code removeCivilian}. The scenario {@code leave-restart} then checks the colony after a restart.
 */
final class LeaveSpike {
    private static final int PAUSE_TICKS = 400;
    /** Who left, for the check after a restart: the same world, a new server. */
    private static final String LEFT = "hearthvalley.spike.left";

    private final MinecraftServer server;
    private final IColony colony;
    private ICitizenData worker;
    private int ticks;

    LeaveSpike(MinecraftServer server, IColony colony) {
        this.server = server;
        this.colony = colony;
    }

    void tick() {
        ticks++;
        if (ticks == 1) {
            worker = colony.getCitizenManager().getCitizens().stream()
                    .filter(c -> !c.isChild() && c.getJob() != null && c.getEntity().isPresent()).findFirst().orElse(null);
            if (worker == null) {
                LiveRuns.report("FAIL, no working colonist loaded");
                LiveRuns.done();
                return;
            }
            LiveRuns.report("{} (id {}), job {}, status {}, work at {}, home {}", worker.getName(), worker.getId(),
                    worker.getJob().getJobRegistryEntry().getKey().getPath(), worker.getJobStatus(), building(worker.getWorkBuilding()),
                    building(worker.getHomeBuilding()));
            worker.setPaused(true);
            LiveRuns.report("paused: {}", worker.isPaused());
        } else if (ticks == PAUSE_TICKS) {
            LiveRuns.report("after {} ticks paused: {}, status {}, at {}", PAUSE_TICKS, worker.isPaused(), worker.getJobStatus(),
                    worker.getEntity().map(e -> e.blockPosition().toShortString()).orElse("not loaded"));
            worker.setPaused(false);
            LiveRuns.report("unpaused: {}", !worker.isPaused());
        } else if (ticks == PAUSE_TICKS + 20) {
            leave();
        } else if (ticks == PAUSE_TICKS + 100) {
            boolean gone = colony.getCitizenManager().getCivilian(worker.getId()) == null;
            boolean body = worker.getEntity().map(e -> e.isAlive()).orElse(false);
            boolean assigned = assignedAnywhere(colony, worker.getId());
            LiveRuns.report("{}: in the colony {}, body in the world {}, still assigned to a building {}", worker.getName(),
                    !gone, body, assigned);
            LiveRuns.report(gone && !body && !assigned ? "PASS, the colonist left cleanly" : "FAIL, something of the colonist stayed");
            LiveRuns.done();
        }
    }

    private void leave() {
        var entity = worker.getEntity();
        colony.getCitizenManager().removeCivilian(worker);
        entity.ifPresent(e -> {
            if (e.isAlive()) {
                LiveRuns.report("the body was still there after removeCivilian, discarding it");
                e.discard();
            }
        });
        // The next server of the same world is another process: the id goes through a file next to the world.
        try {
            java.nio.file.Files.writeString(server.getServerDirectory().resolve(LEFT), worker.getId() + "|" + worker.getName());
        } catch (java.io.IOException e) {
            LiveRuns.report("couldn't note who left: {}", e.toString());
        }
        LiveRuns.report("{} left the colony", worker.getName());
    }

    static void afterRestart(IColony colony) {
        String left;
        try {
            left = java.nio.file.Files.readString(colony.getWorld().getServer().getServerDirectory().resolve(LEFT));
        } catch (java.io.IOException e) {
            LiveRuns.report("FAIL, no note of who left: run `leave` first");
            return;
        }
        int id = Integer.parseInt(left.substring(0, left.indexOf('|')));
        String name = left.substring(left.indexOf('|') + 1);
        boolean back = colony.getCitizenManager().getCivilian(id) != null
                && name.equals(colony.getCitizenManager().getCivilian(id).getName());
        boolean assigned = assignedAnywhere(colony, id);
        LiveRuns.report("after restart: {} colonists, {} back {}, assigned somewhere {}", colony.getCitizenManager().getCitizens().size(),
                name, back, assigned);
        LiveRuns.report(!back && !assigned ? "PASS, the colony loads without the colonist who left" : "FAIL, the colonist is back");
    }

    private static boolean assignedAnywhere(IColony colony, int id) {
        return colony.getServerBuildingManager().getBuildings().values().stream()
                .anyMatch(b -> b.getAllAssignedCitizen().stream().anyMatch(c -> c.getId() == id));
    }

    private static String building(com.minecolonies.api.colony.buildings.IBuilding building) {
        return building == null ? "-" : building.getBuildingType().getRegistryName().getPath() + " " + building.getPosition().toShortString();
    }
}
