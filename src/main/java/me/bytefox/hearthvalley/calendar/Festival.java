package me.bytefox.hearthvalley.calendar;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;

import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

/** What has happened on a colony's holiday so far, saved with its calendar; the next holiday starts afresh. */
final class Festival {
    /** Stands for a colonist who is gone, whatever their number was. */
    private static final String GONE = "gone";

    /** The calendar day it is on. */
    final int day;
    /** Who has heard the bell. */
    final Set<UUID> told = new HashSet<>();
    /** Whom each player brought one of the day's treats, by {@link me.bytefox.hearthvalley.colony.Citizens#key}. */
    final Map<UUID, Set<String>> treated = new HashMap<>();
    /** The Flower Festival's bouquet of each mayor. */
    final Map<UUID, Bouquet> bouquets = new HashMap<>();

    /** Whom the holiday points out to all the mayors, at the Summer Fair the nominees; empty before it is first looked at. */
    final List<Nominee> nominees = new ArrayList<>();
    /** And to each mayor alone; see {@link DayList}. */
    private final Map<UUID, List<Nominee>> lists = new HashMap<>();
    /** Whom a mayor named Craftsperson of the Year; null until one has. */
    Winner winner;

    /** A colonist on the day's list, by {@link me.bytefox.hearthvalley.colony.Citizens#key}, and what for. */
    record Nominee(String citizen, String kind) {
        private Nominee renamed(java.util.function.UnaryOperator<String> name) {
            return new Nominee(name.apply(citizen), kind);
        }

        private static ListTag save(List<Nominee> people) {
            ListTag tag = new ListTag();
            people.forEach(one -> {
                CompoundTag saved = new CompoundTag();
                saved.putString("citizen", one.citizen());
                saved.putString("kind", one.kind());
                tag.add(saved);
            });
            return tag;
        }

        private static List<Nominee> load(ListTag tag) {
            return tag.stream().map(CompoundTag.class::cast).map(one -> new Nominee(one.getString("citizen"), one.getString("kind"))).toList();
        }
    }

    /** The fair's winner, named as they were that day. */
    record Winner(String citizen, String name) {
    }

    /**
     * A bouquet from one colonist to another, by {@link me.bytefox.hearthvalley.colony.Citizens#key}, and whether it was
     * brought; {@code id} is on the item too, see {@link HolidayNote}.
     */
    record Bouquet(UUID id, String from, String to, String kind, boolean delivered) {
        /** Whether it brought these two together, whichever sent it. */
        boolean brought(String one, String other) {
            return delivered && (from.equals(one) && to.equals(other) || from.equals(other) && to.equals(one));
        }

        private Bouquet renamed(java.util.function.UnaryOperator<String> name) {
            return new Bouquet(id, name.apply(from), name.apply(to), kind, delivered);
        }
    }

    /** The time of day of this holiday's evening, -1 before {@link Evenings} has looked, and whether it has come. */
    int evening = -1;
    boolean evened;
    /**
     * What the holiday itself keeps, with its id and the version of its own format; {@link #own} reads and writes it. A
     * colonist in it by {@link me.bytefox.hearthvalley.colony.Citizens#key} is followed like anywhere else: under another
     * number once brought back, and once gone for good a name nobody has, or no entry if it was under their key.
     */
    private final CompoundTag own = new CompoundTag();
    /** Whether the log has told that it can't be read. */
    private boolean unread;

    Festival(int day) {
        this.day = day;
    }

    /** The day's list of this mayor, or of the whole colony for null. */
    List<Nominee> list(UUID mayor) {
        return mayor == null ? nominees : lists.getOrDefault(mayor, List.of());
    }

    void list(UUID mayor, List<Nominee> people) {
        if (mayor == null) {
            nominees.clear();
            nominees.addAll(people);
        } else {
            lists.put(mayor, List.copyOf(people));
        }
    }

    /** Reads what a holiday keeps, as that version of it wrote it; an older one it brings up to date itself. */
    interface Own<T> {
        T read(int version, CompoundTag data);
    }

    /**
     * What the holiday has kept today; empty if nothing, and also for another holiday's, one of a newer version or one that
     * can't be read: the holiday goes on as if it had just begun, and what is there stays until it keeps something again.
     *
     * @param version the newest the holiday knows
     */
    <T> Optional<T> own(String holiday, int version, Own<T> own) {
        CompoundTag data = this.own.getCompound("data");
        int from = this.own.getInt("version");
        if (this.own.isEmpty()) {
            return Optional.empty();
        }
        String why = "it is not known here";
        if (this.own.getString("holiday").equals(holiday) && from >= 1 && from <= version) {
            try {
                return Optional.ofNullable(own.read(from, data.copy()));
            } catch (RuntimeException e) {
                why = e.toString();
            }
        }
        if (!unread) {
            unread = true;
            HearthValley.LOGGER.warn("What {} kept on calendar day {} (by {}, format {}, this one reads {}) can't be read: {}", holiday, day,
                    this.own.getString("holiday"), from, version, why);
        }
        return Optional.empty();
    }

