package me.bytefox.hearthvalley.friendship;

import java.util.LinkedHashMap;
import java.util.Map;

import me.bytefox.hearthvalley.colony.GameDays;
import me.bytefox.hearthvalley.colony.GameDaysData;
import me.bytefox.hearthvalley.data.DataVersions;
import me.bytefox.hearthvalley.events.Guarded;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Where the game gives {@link FriendshipService} its saved data and new days. */
public final class FriendshipHooks {
    private static final int CHECK_TICKS = 100;

    private FriendshipHooks() {
    }

    /** The world's day number: its day time in whole days, which an operator may set back. */
    static long worldDay(net.minecraft.server.MinecraftServer server) {
        return server.overworld().getDayTime() / 24000;
    }

    /**
     * Friendships and the mod's day count load with the world; who is online is noted as present for the day; a new day
     * for the mod cools friendships a step, and {@code alsoNewDay} runs then too (the feed forgets what is old), before
     * the new day's presence starts afresh. Each part runs whatever becomes of the others.
     */
    public static void register(IEventBus game, FriendshipService friendship, GameDays days, Presence presence, Map<String, Runnable> alsoNewDay) {
        Map<Guarded, Runnable> newDay = new LinkedHashMap<>();
        newDay.put(new Guarded("Friendship's new day"), friendship::newDay);
        alsoNewDay.forEach((part, run) -> newDay.put(new Guarded(part), run));
        game.addListener((ServerStartedEvent event) -> {
            days.attach(DataVersions.open(event.getServer(), GameDaysData.factory(), GameDaysData.NAME));
            days.begin(worldDay(event.getServer()));
            friendship.attach(DataVersions.open(event.getServer(), FriendshipData.factory(), FriendshipData.NAME));
        });
        game.addListener((ServerTickEvent.Post event) -> {
            if (event.getServer().getTickCount() % CHECK_TICKS != 0) {
                return;
            }
            event.getServer().getPlayerList().getPlayers().forEach(player -> presence.seen(player.getUUID()));
            if (days.observe(worldDay(event.getServer()))) {
                newDay.forEach(Guarded::run);
                presence.newDay(days.today());
            }
        });
    }
}
