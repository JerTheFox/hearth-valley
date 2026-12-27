package me.bytefox.hearthvalley.dev;

import java.util.ArrayList;
import java.util.List;

import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.IColonyView;
import com.minecolonies.api.colony.buildings.views.IBuildingView;
import net.minecraft.client.Minecraft;

/**
 * Spike 002, client side: MineColonies' own building windows opened by the mod, first next to the buildings, then
 * from 3000 blocks away, where their chunks are not loaded. Screenshots {@code live-windows-near|far-<building>.png}.
 */
final class WindowsSpike {
    private static final List<String> WANTED = List.of("townhall", "university", "builder", "farmer", "warehouse", "guardtower", "cook");
    private static final int STEP = 60;
    private static final int TRAVEL = 300;

    private final int colonyId;
    private final List<String> targets = new ArrayList<>();
    private final List<String> opened = new ArrayList<>();
    private final List<String> failed = new ArrayList<>();
    private boolean prepared;
    private int ticks;
    private boolean far;

    WindowsSpike(int colonyId) {
        this.colonyId = colonyId;
    }

    /** One client tick; true when the scenario is over. */
    boolean tick(Minecraft minecraft) {
        ticks++;
        IColonyView view = IColonyManager.getInstance().getColonyView(colonyId, minecraft.level.dimension());
        if (!prepared) {
            // The first building opens on tick 1, so the ticks count from after this.
            prepared = true;
            ticks = 0;
            if (view == null) {
                LiveRunsClient.report("FAIL, no view of colony {} on the client", colonyId);
                return true;
            }
            view.getClientBuildingManager().getBuildings().values().forEach(b -> LiveRunsClient.report("building {} level {} at {}",
                    path(b), b.getBuildingLevel(), b.getPosition().toShortString()));
            WANTED.forEach(w -> view.getClientBuildingManager().getBuildings().values().stream()
                    .filter(b -> path(b).equals(w)).findFirst().ifPresent(b -> targets.add(w)));
            LiveRunsClient.report("will open {}", targets);
            return false;
        }
        int start = far ? TRAVEL + STEP : 0;
        int index = (ticks - start) / STEP;
        int phase = (ticks - start) % STEP;
        if (!far && index >= targets.size()) {
            if (index == targets.size() && phase == 0) {
                minecraft.player.connection.sendCommand("tp @s ~3000 ~ ~");
                LiveRunsClient.report("near: opened {}, failed {}; going 3000 blocks east", opened, failed);
            } else if (ticks >= targets.size() * STEP + TRAVEL) {
                far = true;
                ticks = TRAVEL + STEP;
                LiveRunsClient.report("far: the colony view is {}", view == null ? "gone" : "still here");
                if (view == null) {
                    return finish(false);
                }
            }
            return false;
        }
        if (far && index >= targets.size()) {
            return finish(true);
        }
        if (view == null) {
            LiveRunsClient.report("FAIL, the colony view went away");
            return true;
        }
        String target = targets.get(index);
        IBuildingView building = view.getClientBuildingManager().getBuildings().values().stream()
                .filter(b -> path(b).equals(target)).findFirst().orElse(null);
        if (phase == 1) {
            try {
                building.openGui(false);
            } catch (RuntimeException e) {
                failed.add((far ? "far " : "") + target + ": " + e);
            }
        } else if (phase == 40) {
            String screen = minecraft.screen == null ? "none" : minecraft.screen.getClass().getSimpleName();
            LiveRunsClient.report("{} {}: screen {}", far ? "far" : "near", target, screen);
            LiveRunsClient.shot(minecraft, "live-windows-" + (far ? "far-" : "near-") + target);
            (minecraft.screen == null ? failed : opened).add((far ? "far " : "") + target);
            minecraft.setScreen(null);
        }
        return false;
    }

    private boolean finish(boolean viewKept) {
        LiveRunsClient.report("opened {}, failed {}", opened, failed);
        LiveRunsClient.report(viewKept && failed.isEmpty() ? "PASS, every window opens near and far"
                : "FAIL, see the lines above: not every window opens");
        return true;
    }

    private static String path(IBuildingView building) {
        return building.getBuildingType().getRegistryName().getPath();
    }
}
