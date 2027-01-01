package me.bytefox.hearthvalley.afterlife;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenAddedModEvent.CitizenAddedSource;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.ColonistDied;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;

/**
 * What happens to the mod's data of a colonist who dies: it waits a few game days instead of being dropped at once,
 * because MineColonies' undertaker may bring the colonist back. One brought back comes with the same name and the first
 * free id, most often their own; {@link CitizenCameBack} tells every service to move its data if the key is another.
 * Server thread only.
 */
public final class Afterlife {
    private final ModEvents events;
    private final List<Consumer<Predicate<String>>> forgetters = new CopyOnWriteArrayList<>();
    private final List<BiConsumer<String, String>> parkers = new CopyOnWriteArrayList<>();
    private AfterlifeData data = new AfterlifeData();

    /** Who lost which job, and when. */
    private record Lost(String citizen, String job, long now) {
    }

    private Lost lost;

    public Afterlife(ModEvents events) {
        this.events = events;
        // A deleted colony: its graves, and every service drops what it keeps for the colony's colonists.
        events.on(me.bytefox.hearthvalley.api.event.ColonyDeleted.class, deleted -> {
            if (data.graves().forget(deleted.colony())) {
                data.setDirty();
            }
            forgetters.forEach(forget -> forget.accept(key -> Citizens.isIn(key, deleted.colony())));
        });
    }

    /** The world's graves, once the server has loaded it. */
    public void attach(AfterlifeData data) {
        this.data = data;
    }

    /** A colonist has no job from this moment on; MineColonies takes it from the dying just before the game tells of their death. */
    public void lostJob(ICitizenData citizen, String job, long now) {
        lost = new Lost(Citizens.key(citizen), job, now);
    }

    /** A colonist died: their data waits for them. */
    public void died(ICitizenData citizen, long now) {
        Set<Integer> namesakes = named(citizen.getColony(), citizen.getName());
        namesakes.remove(citizen.getId());
        data.graves().died(Citizens.key(citizen), citizen.getName(), now, namesakes);
        data.setDirty();
        ColonistDied died = new ColonistDied(citizen);
        boolean justLost = lost != null && died.job().isEmpty() && lost.now() == now && lost.citizen().equals(Citizens.key(citizen));
        events.post(justLost ? new ColonistDied(citizen, lost.job()) : died);
    }

    /** The name of the colonist who had this number and died, while their data waits; under a number below zero too, once it is parked. */
    public Optional<String> dead(ColonyKey colony, int citizen) {
        return Optional.of(data.graves().name(Citizens.key(colony, citizen))).filter(name -> !name.isEmpty());
    }

    /** Which colonists' data may be dropped: gone from their colony, and not waiting in a grave. */
    public Predicate<String> forgettable(long now) {
        return key -> Citizens.isGone(key) && !data.graves().keeps(key, now);
    }

    /** A service that keeps data by colonist key drops what {@link #forgettable} matches when told. */
    public void onForget(Consumer<Predicate<String>> forget) {
        forgetters.add(forget);
    }

    /**
     * A service that keeps data by colonist key moves it from the first key to the second when told: MineColonies gave
     * a dead colonist's id to a stranger, and the dead colonist's data waits under a key nobody has.
     */
    public void onPark(BiConsumer<String, String> park) {
        parkers.add(park);
    }

    /** Every service drops the data of colonists gone for good. */
    public void forgetGone(long now) {
        // Every service asks of the same colonists: each is looked up once.
        Map<String, Boolean> known = new HashMap<>();
        Predicate<String> forgettable = forgettable(now);
        Predicate<String> gone = key -> known.computeIfAbsent(key, forgettable::test);
        forgetters.forEach(forget -> forget.accept(gone));
    }

    /** Lets go of graves nobody came back from in time, then looks for colonists brought back in the colony. */
    public void sweep(IColony colony, long now) {
        if (!data.graves().expire(now).isEmpty()) {
            data.setDirty();
        }
        park(colony);
        ColonyKey id = ColonyKey.of(colony);
        for (ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
            data.graves().cameBack(id, citizen.getId(), citizen.getName())
                    .filter(old -> old.equals(Citizens.key(citizen)) || Citizens.isGone(old))
                    .ifPresent(old -> cameBack(old, citizen));
        }
    }

    /** MineColonies says that somebody is there from now on, and how they came: only the undertaker brings anybody back. */
    public void arrived(ICitizenData citizen, CitizenAddedSource source) {
        if (source == CitizenAddedSource.RESURRECTED) {
            resurrected(citizen);
        } else {
            stranger(citizen);
        }
    }

    /** A child of this name was born: MineColonies' log has no more than that, and whoever was brought back is in no grave by now. */
    public void born(IColony colony, String name) {
        colony.getCitizenManager().getCitizens().stream().filter(citizen -> citizen.isChild() && citizen.getName().equals(name)).forEach(this::stranger);
    }

    /** Whoever this is, they are none of the dead, though they may have the name and the number of one. */
    private void stranger(ICitizenData citizen) {
        String key = Citizens.key(citizen);
        if (!data.graves().name(key).isEmpty()) {
            park(key);
        }
        if (data.graves().stranger(ColonyKey.of(citizen.getColony()), citizen.getId(), citizen.getName())) {
            data.setDirty();
        }
    }

    /**
     * The colonist has the number of one of this name who is gone, and nobody told of a death: what every service keeps under
     * it isn't theirs. It waits as it does for the dead, since that is most likely what the one before is.
     */
    public void replaced(String name, ICitizenData by) {
        String key = Citizens.key(by);
        if (!data.graves().name(key).isEmpty()) {
            park(key);
        }
        IColony colony = by.getColony();
        data.graves().died(key, name, colony.getWorld() == null ? 0 : colony.getWorld().getGameTime(), named(colony, name));
        park(key);
    }

    /** The ids of those of the name who live in the colony. */
    private static Set<Integer> named(IColony colony, String name) {
        return colony.getCitizenManager().getCitizens().stream().filter(citizen -> citizen.getName().equals(name))
                .map(ICitizenData::getId).collect(Collectors.toSet());
    }

    /** MineColonies says the undertaker has brought this colonist back. */
    public void resurrected(ICitizenData citizen) {
        // Their place first, if someone's data still waits there.
        park(citizen.getColony());
        data.graves().resurrected(ColonyKey.of(citizen.getColony()), citizen.getId(), citizen.getName())
                .ifPresent(old -> cameBack(old, citizen));
    }

    private void park(IColony colony) {
        // MineColonies gives a newcomer the lowest free id: a stranger in a dead colonist's place starts afresh.
        for (String key : data.graves().in(ColonyKey.of(colony))) {
            ICitizenData living = colony.getCitizenManager().getCivilian(Citizens.numberOf(key));
            if (living != null && !living.getName().equals(data.graves().name(key))) {
                park(key);
            }
        }
    }

    private void park(String key) {
        String parked = data.graves().park(key);
        data.setDirty();
        parkers.forEach(park -> park.accept(key, parked));
    }

    private void cameBack(String old, ICitizenData citizen) {
        String now = Citizens.key(citizen);
        data.graves().remove(old);
        data.setDirty();
        HearthValley.LOGGER.info("{} came back from the dead ({} -> {})", citizen.getName(), old, now);
        events.post(new CitizenCameBack(old, now, citizen));
    }
}
