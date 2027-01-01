package me.bytefox.hearthvalley.dev;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.calendar.ColonyCalendar;
import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;

/**
 * {@code old-village-past}, played on the published 0.6.1 ({@code --public=<jar with /hvdebug>}), so nothing here knows the chronicle:
 * a year and a half go by in a real colony, with newcomers, a child who grows up, deaths, one brought back, and holidays. What
 * happened is kept beside the world's data, which then becomes {@code run/saves/TEST} for {@link OldVillageCheck}.
 */
@EventBusSubscriber(modid = HearthValley.MODID)
final class OldVillagePast {
    static final String PAST = "hearthvalley-live-past.txt";
    private static final int DAY = 10;
    private static final int LAST = 130;

    private final ServerPlayer player;
    private final IColony colony;
    private final ColonyCalendar calendar = HearthValley.running().parts().feasts.calendar;
    private final List<String> truth = new ArrayList<>();
    private int ticks;
    /** The dead one's data waits under their number for some seconds, and a day here is shorter than that. */
    private int rest;
    private ICitizenData child;
    private ICitizenData doomed;
    private CompoundTag body;

    private OldVillagePast(ServerPlayer player, IColony colony) {
        this.player = player;
        this.colony = colony;
    }

    static Runnable start(ServerPlayer player, IColony colony) {
        return new OldVillagePast(player, colony)::tick;
    }

    static Path file(MinecraftServer server, String name) {
        return server.getWorldPath(LevelResource.ROOT).resolve(name);
    }

    /** {@code old-village-lost}: the server fell before the chronicle was saved; {@code old-village-new}: the mod was never here. */
    @SubscribeEvent
    public static void before(ServerAboutToStartEvent event) throws IOException {
        String gone = switch (LiveRuns.run()) {
            case "old-village-lost" -> "hearthvalley_chronicle.dat";
            case "old-village-new" -> "hearthvalley_";
            default -> null;
        };
        if (gone == null) {
            return;
        }
        try (Stream<Path> files = Files.list(file(event.getServer(), "data"))) {
            for (Path one : files.filter(path -> path.getFileName().toString().startsWith(gone)).toList()) {
                Files.delete(one);
                LiveRuns.report("{} is gone", one.getFileName());
            }
        }
        if (LiveRuns.run().equals("old-village-new")) {
            Files.deleteIfExists(file(event.getServer(), PAST));
        }
    }

    private void tick() {
        if (rest > 0) {
            rest--;
            return;
        }
        if (++ticks % DAY != 0) {
            return;
        }
        int today = calendar.date(ColonyKey.of(colony)).orElseThrow().day();
        if (ticks / DAY % 2 == 0) {
            happens(today);
        } else if (today < LAST) {
            calendar.next(colony);
        } else {
            end();
        }
    }

    private void happens(int today) {
        switch (today) {
            case 1 -> colony.getCitizenManager().getCitizens().forEach(one -> truth.add("there " + one.getName()));
            case 3 -> doomed = comes(today);
            case 5 -> {
                child = colony.getCitizenManager().spawnOrCreateCitizen(null, colony.getWorld(), player.blockPosition());
                child.setIsChild(true);
            }
            case 12 -> {
                command("hvdebug grow " + child.getId());
                truth.add("grew " + today + " " + child.getName());
            }
            case 24, 43 -> {
                if (today == 43) {
                    GuardSetup.asked(player, child.getId() + ":3");
                }
                command("hvdebug festival evening");
            }
            case 30 -> {
                int number = doomed.getId();
                dies(doomed, today);
                truth.add("died " + today + " " + doomed.getName());
                ICitizenData next = comes(today);
                rest = 200;
                LiveRuns.report("{} has the number of {}: {}", next.getName(), doomed.getName(), next.getId() == number);
            }
            case 50 -> dies(child, today);
            case 52 -> {
                colony.getCitizenManager().resurrectCivilianData(body, true, colony.getWorld(), player.blockPosition());
                truth.add("lives " + child.getName());
            }
            case 101 -> comes(today);
            default -> {
            }
        }
    }

    private ICitizenData comes(int today) {
        ICitizenData one = colony.getCitizenManager().spawnOrCreateCitizen(null, colony.getWorld(), player.blockPosition());
        one.setIsChild(false);
        truth.add("came " + today + " " + one.getName());
        return one;
    }

    private void dies(ICitizenData one, int today) {
        body = (CompoundTag) one.serializeNBT(player.registryAccess());
        var dying = one.getEntity().orElseThrow();
        dying.die(dying.damageSources().genericKill());
        LiveRuns.report("{} dies on day {}", one.getName(), today);
    }

    private void end() {
        HearthValley.running().parts().feasts.pages.page(colony, player.getUUID()).past()
                .forEach(one -> truth.add("page " + one.year() + " " + one.holiday() + " " + one.event() + " " + String.join("|", one.names())));
        truth.forEach(one -> LiveRuns.report("{}", one));
        try {
            Files.write(file(player.getServer(), PAST), truth);
            LiveRuns.report("PASS, {} things to find again", truth.size());
        } catch (IOException e) {
            LiveRuns.report("FAIL, {}", e);
        }
        LiveRuns.ongoing = null;
    }

    private void command(String command) {
        player.getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(), command);
    }
}
