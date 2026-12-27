package me.bytefox.hearthvalley.afterlife;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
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
        data.graves().died(Citizens.key(citizen), citizen.getName(), now, citizen.getColony().getCitizenManager().getCitizens().stream()
                .filter(other -> other.getId() != citizen.getId() && other.getName().equals(citizen.getName()))
                .map(ICitizenData::getId).collect(Collectors.toSet()));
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
                String parked = data.graves().park(key);
                data.setDirty();
                parkers.forEach(park -> park.accept(key, parked));
            }
        }
    }

    private void cameBack(String old, ICitizenData citizen) {
        String now = Citizens.key(citizen);
        data.graves().remove(old);
        data.setDirty();
        HearthValley.LOGGER.info("{} came back from the dead ({} -> {})", citizen.getName(), old, now);
        events.post(new CitizenCameBack(old, now, citizen));
    }
}
