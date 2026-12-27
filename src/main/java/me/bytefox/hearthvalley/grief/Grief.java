package me.bytefox.hearthvalley.grief;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.util.Tuple;
import me.bytefox.hearthvalley.afterlife.Afterlife;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.ColonistComforted;
import me.bytefox.hearthvalley.api.event.ColonistDied;
import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.bonds.Drift;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.events.ModEvents;

/**
 * Grief for one of their own. When a colonist dies, their family (partner, children, parents, brothers and sisters, as
 * MineColonies keeps them) grieves for {@link #FAMILY_DAYS} game days and their friends among the colonists for
 * {@link #FRIEND_DAYS}, the {@link #CLOSEST_FRIENDS} closest of them; the rest of the village only mourns with the colony's mood. The mayor can comfort a mourner once
 * a day, and each day of comfort takes a day off the grief. One brought back by the undertaker is mourned no more.
 * Server thread only.
 */
public final class Grief {
    public static final int FAMILY_DAYS = 6;
    public static final int FRIEND_DAYS = 3;
    /** How many of the dead colonist's friends grieve, the closest first: an old-timer liked by half the village isn't mourned by all of it. */
    public static final int CLOSEST_FRIENDS = 5;

    /** What comforting a mourner came to: nobody to comfort, already today, or done. */
    public enum Comfort {
        NONE, AGAIN, DONE
    }

    private final ColonistBonds bonds;
    private final LongSupplier today;
    private final ModEvents events;
    private GriefData data = new GriefData();

    public Grief(ColonistBonds bonds, ModEvents events, Afterlife afterlife, LongSupplier today) {
        this.bonds = bonds;
        this.today = today;
        this.events = events;
        events.on(ColonistDied.class, died -> died(died.citizen()));
        events.on(CitizenCameBack.class, back -> {
            data.removeIf(entry -> entry.getValue().deceased().equals(back.before()));
            data.move(back.before(), back.after());
        });
        afterlife.onForget(gone -> data.removeIf(entry -> gone.test(entry.getKey())));
        afterlife.onPark((from, to) -> data.move(from, to));
    }

    public void attach(GriefData data) {
        this.data = data;
    }

    private void died(ICitizenData dead) {
        List<ICitizenData> friends = new ArrayList<>();
        for (ICitizenData other : dead.getColony().getCitizenManager().getCitizens()) {
            if (other.getId() == dead.getId()) {
                continue;
            }
            if (family(dead, other)) {
                mourn(other, dead, FAMILY_DAYS);
            } else if (bonds.rapport(dead, other) >= Drift.FRIENDS) {
                friends.add(other);
            }
        }
        friends.stream().sorted(Comparator.comparingInt((ICitizenData other) -> bonds.rapport(dead, other)).reversed())
                .limit(CLOSEST_FRIENDS).forEach(friend -> mourn(friend, dead, FRIEND_DAYS));
    }

    /** The colonist grieves for {@code dead} for {@code days}; a grief they already feel longer stays. */
    public void mourn(ICitizenData mourner, ICitizenData dead, int days) {
        String key = Citizens.key(mourner);
        long until = today.getAsLong() + days;
        Mourning now = data.of(key);
        if (now == null || now.until() < until) {
            data.put(key, new Mourning(Citizens.key(dead), dead.getName(), until, -1));
        }
    }

    public boolean grieving(ICitizenData citizen) {
        Mourning mourning = data.of(Citizens.key(citizen));
        return mourning != null && today.getAsLong() < mourning.until();
    }

    /** Whom the colonist grieves for, by name, while they do. */
    public Optional<String> deceased(ICitizenData citizen) {
        return grieving(citizen) ? Optional.of(data.of(Citizens.key(citizen)).name()) : Optional.empty();
    }

    /** Who in the colony grieves for a dead colonist of this name, by citizen id: family and the closest friends. */
    public Set<Integer> mourners(IColony colony, String dead) {
        return colony.getCitizenManager().getCitizens().stream().filter(citizen -> deceased(citizen).filter(dead::equals).isPresent())
                .map(ICitizenData::getId).collect(java.util.stream.Collectors.toSet());
    }

    /** The game days of grief left; 0 when there is none. */
    public long daysLeft(ICitizenData citizen) {
        return grieving(citizen) ? data.of(Citizens.key(citizen)).until() - today.getAsLong() : 0;
    }

    /** The mayor comforts the colonist: once a day, and a day comes off their grief. */
    public Comfort comfort(ICitizenData citizen, UUID player) {
        if (!grieving(citizen)) {
            return Comfort.NONE;
        }
        String key = Citizens.key(citizen);
        Mourning mourning = data.of(key);
        long day = today.getAsLong();
        if (mourning.comforted() == day) {
            return Comfort.AGAIN;
        }
        data.put(key, mourning.comfortedOn(day));
        events.post(new ColonistComforted(citizen, player, mourning.name()));
        return Comfort.DONE;
    }

    /** A new day: grief long over is let go. */
    public void newDay() {
        long day = today.getAsLong();
        data.removeIf(entry -> entry.getValue().until() <= day);
    }

    /**
     * Whether {@code other} is family of {@code dead}: partner, child, parent, brother or sister, as MineColonies keeps
     * them (children and siblings by id, parents by name).
     */
    public static boolean family(ICitizenData dead, ICitizenData other) {
        try {
            ICitizenData partner = dead.getPartner();
            ICitizenData theirs = other.getPartner();
            if (partner != null && partner.getId() == other.getId() || theirs != null && theirs.getId() == dead.getId()) {
                return true;
            }
            if (dead.getChildren().contains(other.getId()) || other.getChildren().contains(dead.getId())
                    || dead.getSiblings().contains(other.getId()) || other.getSiblings().contains(dead.getId())) {
                return true;
            }
            return named(other.getParents(), dead.getName()) || named(dead.getParents(), other.getName());
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static boolean named(Tuple<String, String> parents, String name) {
        return parents != null && (name.equals(parents.getA()) || name.equals(parents.getB()));
    }
}
