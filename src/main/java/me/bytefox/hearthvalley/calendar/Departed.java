package me.bytefox.hearthvalley.calendar;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

/** A colonist who died, as the colony remembers them. One from before 0.5 has only a name. */
final class Departed {
    /** Those who come to the candle, at most. */
    static final int CLOSE = 5;

    /**
     * Someone who comes to their candle, by {@link me.bytefox.hearthvalley.colony.Citizens#key}; {@code barely} for one
     * who hardly knew them: in a small or a new colony nobody else may be left.
     */
    record Close(String citizen, boolean barely) {
    }

    /** What their candles have written on them. */
    final UUID id;
    final String name;
    /** The key they had, while they can still be brought back; "" after. */
    String citizen;
    /** The translation key of what they worked as, "" for nothing. */
    final String job;
    /** The day of the year they were born on, and the calendar day they died on; -1 for unknown. */
    final int born;
    final int day;
    final List<Close> close = new ArrayList<>();
    /** Whether a mayor has taken a candle for them: they are kept for its sake when others make way. */
    boolean candle;
    /** Who has set out to a candle of theirs on the calendar day, got there or not; forgotten when the server stops. */
    private int triedOn = -1;
    private final List<String> tried = new ArrayList<>();
    /** The calendar day someone last came to a candle of theirs, and who came that day. */
    private int visited = -1;
    private final List<String> visitors = new ArrayList<>();

    Departed(UUID id, String name, String citizen, String job, int born, int day) {
        this.id = id;
        this.name = name;
        this.citizen = citizen;
        this.job = job;
        this.born = born;
        this.day = day;
    }

    /** Who has set out to their candle on this calendar day, those who came among them. */
    List<String> tried(int today) {
        List<String> all = new ArrayList<>(visitors(today));
        all.addAll(triedOn == today ? tried : List.of());
        return all;
    }

    void tries(int today, String visitor) {
        if (triedOn != today) {
            triedOn = today;
            tried.clear();
        }
        tried.add(visitor);
    }

    /** Who has come to their candle on this calendar day. */
    List<String> visitors(int today) {
        return visited == today ? List.copyOf(visitors) : List.of();
    }

    void visit(int today, String visitor) {
        if (visited != today) {
            visited = today;
            visitors.clear();
        }
        visitors.add(visitor);
    }

    /** The day begins anew, by a command: whoever came may come again. */
    void unvisit(int today) {
        triedOn = -1;
        if (visited == today) {
            visited = -1;
            visitors.clear();
        }
    }

    /** A colonist's key changed. Whether it was here. */
    boolean move(String from, String to) {
        boolean moved = citizen.equals(from);
        citizen = moved ? to : citizen;
        for (int i = 0; i < close.size(); i++) {
            if (close.get(i).citizen().equals(from)) {
                close.set(i, new Close(to, close.get(i).barely()));
                moved = true;
            }
        }
        for (int i = 0; i < visitors.size(); i++) {
            if (visitors.get(i).equals(from)) {
                visitors.set(i, to);
                moved = true;
            }
        }
        return moved;
    }

    /** Colonists gone for good: their numbers go to others. */
    boolean removeIf(java.util.function.Predicate<String> gone) {
        boolean removed = close.removeIf(one -> gone.test(one.citizen()));
        if (!citizen.isEmpty() && gone.test(citizen)) {
            citizen = "";
            removed = true;
        }
        return removed;
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", id);
        tag.putString("name", name);
        tag.putString("citizen", citizen);
        tag.putString("job", job);
        tag.putInt("born", born);
        tag.putInt("day", day);
        ListTag people = new ListTag();
        close.forEach(one -> {
            CompoundTag saved = new CompoundTag();
            saved.putString("citizen", one.citizen());
            saved.putBoolean("barely", one.barely());
            people.add(saved);
        });
        tag.put("close", people);
        tag.putBoolean("candle", candle);
        tag.putInt("visited", visited);
        ListTag came = new ListTag();
        visitors.forEach(one -> came.add(StringTag.valueOf(one)));
        tag.put("visitors", came);
        return tag;
    }

    static Departed load(CompoundTag tag) {
        Departed one = new Departed(tag.hasUUID("id") ? tag.getUUID("id") : UUID.randomUUID(), tag.getString("name"), tag.getString("citizen"),
                tag.getString("job"), number(tag, "born"), number(tag, "day"));
        tag.getList("close", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast)
                .forEach(close -> one.close.add(new Close(close.getString("citizen"), close.getBoolean("barely"))));
        one.candle = tag.getBoolean("candle");
        one.visited = number(tag, "visited");
        tag.getList("visitors", Tag.TAG_STRING).forEach(visitor -> one.visitors.add(visitor.getAsString()));
        return one;
    }

    private static int number(CompoundTag tag, String key) {
        return tag.contains(key, Tag.TAG_ANY_NUMERIC) ? tag.getInt(key) : -1;
    }

    /** Before format 3 of the calendar there were only names. */
    static CompoundTag named(String name) {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", UUID.randomUUID());
        tag.putString("name", name);
        return tag;
    }
}
