package me.bytefox.hearthvalley.calendar;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

/** What the mayors did on a colony's holidays, year by year, saved with its calendar. Names are kept as they were then. */
final class Chronicle {
    /** Calendar years an entry is kept. */
    static final int YEARS = 10;

    /** @param event the entry's words, {@code hearthvalley.feed.holiday.<event>}; {@code names} go into them */
    record Entry(int year, String holiday, String event, List<String> names) {
    }

    private final List<Entry> entries = new ArrayList<>();

    void add(Entry entry) {
        entries.add(entry);
        entries.removeIf(old -> old.year() <= entry.year() - YEARS);
    }

    void forget(int year, String holiday) {
        entries.removeIf(entry -> entry.year() == year && entry.holiday().equals(holiday));
    }

    /** Oldest first. */
    List<Entry> entries() {
        return List.copyOf(entries);
    }

    ListTag save() {
        ListTag all = new ListTag();
        for (Entry entry : entries) {
            CompoundTag tag = new CompoundTag();
            tag.putInt("year", entry.year());
            tag.putString("holiday", entry.holiday());
            tag.putString("event", entry.event());
            ListTag names = new ListTag();
            entry.names().forEach(name -> names.add(StringTag.valueOf(name)));
            tag.put("names", names);
            all.add(tag);
        }
        return all;
    }

    static Chronicle load(ListTag all) {
        Chronicle chronicle = new Chronicle();
        for (Tag one : all) {
            CompoundTag tag = (CompoundTag) one;
            chronicle.entries.add(new Entry(tag.getInt("year"), tag.getString("holiday"), tag.getString("event"),
                    tag.getList("names", Tag.TAG_STRING).stream().map(Tag::getAsString).toList()));
        }
        return chronicle;
    }
}
