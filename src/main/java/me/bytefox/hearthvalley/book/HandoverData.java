package me.bytefox.hearthvalley.book;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.data.DataVersions;
import me.bytefox.hearthvalley.data.OldKeys;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Who was handed the mayor's book of which colony ({@code player:colony}), saved with the world in
 * {@code data/hearthvalley_handover.dat}. A player alone ({@code player}, from before books belonged to a colony) was
 * handed one already and isn't handed another. Who left before they were told what the book is waits in {@code untold},
 * which is only there while someone does.
 */
public final class HandoverData extends SavedData {
    public static final String NAME = "hearthvalley_handover";
    /** Format of the saved file; raise it with a migration step in {@link #factory}. */
    static final int VERSION = 2;

    private final Set<String> given = new HashSet<>();
    /** Who hasn't been told yet what the book is, by {@code player:colony}: the name of the colonist who gave it. */
    private final Map<String, String> untold = new HashMap<>();

    public static Factory<HandoverData> factory() {
        return DataVersions.factory(NAME, VERSION, HandoverData::new, HandoverData::load,
                // 2: colonies are known by their dimension too.
                HandoverData::withDimensions);
    }

    boolean given(UUID player, ColonyKey colony) {
        return given.contains(player.toString()) || given.contains(player + ":" + colony);
    }

    /** Whether the player was handed a book of any colony. */
    boolean given(UUID player) {
        return given.stream().anyMatch(key -> of(key, player));
    }

    private static boolean of(String key, UUID player) {
        return key.equals(player.toString()) || key.startsWith(player + ":");
    }

    /** The player has the book from this colonist, and is yet to be told what it is. */
    void give(UUID player, ColonyKey colony, String giver) {
        given.add(player + ":" + colony);
        untold.put(player + ":" + colony, giver);
        setDirty();
    }

    /** The colonies whose book the player has without having been told what it is. */
    List<ColonyKey> untold(UUID player) {
        return untold.keySet().stream().filter(key -> of(key, player)).map(key -> ColonyKey.parse(key.substring(key.indexOf(':') + 1))).toList();
    }

    /** The player is told now; who gave them the book, or nothing if they were told before. */
    Optional<String> told(UUID player, ColonyKey colony) {
        String giver = untold.remove(player + ":" + colony);
        if (giver != null) {
            setDirty();
        }
        return Optional.ofNullable(giver);
    }

    /** The books will be handed over again, as if the player were new. */
    void forget(UUID player) {
        if (given.removeIf(key -> of(key, player)) | untold.keySet().removeIf(key -> of(key, player))) {
            setDirty();
        }
    }

    /** A deleted colony: a new colony with its id hands over its own book. */
    void forgetColony(ColonyKey colony) {
        if (given.removeIf(key -> key.endsWith(":" + colony)) | untold.keySet().removeIf(key -> key.endsWith(":" + colony))) {
            setDirty();
        }
    }

    private static void withDimensions(CompoundTag tag) {
        OldKeys keys = OldKeys.current();
        ListTag given = new ListTag();
        for (Tag one : tag.getList("given", Tag.TAG_STRING)) {
            String[] parts = one.getAsString().split(":");
            given.add(StringTag.valueOf(parts.length < 2 ? parts[0] : parts[0] + ":" + keys.key(parts[1])));
        }
        tag.put("given", given);
    }

    private static HandoverData load(CompoundTag tag) {
        HandoverData data = new HandoverData();
        for (Tag player : tag.getList("given", Tag.TAG_STRING)) {
            data.given.add(player.getAsString());
        }
        CompoundTag untold = tag.getCompound("untold");
        for (String key : untold.getAllKeys()) {
            DataVersions.piece(NAME, "Who is to be told of the book", () -> {
                ColonyKey.parse(key.substring(key.indexOf(':') + 1));
                data.untold.put(key, untold.getString(key));
            });
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag players = new ListTag();
        given.forEach(player -> players.add(StringTag.valueOf(player)));
        tag.put("given", players);
        if (!untold.isEmpty()) {
            CompoundTag waiting = new CompoundTag();
            untold.forEach(waiting::putString);
            tag.put("untold", waiting);
        }
        return DataVersions.stamp(tag, VERSION);
    }
}
