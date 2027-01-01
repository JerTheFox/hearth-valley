package me.bytefox.hearthvalley.afterlife;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.nbt.CompoundTag;

/**
 * Colonists who died lately, kept a few game days in case MineColonies' undertaker brings them back: what the mod
 * knows of them waits instead of being dropped at once. A colonist brought back comes with the same name and the first
 * free id, most often their own again.
 * Server thread only.
 */
public final class Graves {
    /** How long a dead colonist's data waits: five game days. */
    public static final long KEEP_TICKS = 5 * 24000L;

    /** @param namesakes the ids of those of the same name who lived in the colony then or came to it since: they are not the dead one come back */
    private record Grave(String name, long diedAt, Set<Integer> namesakes) {
    }

    /** By the dead colonist's key, {@code colony:citizen}. */
    private final Map<String, Grave> graves = new HashMap<>();

    public void died(String key, String name, long now, Set<Integer> namesakes) {
        graves.put(key, new Grave(name, now, Set.copyOf(namesakes)));
    }

    /** Whether the data of the colonist with this key still waits for them. */
    public boolean keeps(String key, long now) {
        Grave grave = graves.get(key);
        return grave != null && now - grave.diedAt() < KEEP_TICKS;
    }

    /** Drops the graves nobody came back from in time; returns their keys. */
    public List<String> expire(long now) {
        List<String> gone = new ArrayList<>();
        graves.entrySet().removeIf(entry -> {
            boolean old = now - entry.getValue().diedAt() >= KEEP_TICKS;
            if (old) {
                gone.add(entry.getKey());
            }
            return old;
        });
        return gone;
    }

    /** The key of the dead colonist this living one seems to be, brought back: the same colony and name, their own id first. */
    public Optional<String> cameBack(ColonyKey colony, int id, String name) {
        return find(colony, id, name, grave -> !grave.namesakes().contains(id));
    }

    /** The key of the dead colonist whom MineColonies says it has brought back as this one; of two of the name, the last to die. */
    public Optional<String> resurrected(ColonyKey colony, int id, String name) {
        return find(colony, id, name, grave -> true);
    }

    private Optional<String> find(ColonyKey colony, int id, String name, Predicate<Grave> may) {
        String own = Citizens.key(colony, id);
        if (name.equals(name(own))) {
            return Optional.of(own);
        }
        return graves.entrySet().stream().filter(entry -> Citizens.isIn(entry.getKey(), colony) && entry.getValue().name().equals(name)
                && may.test(entry.getValue())).max(Comparator.comparingLong(entry -> entry.getValue().diedAt())).map(Map.Entry::getKey);
    }

    /** This living colonist has come to the colony by themselves: of the dead of their name they are none. Whether there are any. */
    public boolean stranger(ColonyKey colony, int id, String name) {
        boolean any = false;
        for (Map.Entry<String, Grave> entry : graves.entrySet()) {
            Grave grave = entry.getValue();
            if (Citizens.isIn(entry.getKey(), colony) && grave.name().equals(name)) {
                Set<Integer> namesakes = new HashSet<>(grave.namesakes());
                namesakes.add(id);
                entry.setValue(new Grave(name, grave.diedAt(), Set.copyOf(namesakes)));
                any = true;
            }
        }
        return any;
    }

    /** The keys of the colony's graves. */
    public List<String> in(ColonyKey colony) {
        return graves.keySet().stream().filter(key -> Citizens.isIn(key, colony)).toList();
    }

    public String name(String key) {
        Grave grave = graves.get(key);
        return grave == null ? "" : grave.name();
    }

    /**
     * Moves the grave to a key no colonist can have ({@code colony:-n}), its own place freed for the stranger who took
     * the dead colonist's id; returns the new key.
     */
    public String park(String key) {
        String colony = Citizens.colonyOf(key);
        int n = 1;
        while (graves.containsKey(Citizens.key(colony, -n))) {
            n++;
        }
        String parked = Citizens.key(colony, -n);
        graves.put(parked, graves.remove(key));
        return parked;
    }

    /** A deleted colony's graves go; whether there were any. */
    public boolean forget(ColonyKey colony) {
        return graves.keySet().removeIf(key -> Citizens.isIn(key, colony));
    }

    public void remove(String key) {
        graves.remove(key);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        graves.forEach((key, grave) -> {
            CompoundTag one = new CompoundTag();
            one.putString("name", grave.name());
            one.putLong("diedAt", grave.diedAt());
            if (!grave.namesakes().isEmpty()) {
                one.putIntArray("namesakes", List.copyOf(grave.namesakes()));
            }
            tag.put(key, one);
        });
        return tag;
    }

    public static Graves load(CompoundTag tag) {
        Graves graves = new Graves();
        for (String key : tag.getAllKeys()) {
            CompoundTag one = tag.getCompound(key);
            graves.graves.put(key, new Grave(one.getString("name"), one.getLong("diedAt"),
                    Arrays.stream(one.getIntArray("namesakes")).boxed().collect(Collectors.toSet())));
        }
        return graves;
    }
}
