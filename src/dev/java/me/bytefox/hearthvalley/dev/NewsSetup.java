package me.bytefox.hearthvalley.dev;

import java.util.List;

import com.minecolonies.api.IMinecoloniesAPI;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.colonyEvents.EventStatus;
import com.minecolonies.api.colony.colonyEvents.IColonyRaidEvent;
import com.minecolonies.api.entity.mobs.AbstractEntityMinecoloniesMonster;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenAddedModEvent;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenAddedModEvent.CitizenAddedSource;
import com.minecolonies.core.colony.eventhooks.buildingEvents.BuildingBuiltEvent;
import com.minecolonies.core.colony.eventhooks.buildingEvents.BuildingUpgradedEvent;
import com.minecolonies.core.colony.eventhooks.citizenEvents.CitizenBornEvent;
import com.minecolonies.core.colony.eventhooks.citizenEvents.CitizenDiedEvent;
import com.minecolonies.core.colony.events.raid.barbarianEvent.BarbarianRaidEvent;
import com.minecolonies.core.colony.events.raid.barbarianEvent.Horde;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.api.event.FeedEntryAdded;
import me.bytefox.hearthvalley.api.event.MayorBookHandedOver;
import me.bytefox.hearthvalley.events.ModEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Something for the village's news, server side: two colonists come as if hired at the tavern and die, a child is born, a
 * road, two buildings and an upgrade are finished. Raiders cross the colony on their way to a neighbor, then two raids
 * come for it, and last its log is read from a backup. The deaths, the raids and the reading are MineColonies' own
 * doing, the rest is written into its log and posted on its bus the way it does it itself.
 */
final class NewsSetup {
    /** What the client waits for. */
    static final String TOLD = "[live run] the news are told";
    /** The client asks that the words with the next book are never said, as if the server stopped before them. */
    static final String LEAVE = "[live run] leave before the words";
    /** How many die on the server's first tick after the restart. */
    static final int LOST = 30;
    private static final int STEP = 120;

    private final ServerPlayer player;
    private final IColony colony;
    private int ticks;
    /** Raids so far, and the ticks of the last step. */
    private int raids;
    private int since;
    private Stage stage = Stage.CROSSING;

    private enum Stage { CROSSING, CALM, RAID, READ, TOLD }

    private NewsSetup(ServerPlayer player, IColony colony) {
        this.player = player;
        this.colony = colony;
    }

    static void leave(ServerPlayer player) {
        LiveRuns.placeColonist(player, IColonyManager.getInstance().getColonyByPosFromWorld(player.level(), player.blockPosition()));
        ModEvents.BUS.on(MayorBookHandedOver.class, handed -> {
            LiveRuns.report("the book is handed over, the words are lost");
            HearthValley.running().parts().voices.pacer.clear();
        });
    }

    /** Whatever comes into the news from the server's start on. */
    static void listen() {
        ModEvents.BUS.on(FeedEntryAdded.class, added -> LiveRuns.report("into the news: {} {}", added.entry().kind(), added.entry().names()));
    }

    /** On the server's first tick, seconds before the mod's first look: many die, and raiders pass through. */
    static void atOnce() {
        IColony colony = IColonyManager.getInstance().getAllColonies().getFirst();
        for (int i = 1; i <= LOST; i++) {
            colony.getEventDescriptionManager().addEventDescription(new CitizenDiedEvent(colony.getCenter(), "Lost " + i, "the first second"));
        }
        colony.getRaiderManager().setPassThroughRaid();
        LiveRuns.report("the first tick: {} died", LOST);
    }

    static Runnable start(ServerPlayer player, IColony colony) {
        player.getInventory().setItem(player.getInventory().selected, new ItemStack(me.bytefox.hearthvalley.book.MayorBookItem.BOOK.get()));
        LiveRuns.placeColonist(player, colony);
        return new NewsSetup(player, colony)::tick;
    }

    private void tick() {
        ticks++;
        if (ticks == STEP) {
            List<ICitizenData> guests = List.of(comes(CitizenAddedSource.HIRED), comes(CitizenAddedSource.HIRED));
            ICitizenData child = comes(CitizenAddedSource.BORN);
            var log = colony.getEventDescriptionManager();
            log.addEventDescription(new CitizenBornEvent(player.blockPosition(), child.getName()));
            List<IBuilding> buildings = List.copyOf(colony.getServerBuildingManager().getBuildings().values());
            for (IBuilding building : buildings.subList(0, 2)) {
                log.addEventDescription(new BuildingBuiltEvent(building.getPosition(), building.getBuildingDisplayName()));
            }
            log.addEventDescription(new BuildingBuiltEvent(player.blockPosition(), "Road"));
            IBuilding upgraded = buildings.get(2);
            log.addEventDescription(new BuildingUpgradedEvent(upgraded.getPosition(), upgraded.getBuildingDisplayName(), 3));
            guests.forEach(guest -> guest.getEntity().ifPresent(body -> body.die(body.damageSources().genericKill())));
            LiveRuns.report("came and died: {}", guests.stream().map(ICitizenData::getName).toList());
            colony.getRaiderManager().setPassThroughRaid();
        }
        if (raids > 0) {
            // The raiders only stand there: they would kill whom the next scenes need.
            player.serverLevel().getAllEntities().forEach(entity -> {
                if (entity instanceof AbstractEntityMinecoloniesMonster raider) {
                    raider.setNoAi(true);
                }
            });
        }
        // Each step lasts longer than the mod's look at the colony, every five seconds.
        if (ticks <= STEP || ++since < STEP) {
            return;
        }
        switch (stage) {
            case CROSSING -> {
                if (!colony.getRaiderManager().isRaided()) {
                    next(Stage.CALM);
                }
            }
            case CALM -> {
                if (raids == 2) {
                    // Of a backup only the log: after a whole one the colonists have no bodies, and the scenes need them.
                    var log = colony.getEventDescriptionManager();
                    int before = log.getEventDescriptions().size();
                    log.deserializeNBT(player.registryAccess(), log.serializeNBT(player.registryAccess()));
                    LiveRuns.report("the log is read from a backup: {} entries were {}", log.getEventDescriptions().size(), before);
                    next(Stage.READ);
                    return;
                }
                raids++;
                BarbarianRaidEvent raid = new BarbarianRaidEvent(colony);
                raid.setSpawnPoint(colony.getCenter());
                raid.setHorde(new Horde(1));
                raid.setStatus(EventStatus.PROGRESSING);
                colony.getEventManager().addEvent(raid);
                LiveRuns.report("raid {}: {}", raids, colony.getRaiderManager().isRaided());
                next(Stage.RAID);
            }
            case RAID -> {
                colony.getEventManager().getEvents().values().stream().filter(event -> event instanceof IColonyRaidEvent)
                        .forEach(event -> event.setStatus(EventStatus.CANCELED));
                next(Stage.CALM);
            }
            case READ -> {
                next(Stage.TOLD);
                player.sendSystemMessage(Component.literal(TOLD));
                LiveRuns.done();
            }
            case TOLD -> { }
        }
    }

    private void next(Stage to) {
        stage = to;
        since = 0;
    }

    private ICitizenData comes(CitizenAddedSource source) {
        ICitizenData citizen = colony.getCitizenManager().spawnOrCreateCivilian(null, colony.getWorld(), List.of(player.blockPosition()), true);
        IMinecoloniesAPI.getInstance().getEventBus().post(new CitizenAddedModEvent(citizen, source));
        return citizen;
    }
}
