package me.bytefox.hearthvalley.calendar;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.data.DataVersions;
import me.bytefox.hearthvalley.data.OldKeys;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * The colonies' calendars, saved with the world in {@code data/hearthvalley_calendar.dat}: each colony's day, whether
 * anyone in it has died (for the Night of Remembrance), each colonist's birthday, which players know it and the year
 * each player last wished them a happy birthday. Server thread only.
 */
public final class CalendarData extends SavedData {
    public static final String NAME = "hearthvalley_calendar";
    /** Format of the saved file; raise it with a migration step in {@link #factory}. */
    static final int VERSION = 3;

    /** What a year is saved under: {@code year3}, so it never looks like a key of a colony without its dimension. */
    private static final String YEAR = "year";

    /** How a colony's calendar goes. */
    static final class Clock {
        /** The colony's calendar day, -1 before the first. */
        int day = -1;
        /** The mod's day the calendar day last passed on. */
        long countedOn = -1;
        /** The mod's day {@link #near} is counted for, and the ticks members spent in the colony on it. */
        long nearOn = -1;
        long near;
        /** Whether anyone in the colony has died. */
        boolean died;
        /** The calendar year {@link #year} counts, and the one before it, whole. */
        int yearOf;
        Tally year = new Tally();
        Tally last = new Tally();
        /** The colonists who died, oldest first: the last {@link #DEPARTED}, and whoever has a candle. */
        final java.util.List<Departed> departed = new java.util.ArrayList<>();
        /** Where the candles for them stand, in whatever dimension. */
        final Map<GlobalPos, StandingCandle> candles = new java.util.LinkedHashMap<>();
        /** Candles a mayor changed for another or lost: found in a chest one day, they no longer stand for anybody. */
        final Set<java.util.UUID> spent = new java.util.LinkedHashSet<>();
        /** The holiday kept in the colony last, today's while it lasts. */
        Festival festival = new Festival(-1);
        /** What the mayors did on the holidays of the past years. */
        Chronicle chronicle = new Chronicle();
        /** The titles the holidays gave, by title; see {@link Honors}. */
        final Map<String, java.util.List<Honors.Honor>> honors = new java.util.TreeMap<>();
    }

    /** A candle that stands in the world: whose it is, by {@link Departed#id}, and which one, by {@link HolidayNote#id}. */
    record StandingCandle(java.util.UUID departed, java.util.UUID note) {
    }

    /** What happened in a colony in a calendar year. */
    static final class Tally {
        int arrived;
        int born;
        int died;
        int birthdays;
        int holidays;

        CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("arrived", arrived);
            tag.putInt("born", born);
            tag.putInt("died", died);
            tag.putInt("birthdays", birthdays);
            tag.putInt("holidays", holidays);
            return tag;
        }