    /** What a holiday keeps of each mayor, under their id: for its {@link #own} data. */
    static <T> CompoundTag byMayor(Map<UUID, T> all, Function<T, Tag> save) {
        CompoundTag tag = new CompoundTag();
        all.forEach((mayor, one) -> tag.put(mayor.toString(), save.apply(one)));
        return tag;
    }

    /** The same read, {@code load} taking a mayor's from the tag by their id. */
    static <T> Map<UUID, T> byMayor(CompoundTag tag, BiFunction<CompoundTag, String, T> load) {
        Map<UUID, T> all = new LinkedHashMap<>();
        tag.getAllKeys().forEach(mayor -> all.put(UUID.fromString(mayor), load.apply(tag, mayor)));
        return all;
    }

    /** Where a holiday's block stands; null is left out. */
    static void place(CompoundTag tag, GlobalPos at) {
        if (at != null) {
            tag.put("at", GlobalPos.CODEC.encodeStart(NbtOps.INSTANCE, at).getOrThrow());
        }
    }

    /** The same read, null if there is none. */
    static GlobalPos place(CompoundTag tag) {
        return GlobalPos.CODEC.parse(NbtOps.INSTANCE, tag.get("at")).result().orElse(null);
    }

    /** Whether it is this holiday that has kept something. */
    boolean keeps(String holiday) {
        return own.getString("holiday").equals(holiday);
    }

    /** Keeps this instead of whatever the holiday had. */
    void own(String holiday, int version, CompoundTag data) {
        own.putString("holiday", holiday);
        own.putInt("version", version);
        own.put("data", data.copy());
        unread = false;
    }

    /** A colonist brought back under another number. Returns whether they had a part in the day. */
    boolean move(String from, String to) {
        boolean moved = false;
        for (Set<String> people : treated.values()) {
            if (people.remove(from)) {
                people.add(to);
                moved = true;
            }
        }
        java.util.function.UnaryOperator<String> name = key -> key.equals(from) ? to : key;
        return rename(name) | rename(own, name) || moved;
    }

    private boolean rename(java.util.function.UnaryOperator<String> name) {
        Map<UUID, Bouquet> before = Map.copyOf(bouquets);
        bouquets.replaceAll((player, bouquet) -> bouquet.renamed(name));
        List<Nominee> nomineesBefore = List.copyOf(nominees);
        nominees.replaceAll(one -> one.renamed(name));
        Map<UUID, List<Nominee>> listsBefore = Map.copyOf(lists);
        lists.replaceAll((player, people) -> people.stream().map(one -> one.renamed(name)).toList());
        Winner winnerBefore = winner;
        winner = winner == null ? null : new Winner(name.apply(winner.citizen()), winner.name());
        return !before.equals(bouquets) || !nomineesBefore.equals(nominees) || !listsBefore.equals(lists)
                || !java.util.Objects.equals(winnerBefore, winner);
    }

    /** Colonists gone for good: the treats and bouquets they had stay counted, their numbers are free. */
    boolean removeIf(Predicate<String> citizen) {
        boolean removed = false;
        for (Set<String> people : treated.values()) {
            for (String key : Set.copyOf(people)) {
                if (!key.startsWith(GONE) && citizen.test(key)) {
                    people.remove(key);
                    int free = 0;
                    while (!people.add(GONE + free)) {
                        free++;
                    }
                    removed = true;
                }
            }
        }
        java.util.function.UnaryOperator<String> name = key -> !key.startsWith(GONE) && citizen.test(key) ? GONE : key;
        return rename(name) | rename(own, name) || removed;
    }

    /** What a player gave, as the game saves it: nothing in it is a colonist's key, whatever is written there. */
    static final String GIFT = "present";

    /** Every colonist's key in the tag, however deep, but for a {@link #GIFT}. */
    private static boolean rename(Tag tag, java.util.function.UnaryOperator<String> name) {
        boolean renamed = false;
        if (tag instanceof CompoundTag compound) {
            for (String key : Set.copyOf(compound.getAllKeys())) {
                if (key.equals(GIFT)) {
                    continue;
                }
                Tag value = compound.get(key);
                String to = renamed(key, name);
                String text = value instanceof StringTag ? renamed(value.getAsString(), name) : null;
                if (text != null) {
                    value = StringTag.valueOf(text);
                    compound.put(key, value);
                }
                renamed |= text != null || rename(value, name);
                if (to != null) {
                    compound.remove(key);
                    if (!to.equals(GONE)) {
                        compound.put(to, value);
                    }
                    renamed = true;
                }
            }
        } else if (tag instanceof ListTag list) {
            for (int i = 0; i < list.size(); i++) {
                String text = list.get(i) instanceof StringTag ? renamed(list.getString(i), name) : null;
                if (text != null) {
                    list.set(i, StringTag.valueOf(text));
                }
                renamed |= text != null || rename(list.get(i), name);
            }
        }
        return renamed;
    }

