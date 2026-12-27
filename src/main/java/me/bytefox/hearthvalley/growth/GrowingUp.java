package me.bytefox.hearthvalley.growth;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.afterlife.Afterlife;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.ColonistGrewUp;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.Guarded;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.feed.Feed;
import me.bytefox.hearthvalley.friendship.FriendshipService;

/**
 * Children growing up. MineColonies grows a child up in place, so it is the same colonist: the friendship, tastes and all
 * stay, and the voice turns from a child's to their character's by itself. This notices the moment (every few seconds,
 * what was a child before the server started isn't news), tells the village, and lets a mayor they were friends with as
 * a child be remembered the first time they talk in the next days. Server thread only.
 */
public final class GrowingUp {
    /** How often the colonies are looked at, in server ticks: five seconds. */
    static final int CHECK_TICKS = 100;
    /** Game days after growing up in which they still greet an old friend from their childhood. */
    public static final int REMEMBER_DAYS = 7;
    /** Rapport from which a mayor was their friend. */
    static final int FRIEND = 20;

    private final FriendshipService friendship;
    private final Feed feed;
    private final ModEvents events;
    private final LongSupplier today;
    /** Whether each colonist was a child at the last look, by {@code colony:citizen:name}; not saved. */
    private final Map<String, Boolean> child = new HashMap<>();
    private final Guarded guarded = new Guarded("Growing up");
    private GrowthData data = new GrowthData();

    public GrowingUp(FriendshipService friendship, Feed feed, ModEvents events, Afterlife afterlife, LongSupplier today) {
        this.friendship = friendship;
        this.feed = feed;
        this.events = events;
        this.today = today;
        events.on(CitizenCameBack.class, back -> data.move(back.before(), back.after()));
        afterlife.onForget(gone -> data.removeIf(gone));
        afterlife.onPark((from, to) -> data.removeIf(from::equals));
    }

    public void attach(GrowthData data) {
        this.data = data;
    }

    public void tick(net.minecraft.server.MinecraftServer server) {
        if (server.getTickCount() % CHECK_TICKS != 0) {
            return;
        }
        for (IColony colony : Colonies.all()) {
            guarded.run(() -> check(colony));
        }
    }

    /** One look at the colony's children. */
    public void check(IColony colony) {
        for (ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
            boolean now = citizen.isChild();
            // By name too: MineColonies gives a dead child's id to the next newcomer, who didn't grow up.
            Boolean before = child.put(Citizens.named(citizen), now);
            if (Boolean.TRUE.equals(before) && !now) {
                grew(citizen);
            }
        }
    }

    private void grew(ICitizenData citizen) {
        data.grew(Citizens.key(citizen), today.getAsLong());
        feed.add(ColonyKey.of(citizen.getColony()), "grown_up", List.of(citizen), List.of());
        events.post(new ColonistGrewUp(citizen));
    }

    /**
     * Whether the colonist, grown up lately, remembers this mayor as their friend from their childhood: true the first
     * time only.
     */
    public boolean remembers(ICitizenData citizen, UUID player) {
        String key = Citizens.key(citizen);
        Long day = data.grownOn(key);
        return day != null && today.getAsLong() - day < REMEMBER_DAYS && friendship.rapport(citizen, player) >= FRIEND
                && data.greet(key, player.toString());
    }

    /** The server stopped: next time, who is grown already isn't news. */
    public void clear() {
        child.clear();
    }
}