        static Tally load(CompoundTag tag) {
            Tally tally = new Tally();
            tally.arrived = tag.getInt("arrived");
            tally.born = tag.getInt("born");
            tally.died = tag.getInt("died");
            tally.birthdays = tag.getInt("birthdays");
            tally.holidays = tag.getInt("holidays");
            return tally;
        }
    }

    /**
     * The calendar day a colonist came to live in the colony, or grew up in it.
     *
     * @param guessed from a world where it wasn't kept yet: about that day
     */
    record Settled(int day, boolean grown, boolean guessed) {
        private CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("day", day);
            tag.putBoolean("grown", grown);
            tag.putBoolean("guessed", guessed);
            return tag;
        }

        private static Settled load(CompoundTag tag) {
            return new Settled(tag.getInt("day"), tag.getBoolean("grown"), tag.getBoolean("guessed"));
        }
    }

    /** The departed a colony remembers by name on the Night of Remembrance. */
    static final int DEPARTED = 30;

    private final Map<ColonyKey, Clock> clocks = new HashMap<>();
    /** Day of the year of each colonist's birthday, by {@code colony:citizen}. */
    private final Map<String, Integer> births = new HashMap<>();
    /** Since when colonists live here as grown-ups, by {@code colony:citizen}; nothing for those here from the start. */
    private final Map<String, Settled> settled = new HashMap<>();
    /** Who knows whose birthday: {@code colony:citizen:player}. */
    private final Set<String> known = new HashSet<>();
    /** The calendar year each player last wished the colonist a happy birthday, by {@code colony:citizen:player}. */
    private final Map<String, Integer> greeted = new HashMap<>();
    /** How many birthdays each player wished well in a calendar year, by {@code colony:player}: this year and the last. */
    private final Map<String, Map<Integer, Integer>> wished = new HashMap<>();

    public static Factory<CalendarData> factory() {
        return DataVersions.factory(NAME, VERSION, CalendarData::new, CalendarData::load,
                // 2: colonies are known by their dimension too.
                CalendarData::withDimensions,
                // 3: the departed are more than names.
                CalendarData::withDeparted);
    }

    Clock clock(ColonyKey colony) {
        return clocks.computeIfAbsent(colony, id -> new Clock());
    }

    Clock existing(ColonyKey colony) {
        return clocks.get(colony);
    }

    /** The candle there is gone; whose colony's it was, empty if there was none. */
    java.util.Optional<ColonyKey> withoutCandle(GlobalPos at) {
        for (Map.Entry<ColonyKey, Clock> one : clocks.entrySet()) {
            if (one.getValue().candles.remove(at) != null) {
                setDirty();
                return java.util.Optional.of(one.getKey());
            }
        }
        return java.util.Optional.empty();
    }

    Integer birth(String citizen) {
        return births.get(citizen);
    }

    void birth(String citizen, int dayOfYear) {
        births.put(citizen, dayOfYear);
        setDirty();
    }

    Settled settled(String citizen) {
        return settled.get(citizen);
    }

    void settled(String citizen, Settled since) {
        settled.put(citizen, since);
        setDirty();
    }

    /** Since when the colony's colonists live here, the dead whose data waits among them; by {@code colony:citizen}. */
    Map<String, Settled> settled(ColonyKey colony) {
        Map<String, Settled> theirs = new HashMap<>();
        settled.forEach((key, since) -> {
            if (Citizens.isIn(key, colony)) {
                theirs.put(key, since);
            }
        });
        return theirs;
    }

    /** The birthdays taken in a colony. */
    Set<Integer> births(ColonyKey colony) {
        Set<Integer> taken = new HashSet<>();
        births.forEach((key, day) -> {
            if (Citizens.isIn(key, colony)) {
                taken.add(day);
            }
        });
        return taken;
    }

    boolean knows(String citizenPlayer) {
        return known.contains(citizenPlayer);
    }

    /** Whether the player learned it just now. */
    boolean learn(String citizenPlayer) {
        if (known.add(citizenPlayer)) {
            setDirty();
            return true;
        }
        return false;
    }

    Integer greeted(String citizenPlayer) {
        return greeted.get(citizenPlayer);
    }

    /** Whether the player ever wished anyone a happy birthday. */
    boolean wished(UUID player) {
        return wished.keySet().stream().anyMatch(key -> Citizens.isFor(key, player));
    }

    void greet(String citizenPlayer, int year) {
        greeted.put(citizenPlayer, year);
        wish(citizenPlayer, year);
        setDirty();
    }

    /** One more wish in the year; the years before the last are let go. */
    private void wish(String citizenPlayer, int year) {
        Map<Integer, Integer> years = wished.computeIfAbsent(Citizens.withoutCitizen(citizenPlayer), key -> new HashMap<>());
        years.merge(year, 1, Integer::sum);
        years.keySet().removeIf(past -> past < year - 1);
    }

    /** How many birthdays in a colony a player wished well in a calendar year, this one or the last. */
    int wished(ColonyKey colony, java.util.UUID player, int year) {
        return wished.getOrDefault(Citizens.key(colony.toString(), player), Map.of()).getOrDefault(year, 0);
    }

    /** A deleted colony: its clock and its colonists' birthdays go, as its id may go to a new colony. */
    void forget(ColonyKey colony) {
        boolean gone = clocks.remove(colony) != null | births.keySet().removeIf(key -> Citizens.isIn(key, colony))
                | settled.keySet().removeIf(key -> Citizens.isIn(key, colony))
                | known.removeIf(key -> Citizens.isIn(key, colony)) | greeted.keySet().removeIf(key -> Citizens.isIn(key, colony))
                | wished.keySet().removeIf(key -> Citizens.isIn(key, colony));
        if (gone) {
            setDirty();
        }
    }

    /** A colonist brought back, or a dead one's data parked under a free key. */
    void move(String from, String to) {
        if (from.equals(to)) {
            return;
        }
        // Whoever is brought back may have been taken for somebody new under the new key.
        boolean moved = settled.remove(to) != null | Citizens.move(settled, from, to);
        moved |= Citizens.move(births, from, to) | Citizens.move(greeted, from, to);
        for (String key : Set.copyOf(known)) {
            if (Citizens.isAbout(key, from)) {
                known.remove(key);
                known.add(Citizens.moved(key, from, to));
                moved = true;
            }
        }
        for (Clock clock : clocks.values()) {
            moved |= clock.festival.move(from, to);
            for (Departed departed : clock.departed) {
                moved |= departed.move(from, to);
            }
            for (java.util.List<Honors.Honor> honors : clock.honors.values()) {
                for (int i = 0; i < honors.size(); i++) {
                    if (honors.get(i).citizen().equals(from)) {
                        honors.set(i, new Honors.Honor(to, honors.get(i).day(), honors.get(i).days()));
                        moved = true;
                    }
                }
            }
        }
        if (moved) {
            setDirty();
        }
    }

    /** Drops what is kept for colonists gone for good. */
    void removeIf(Predicate<String> citizen) {
        boolean removed = births.keySet().removeIf(citizen) | settled.keySet().removeIf(citizen)
                | greeted.keySet().removeIf(key -> citizen.test(Citizens.citizenOf(key)))
                | known.removeIf(key -> citizen.test(Citizens.citizenOf(key)));
        for (Clock clock : clocks.values()) {
            removed |= clock.festival.removeIf(citizen);
            for (Departed departed : clock.departed) {
                removed |= departed.removeIf(citizen);
            }
            for (java.util.List<Honors.Honor> honors : clock.honors.values()) {
                removed |= honors.removeIf(honor -> citizen.test(honor.citizen()));
            }
        }
        if (removed) {
            setDirty();
        }
    }

    private static void withDimensions(CompoundTag tag) {
        OldKeys keys = OldKeys.current();
        keys.rename(tag, "colonies", "births", "greeted");
        keys.renameList(tag, "known");
    }

    private static void withDeparted(CompoundTag tag) {
        CompoundTag colonies = tag.getCompound("colonies");
        for (String key : colonies.getAllKeys()) {
            CompoundTag colony = colonies.getCompound(key);
            ListTag departed = new ListTag();
            colony.getList("departed", Tag.TAG_STRING).forEach(name -> departed.add(Departed.named(name.getAsString())));
            colony.put("departed", departed);
        }
    }

    private static CalendarData load(CompoundTag tag) {
        CalendarData data = new CalendarData();
        CompoundTag colonies = tag.getCompound("colonies");
        for (String key : colonies.getAllKeys()) {
            CompoundTag saved = colonies.getCompound(key);
            Clock clock = new Clock();
            clock.day = saved.getInt("day");
            clock.countedOn = saved.getLong("countedOn");
            clock.nearOn = saved.getLong("nearOn");
            clock.near = saved.getLong("near");
            clock.died = saved.getBoolean("died");
            clock.yearOf = saved.getInt("yearOf");
            clock.year = Tally.load(saved.getCompound("year"));
            clock.last = Tally.load(saved.getCompound("last"));
            saved.getList("departed", Tag.TAG_COMPOUND).forEach(one -> clock.departed.add(Departed.load((CompoundTag) one)));
            for (Tag one : saved.getList("candles", Tag.TAG_COMPOUND)) {
                CompoundTag candle = (CompoundTag) one;
                GlobalPos.CODEC.parse(net.minecraft.nbt.NbtOps.INSTANCE, candle.get("at")).result()
                        .filter(at -> candle.hasUUID("departed") && candle.hasUUID("note"))
                        .ifPresent(at -> clock.candles.put(at, new StandingCandle(candle.getUUID("departed"), candle.getUUID("note"))));
            }
            saved.getList("spent", Tag.TAG_INT_ARRAY).forEach(one -> clock.spent.add(net.minecraft.nbt.NbtUtils.loadUUID(one)));
            if (saved.contains("festival")) {
                clock.festival = Festival.load(saved.getCompound("festival"));
            }
            clock.chronicle = Chronicle.load(saved.getList("chronicle", Tag.TAG_COMPOUND));
            CompoundTag honors = saved.getCompound("honors");
            honors.getAllKeys().forEach(title -> {
                // One title used to have one holder, not in a list.
                java.util.List<Tag> holders = honors.get(title) instanceof ListTag list ? list : java.util.List.of(honors.get(title));
                holders.stream().filter(CompoundTag.class::isInstance).map(CompoundTag.class::cast).forEach(one -> clock.honors.computeIfAbsent(title, id -> new java.util.ArrayList<>())
                        .add(new Honors.Honor(one.getString("citizen"), one.getInt("day"), one.getInt("days"))));
            });
            data.clocks.put(ColonyKey.parse(key), clock);
        }
        CompoundTag births = tag.getCompound("births");
        births.getAllKeys().forEach(key -> data.births.put(key, births.getInt(key)));
        // Not kept before Founding Day had newcomers to help.
        CompoundTag settled = tag.getCompound("settled");
        settled.getAllKeys().forEach(key -> data.settled.put(key, Settled.load(settled.getCompound(key))));
        tag.getList("known", Tag.TAG_STRING).forEach(known -> data.known.add(known.getAsString()));
        CompoundTag greeted = tag.getCompound("greeted");
        greeted.getAllKeys().forEach(key -> data.greeted.put(key, greeted.getInt(key)));
        if (tag.contains("wished")) {
            CompoundTag wished = tag.getCompound("wished");
            for (String key : wished.getAllKeys()) {
                CompoundTag years = wished.getCompound(key);
                Map<Integer, Integer> counts = new HashMap<>();
                years.getAllKeys().forEach(year -> counts.put(Integer.parseInt(year.substring(YEAR.length())), years.getInt(year)));
                data.wished.put(key, counts);
            }
        } else {
            // Before 0.4.1 only the last wish to each colonist was kept: what is known of the years is in those.
            data.greeted.forEach(data::wish);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag colonies = new CompoundTag();
        clocks.forEach((id, clock) -> {
            CompoundTag saved = new CompoundTag();
            saved.putInt("day", clock.day);
            saved.putLong("countedOn", clock.countedOn);
            saved.putLong("nearOn", clock.nearOn);
            saved.putLong("near", clock.near);
            saved.putBoolean("died", clock.died);
            saved.putInt("yearOf", clock.yearOf);
            saved.put("year", clock.year.save());
            saved.put("last", clock.last.save());
            ListTag departedTag = new ListTag();
            clock.departed.forEach(one -> departedTag.add(one.save()));
            saved.put("departed", departedTag);
            ListTag candles = new ListTag();
            clock.candles.forEach((at, candle) -> {
                CompoundTag one = new CompoundTag();
                one.put("at", GlobalPos.CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, at).getOrThrow());
                one.putUUID("departed", candle.departed());
                one.putUUID("note", candle.note());
                candles.add(one);
            });
            saved.put("candles", candles);
            ListTag spent = new ListTag();
            clock.spent.forEach(one -> spent.add(net.minecraft.nbt.NbtUtils.createUUID(one)));
            saved.put("spent", spent);
            if (clock.festival.day >= 0) {
                saved.put("festival", clock.festival.save());
            }
            saved.put("chronicle", clock.chronicle.save());
            CompoundTag honors = new CompoundTag();
            clock.honors.forEach((title, holders) -> {
                ListTag list = new ListTag();
                holders.forEach(honor -> {
                    CompoundTag one = new CompoundTag();
                    one.putString("citizen", honor.citizen());
                    one.putInt("day", honor.day());
                    one.putInt("days", honor.days());
                    list.add(one);
                });
                honors.put(title, list);
            });
            saved.put("honors", honors);
            colonies.put(id.toString(), saved);
        });
        tag.put("colonies", colonies);
        CompoundTag birthTag = new CompoundTag();
        births.forEach(birthTag::putInt);
        tag.put("births", birthTag);
        CompoundTag settledTag = new CompoundTag();
        settled.forEach((key, since) -> settledTag.put(key, since.save()));
        if (!settledTag.isEmpty()) {
            tag.put("settled", settledTag);
        }
        ListTag knownTag = new ListTag();
        known.forEach(key -> knownTag.add(StringTag.valueOf(key)));
        tag.put("known", knownTag);
        CompoundTag greetedTag = new CompoundTag();
        greeted.forEach(greetedTag::putInt);
        tag.put("greeted", greetedTag);
        CompoundTag wishedTag = new CompoundTag();
        wished.forEach((key, years) -> {
            CompoundTag counts = new CompoundTag();
            years.forEach((year, count) -> counts.putInt(YEAR + year, count));
            wishedTag.put(key, counts);
        });
        tag.put("wished", wishedTag);
        return DataVersions.stamp(tag, VERSION);
    }
}