    /** The new name of a colonist's key; null for anything else, or if it stays. */
    private static String renamed(String text, java.util.function.UnaryOperator<String> name) {
        String to = me.bytefox.hearthvalley.colony.Citizens.isKey(text) ? name.apply(text) : text;
        return to.equals(text) ? null : to;
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("day", day);
        ListTag toldTag = new ListTag();
        told.forEach(player -> toldTag.add(NbtUtils.createUUID(player)));
        tag.put("told", toldTag);
        CompoundTag treatedTag = new CompoundTag();
        treated.forEach((player, people) -> {
            ListTag names = new ListTag();
            people.forEach(key -> names.add(StringTag.valueOf(key)));
            treatedTag.put(player.toString(), names);
        });
        tag.put("treated", treatedTag);
        CompoundTag bouquetTag = new CompoundTag();
        bouquets.forEach((player, bouquet) -> {
            CompoundTag one = new CompoundTag();
            one.putUUID("id", bouquet.id());
            one.putString("from", bouquet.from());
            one.putString("to", bouquet.to());
            one.putString("kind", bouquet.kind());
            one.putBoolean("delivered", bouquet.delivered());
            bouquetTag.put(player.toString(), one);
        });
        tag.put("bouquets", bouquetTag);
        tag.put("nominees", Nominee.save(nominees));
        CompoundTag listsTag = new CompoundTag();
        lists.forEach((player, people) -> listsTag.put(player.toString(), Nominee.save(people)));
        if (!listsTag.isEmpty()) {
            tag.put("lists", listsTag);
        }
        if (evening >= 0) {
            tag.putInt("evening", evening);
            tag.putBoolean("evened", evened);
        }
        if (!own.isEmpty()) {
            tag.put("own", own.copy());
        }
        if (winner != null) {
            CompoundTag one = new CompoundTag();
            one.putString("citizen", winner.citizen());
            one.putString("name", winner.name());
            tag.put("winner", one);
        }
        return tag;
    }

    /** One of its parts that can't be read is left out, with a line in the log: the rest of the day and the calendar stay. */
    static Festival load(CompoundTag tag) {
        Festival festival = new Festival(tag.getInt("day"));
        if (tag.contains("evening", Tag.TAG_ANY_NUMERIC)) {
            festival.evening = tag.getInt("evening");
            festival.evened = tag.getBoolean("evened");
        }
        festival.own.merge(tag.getCompound("own"));
        for (Tag player : tag.getList("told", Tag.TAG_INT_ARRAY)) {
            festival.part("told", () -> festival.told.add(NbtUtils.loadUUID(player)));
        }
        CompoundTag treated = tag.getCompound("treated");
        for (String player : treated.getAllKeys()) {
            Set<String> people = new HashSet<>();
            treated.getList(player, Tag.TAG_STRING).forEach(key -> people.add(key.getAsString()));
            festival.part("treated", () -> festival.treated.put(UUID.fromString(player), people));
        }
        CompoundTag bouquets = tag.getCompound("bouquets");
        for (String player : bouquets.getAllKeys()) {
            CompoundTag one = bouquets.getCompound(player);
            // One taken before bouquets were things has no item: its giver makes one.
            UUID id = one.hasUUID("id") ? one.getUUID("id") : UUID.randomUUID();
            festival.part("bouquets", () -> festival.bouquets.put(UUID.fromString(player), new Bouquet(id, one.getString("from"), one.getString("to"),
                    one.getString("kind"), one.getBoolean("delivered"))));
        }
        festival.nominees.addAll(Nominee.load(tag.getList("nominees", Tag.TAG_COMPOUND)));
        CompoundTag lists = tag.getCompound("lists");
        for (String player : lists.getAllKeys()) {
            festival.part("lists", () -> festival.lists.put(UUID.fromString(player), Nominee.load(lists.getList(player, Tag.TAG_COMPOUND))));
        }
        if (tag.contains("winner")) {
            CompoundTag one = tag.getCompound("winner");
            festival.winner = new Winner(one.getString("citizen"), one.getString("name"));
        }
        return festival;
    }

    private void part(String name, Runnable read) {
        try {
            read.run();
        } catch (RuntimeException e) {
            HearthValley.LOGGER.warn("Part of the holiday of calendar day {} can't be read and is left out: {}, {}", day, name, e.toString());
        }
    }
}
