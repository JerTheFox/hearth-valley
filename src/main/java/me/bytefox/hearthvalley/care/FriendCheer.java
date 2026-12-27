package me.bytefox.hearthvalley.care;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.api.event.TalkedToday;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.Guarded;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.voice.Speech;
import net.minecraft.server.level.ServerPlayer;

/**
 * A close friend now and then lifts the player's strength just because, with an effect by their job: after their first
 * talk of the day, once the menu closes, so none of it is spent reading. The dice are rolled once a day for each player,
 * with the first friend who has something to give, so going round all of them gives no more. Its waits are apart from
 * {@link Care}'s. It stays between the two: nothing in the feed, nothing to thank for. Server thread only.
 */
public final class FriendCheer {
    /** How often, in ticks, it looks whether a talk is over, and how many looks in a row have to find it so. */
    private static final int LOOK = 10;
    private static final int LOOKS = 3;

    /** First talks of a day whose menu hasn't closed yet. */
    private record Talks(long day, Set<Friend> friends) {
    }

    private record Friend(ColonyKey colony, int citizen) {
    }

    private final Supplier<CareTable> table;
    private final FriendshipService friendship;
    private final Speech speech;
    private final BooleanSupplier enabled;
    private final LongSupplier today;
    private final Care.Hands hands;
    private final Guarded guarded = new Guarded("A friend's cheer");
    private final Map<UUID, Talks> talks = new HashMap<>();
    /** How many looks in a row have found each player's talk over. */
    private final Map<UUID, Integer> quiet = new HashMap<>();
    private CareData data = new CareData();

    public FriendCheer(Supplier<CareTable> table, FriendshipService friendship, Speech speech, ModEvents events, BooleanSupplier enabled,
                       LongSupplier today, Care.Hands hands) {
        this.table = table;
        this.friendship = friendship;
        this.speech = speech;
        this.enabled = enabled;
        this.today = today;
        this.hands = hands;
        events.on(TalkedToday.class, talk -> talked(talk.citizen(), talk.player()));
    }

    /** The same waits {@link Care} keeps, which also follow the colonist. */
    public void attach(CareData data) {
        this.data = data;
    }

    private void talked(ICitizenData citizen, UUID player) {
        long day = today.getAsLong();
        talks.compute(player, (id, before) -> before == null || before.day() != day ? new Talks(day, new LinkedHashSet<>()) : before)
                .friends().add(new Friend(ColonyKey.of(citizen.getColony()), citizen.getId()));
    }

    /**
     * Every server tick: whose talk is over for a second is cheered. The second lets what the talk brought about come
     * first: thanks for a gift, a holiday's petals and congratulations.
     *
     * @param busy whether the player has the menu open, or something else is on that this shouldn't talk over
     */
    public void tick(int time, Collection<ServerPlayer> online, Predicate<UUID> busy) {
        if (time % LOOK != 0 || talks.isEmpty()) {
            return;
        }
        Set<UUID> here = new HashSet<>();
        for (ServerPlayer player : online) {
            UUID id = player.getUUID();
            here.add(id);
            if (!talks.containsKey(id)) {
                continue;
            }
            if (busy.test(id) || !talks.get(id).friends().stream().map(FriendCheer::find).allMatch(friend -> friend == null || speech.free(friend))) {
                quiet.remove(id);
            } else if (quiet.merge(id, 1, Integer::sum) >= LOOKS) {
                quiet.remove(id);
                guarded.run(() -> closed(player));
            }
        }
        talks.keySet().retainAll(here);
        quiet.keySet().retainAll(here);
    }

    private static ICitizenData find(Friend friend) {
        IColony colony = Citizens.colony(friend.colony());
        return colony == null ? null : colony.getCitizenManager().getCivilian(friend.citizen());
    }

    /** The player's talk is over, the menu closed. */
    public void closed(ServerPlayer player) {
        Talks over = talks.remove(player.getUUID());
        long day = today.getAsLong();
        if (over == null || over.day() != day || !enabled.getAsBoolean() || data.rolledOn(player.getUUID(), day)) {
            return;
        }
        CareTable.Cheer rules = table.get().cheer();
        for (Friend friend : over.friends()) {
            ICitizenData citizen = find(friend);
            if (citizen == null || friendship.rapport(citizen, player.getUUID()) < rules.friendship()
                    || data.cheeredSince(Citizens.key(citizen), player.getUUID(), day - rules.restDays() + 1) || !can(player, citizen)) {
                continue;
            }
            data.rolled(player.getUUID(), day);
            if (Dice.random().nextInt(rules.oneIn()) == 0 && now(player, citizen)) {
                data.cheered(Citizens.key(citizen), player.getUUID(), day, rules.restDays());
            }
            return;
        }
    }

    private boolean can(ServerPlayer player, ICitizenData citizen) {
        CareTable.Effect effect = Care.job(table.get(), citizen).cheer();
        return effect != null && !citizen.isChild() && hands.takes(player, effect);
    }

    /** The colonist cheers the player now, whatever the friendship, the day and the dice; false if they have nothing to give. */
    public boolean now(ServerPlayer player, ICitizenData citizen) {
        if (!can(player, citizen) || !hands.help(player, citizen,
                Help.effect(Help.CHEER, Care.job(table.get(), citizen).cheer(), table.get().cheer().minutes()))) {
            return false;
        }
        speech.say(citizen, player.getUUID(), Help.line(Help.CHEER));
        return true;
    }

    /** The server stopped: the waits stay in the world's file. */
    public void clear() {
        talks.clear();
        quiet.clear();
        data = new CareData();
    }
}
