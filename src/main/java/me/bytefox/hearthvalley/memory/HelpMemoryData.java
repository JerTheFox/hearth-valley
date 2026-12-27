package me.bytefox.hearthvalley.memory;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.data.DataVersions;
import me.bytefox.hearthvalley.requests.RequestKind;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * What colonists remember of the players' help, by {@code colony:citizen:player}, saved with the world in
 * {@code data/hearthvalley_help_memory.dat}. A world from before requests has no such file: nobody remembers anything yet.
 */
public final class HelpMemoryData extends SavedData {
    public static final String NAME = "hearthvalley_help_memory";
    /** Format of the saved file; raise it with a migration step in {@link #factory}. */
    static final int VERSION = 1;
    /** A day long before any. */
    private static final long NEVER = -1_000_000;

    /** What one colonist remembers of one player. */
    static final class Memory {
        final Map<RequestKind, Help> kinds = new EnumMap<>(RequestKind.class);
        /** The day they last might have brought it up in a talk: one chance a day. */
        long asked = NEVER;
        /** The day they last did. */
        long said = NEVER;
    }

    private final Map<String, Memory> players = new HashMap<>();

    public static Factory<HelpMemoryData> factory() {
        return DataVersions.factory(NAME, VERSION, HelpMemoryData::new, HelpMemoryData::load);
    }

    /** Null if there is nothing. */
    Memory get(String key) {
        return players.get(key);
    }

    void put(String key, RequestKind kind, Help help) {
        players.computeIfAbsent(key, one -> new Memory()).kinds.put(kind, help);
        setDirty();
    }

    void move(String from, String to) {
        boolean moved = Citizens.move(players, from, to);
        for (Memory memory : players.values()) {
            for (var kind : memory.kinds.entrySet()) {
                Help help = kind.getValue().moved(from, to);
                moved |= help != kind.getValue();
                kind.setValue(help);
            }
        }
        if (moved) {
            setDirty();
        }
    }

    /** Colonists gone for good: what they remember, and their names in what others do. */
    void forget(Predicate<String> gone) {
        boolean any = players.keySet().removeIf(key -> gone.test(Citizens.citizenOf(key)));
        for (Memory memory : players.values()) {
            for (var kind : memory.kinds.entrySet()) {
                if (!kind.getValue().other().isEmpty() && gone.test(kind.getValue().other())) {
                    kind.setValue(kind.getValue().alone());
                    any = true;
                }
            }
        }
        if (any) {
            setDirty();
        }
    }

    /** Lets go of what nothing is left of. */
    void fade(long today) {
        boolean any = false;
        for (Memory memory : players.values()) {
            any |= memory.kinds.values().removeIf(help -> help.left(today) == 0);
        }
        if (any) {
            players.values().removeIf(memory -> memory.kinds.isEmpty());
            setDirty();
        }
    }

    private static HelpMemoryData load(CompoundTag tag) {
        HelpMemoryData data = new HelpMemoryData();
        CompoundTag players = DataVersions.compound(NAME, tag, "players");
        for (String key : players.getAllKeys()) {
            DataVersions.piece(NAME, "What a colonist remembers", () -> data.players.put(checked(key), memory(DataVersions.compound(NAME, players, key))));
        }
        return data;
    }

    /** @throws IllegalArgumentException if it isn't a colonist's with a player */
    private static String checked(String key) {
        if (key.indexOf(':') < 0 || !Citizens.isKey(Citizens.citizenOf(key))) {
            throw new IllegalArgumentException(key);
        }
        UUID.fromString(Citizens.playerOf(key));
        return key;
    }

    private static Memory memory(CompoundTag saved) {
        if (!saved.contains("kinds", Tag.TAG_COMPOUND)) {
            throw new IllegalArgumentException("nothing to remember");
        }
        Memory memory = new Memory();
        memory.asked = saved.contains("asked") ? saved.getLong("asked") : NEVER;
        memory.said = saved.contains("said") ? saved.getLong("said") : NEVER;
        for (RequestKind kind : RequestKind.values()) {
            if (saved.getCompound("kinds").contains(kind.id())) {
                memory.kinds.put(kind, Help.load(saved.getCompound("kinds").getCompound(kind.id())));
            }
        }
        return memory;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag all = new CompoundTag();
        players.forEach((key, memory) -> {
            CompoundTag saved = new CompoundTag();
            if (memory.asked != NEVER) {
                saved.putLong("asked", memory.asked);
            }
            if (memory.said != NEVER) {
                saved.putLong("said", memory.said);
            }
            CompoundTag kinds = new CompoundTag();
            memory.kinds.forEach((kind, help) -> kinds.put(kind.id(), help.save()));
            saved.put("kinds", kinds);
            all.put(key, saved);
        });
        tag.put("players", all);
        return DataVersions.stamp(tag, VERSION);
    }
}
