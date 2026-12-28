package me.bytefox.hearthvalley.book;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.api.event.MayorBookHandedOver;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.voice.Speech;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * A colonist walks up to a player new to the colony (its founder, or someone who just joined it) and hands them the
 * mayor's book, once per player. If they can't reach the player in time, they hand it over anyway. Server thread only.
 */
public final class Handover {
    /** How often players are looked at, in server ticks. */
    private static final int CHECK = 20;
    /** How far a colonist sets out from, in blocks, and how near they hand it over. */
    private static final double SEEK = 24;
    private static final double REACH = 3;
    /** How long a colonist walks before handing it over from where they are: thirty seconds. */
    public static final int WALK_TICKS = 30 * 20;
    private static final double SPEED = 0.6;

    private record Walk(ColonyKey colony, int citizenId, long since) {
    }

    private final Speech speech;
    private final java.util.function.BiConsumer<ServerPlayer, IColony> give;
    private final ModEvents events;
    /** The line on how to talk to people. */
    public static final String TALK = "hearthvalley.book.talk";
    private final Map<UUID, Walk> walking = new HashMap<>();
    private HandoverData data = new HandoverData();

    /** @param give puts the colony's book into the player's hands */
    public Handover(Speech speech, java.util.function.BiConsumer<ServerPlayer, IColony> give, ModEvents events) {
        this.speech = speech;
        this.give = give;
        this.events = events;
        events.on(me.bytefox.hearthvalley.api.event.ColonyDeleted.class, deleted -> data.forgetColony(deleted.colony()));
    }

    public void attach(HandoverData data) {
        this.data = data;
        walking.clear();
    }

    /** Whether a colonist ever handed the player a book. */
    public boolean handed(UUID player) {
        return data.given(player);
    }

    /** The player gets the book handed over again, as if they were new. */
    public void forget(UUID player) {
        data.forget(player);
        walking.remove(player);
    }

    /** The player is back: if they left before the colonist's words, they are told what the book is now. */
    public void welcome(ServerPlayer player) {
        data.untold(player.getUUID()).forEach(colony -> tell(player, colony));
    }

    /** What the thing in the player's hands is, and how to talk to people, once. */
    private void tell(ServerPlayer player, ColonyKey colony) {
        data.told(player.getUUID(), colony).ifPresent(giver -> {
            player.sendSystemMessage(Component.translatable("hearthvalley.book.given", giver));
            player.sendSystemMessage(talk());
        });
    }

    /** How to talk to people, with the usual click: the player's game puts in the one from their settings. */
    public static Component talk() {
        return Component.translatable(TALK, Component.translatable("hearthvalley.help.click.shift"));
    }

    /** Every server tick. */
    public void tick(MinecraftServer server) {
        long now = server.getTickCount();
        if (now % CHECK != 0) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            UUID id = player.getUUID();
            IColony colony = Colonies.at(player);
            if (colony == null || Colonies.role(player, colony) == Colonies.Role.OTHER || data.given(id, ColonyKey.of(colony))) {
                continue;
            }
            Walk walk = walking.get(id);
            ICitizenData citizen = walk == null || !walk.colony().equals(ColonyKey.of(colony)) ? null
                    : colony.getCitizenManager().getCivilian(walk.citizenId());
            if (citizen == null || citizen.getEntity().isEmpty()) {
                Optional<ICitizenData> nearest = nearest(colony, player);
                if (nearest.isEmpty()) {
                    continue;
                }
                citizen = nearest.get();
                walk = new Walk(ColonyKey.of(colony), citizen.getId(), now);
                walking.put(id, walk);
            }
            var body = citizen.getEntity().get();
            if (body.distanceTo(player) <= REACH || now - walk.since() >= WALK_TICKS) {
                body.getNavigation().stop();
                give.accept(player, colony);
                ColonyKey key = ColonyKey.of(colony);
                data.give(id, key, citizen.getName());
                walking.remove(id);
                // After the colonist's own words; who has left by then is told when they are back.
                speech.sayThen(citizen, id, () -> Optional.ofNullable(server.getPlayerList().getPlayer(id))
                        .ifPresent(online -> tell(online, key)), "book.give");
                events.post(new MayorBookHandedOver(citizen, id));
            } else {
                body.getNavigation().moveTo(player, SPEED);
            }
        }
    }

    /** The nearest colonist up and about, not a child, to set out with the book. */
    private static Optional<ICitizenData> nearest(IColony colony, ServerPlayer player) {
        ICitizenData best = null;
        double bestDistance = SEEK;
        for (ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
            var body = citizen.getEntity();
            if (citizen.isChild() || body.isEmpty() || !body.get().isAlive() || body.get().isSleeping()) {
                continue;
            }
            double distance = body.get().distanceTo(player);
            if (distance <= bestDistance) {
                best = citizen;
                bestDistance = distance;
            }
        }
        return Optional.ofNullable(best);
    }
}
