package me.bytefox.hearthvalley.data;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;

/**
 * Colony keys of files up to 0.4.0, which had the colony's number and no dimension ({@code 1:12}), turned into today's
 * ({@code 1@minecraft/overworld:12}). The dimension is that of the colony with the number; of two with the same number,
 * the overworld's or else the first MineColonies lists: 0.4.0 kept them mixed, and nothing tells them apart now. A
 * colony that is no more counts as the overworld's.
 * <p>
 * The mod opens its files once the server has started. Every dimension is there by then, and MineColonies reads a
 * dimension's colonies from disk when asked for them, so a colony it doesn't list is gone and not just late. All files
 * opened in one start share one choice ({@link #begin}).
 */
public final class OldKeys {
    private static OldKeys shared;

    private final Map<Integer, List<ColonyKey>> colonies = new HashMap<>();
    private final Set<Integer> told = new HashSet<>();
    private boolean asked;
    private boolean known;

    /** The server has started and the mod's files are about to be opened: they all go by one choice from here on. */
    public static void begin() {
        shared = new OldKeys();
    }

    /** The server stopped. */
    public static void end() {
        shared = null;
    }

    /** The choice of this start. */
    public static OldKeys current() {
        return shared == null ? new OldKeys() : shared;
    }

    private OldKeys() {
    }

    /** Whether MineColonies could say which colonies there are; without that no key may be brought up to date. */
    boolean known() {
        if (!asked) {
            asked = true;
            try {
                List<ColonyKey> all = Colonies.all().stream().map(ColonyKey::of).toList();
                all.stream().filter(OldKeys::overworld).forEach(this::add);
                all.stream().filter(key -> !overworld(key)).forEach(this::add);
                known = true;
            } catch (RuntimeException | LinkageError e) {
                HearthValley.LOGGER.error("Couldn't ask MineColonies which dimensions the colonies are in ({}). Data saved by 0.4.0 "
                        + "stays on disk as it was, and nothing new is saved in its place until a start where that works", e.toString());
            }
        }
        return known;
    }

    private static boolean overworld(ColonyKey key) {
        return key.dimension().equals(Level.OVERWORLD);
    }

    private void add(ColonyKey key) {
        colonies.computeIfAbsent(key.id(), id -> new ArrayList<>()).add(key);
    }

    public ColonyKey colony(int id) {
        List<ColonyKey> same = known() ? colonies.getOrDefault(id, List.of()) : List.of();
        if (same.size() > 1 && told.add(id)) {
            HearthValley.LOGGER.warn("Several colonies have the number {}, and 0.4.0 kept their data mixed: {} gets it all, {} starts afresh",
                    id, same.getFirst(), same.stream().skip(1).map(ColonyKey::toString).collect(Collectors.joining(", ")));
        }
        return same.isEmpty() ? new ColonyKey(id, Level.OVERWORLD) : same.getFirst();
    }

    /** Every colony that keeps its data, one for each number. */
    public List<ColonyKey> all() {
        return known() ? colonies.values().stream().map(List::getFirst).toList() : List.of();
    }

    /** The key with its first piece, the colony's number, brought up to date; anything else stays as it is. */
    public String key(String old) {
        try {
            return Citizens.inColony(old, colony(Integer.parseInt(Citizens.colonyOf(old))));
        } catch (NumberFormatException e) {
            return old;
        }
    }

    /** Brings up to date the keys of these compounds in the tag. */
    public void rename(CompoundTag tag, String... compounds) {
        for (String name : compounds) {
            CompoundTag old = tag.getCompound(name);
            CompoundTag renamed = new CompoundTag();
            for (String key : old.getAllKeys()) {
                renamed.put(key(key), old.get(key));
            }
            tag.put(name, renamed);
        }
    }

    /** Brings up to date the keys in a list of strings in the tag. */
    public void renameList(CompoundTag tag, String name) {
        ListTag renamed = new ListTag();
        tag.getList(name, Tag.TAG_STRING).forEach(key -> renamed.add(StringTag.valueOf(key(key.getAsString()))));
        tag.put(name, renamed);
    }
}
