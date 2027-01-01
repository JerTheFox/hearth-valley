package me.bytefox.hearthvalley.chronicle;

import java.util.HashMap;
import java.util.Map;

import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.data.DataVersions;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The colonies' chronicles, saved with the world in {@code data/hearthvalley_chronicle.dat}. A world from before them has
 * no such file: they begin with the day the mod first looks, and with
 * what the calendar knew ({@link Restoration}). Nothing in them grows old. Server thread only.
 */
public final class ChronicleData extends SavedData {
    public static final String NAME = "hearthvalley_chronicle";
    /** Format of the saved file; raise it with a migration step in {@link #factory}. */
    static final int VERSION = 2;

    /** How long a season was last, as the server's calendar.json had it; 0 if the file is from before lengths were kept. */
    private int seasonDays;

    final Map<ColonyKey, Book> books = new HashMap<>();

    public static Factory<ChronicleData> factory() {
        return DataVersions.factory(NAME, VERSION, ChronicleData::new, ChronicleData::load,
                // 2: every day has the length of its season. The step can't know it: see #length.
                tag -> { });
    }

    private static ChronicleData load(CompoundTag tag) {
        ChronicleData data = new ChronicleData();
        data.seasonDays = Math.max(0, tag.getInt("seasonDays"));
        CompoundTag colonies = DataVersions.compound(NAME, tag, "colonies");
        for (String key : colonies.getAllKeys()) {
            DataVersions.piece(NAME, "A colony's chronicle",
                    () -> data.books.put(ColonyKey.parse(key), Book.load(DataVersions.compound(NAME, colonies, key))));
        }
        if (data.seasonDays > 0) {
            data.books.values().forEach(book -> book.length(data.seasonDays));
        }
        return data;
    }

    /** How long a season was last; 0 for not known. */
    public int seasonDays() {
        return seasonDays;
    }

    /** Whether it is known how long the seasons are: if not, and calendar.json can't be read either, nothing may be written. */
    public boolean knowsLength() {
        return seasonDays > 0;
    }

    /** The seasons are this long now; what is in a file from before lengths were kept is taken to have gone by it too. */
    void length(int days) {
        if (seasonDays != days) {
            if (seasonDays == 0) {
                books.values().forEach(book -> book.length(days));
            }
            seasonDays = days;
            setDirty();
        }
    }

    /** Whether there is a chronicle of any colony yet. */
    public boolean begun() {
        return !books.isEmpty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag colonies = new CompoundTag();
        books.forEach((colony, book) -> colonies.put(colony.toString(), book.save()));
        tag.put("colonies", colonies);
        if (seasonDays > 0) {
            tag.putInt("seasonDays", seasonDays);
        }
        return DataVersions.stamp(tag, VERSION);
    }
}
