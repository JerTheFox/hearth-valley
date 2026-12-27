package me.bytefox.hearthvalley.gifts;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.data.DataVersions;
import me.bytefox.hearthvalley.data.OldKeys;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Gifts between colonists and players, saved with the world in {@code data/hearthvalley_gifts.dat}: on which days gifts
 * counted, what each player has learned of a colonist's tastes and what they brought that meant nothing to them. Keys {@code colonyId:citizenId:playerUuid}.
 */
public final class GiftData extends SavedData {
    public static final String NAME = "hearthvalley_gifts";
    static final int VERSION = 2;

    private final Map<String, List<Long>> counted = new HashMap<>();
    private final Map<String, Map<String, Taste>> known = new HashMap<>();
    /**
     * Each colonist's set of tastes once made, by {@code colony:citizen}: for which character and job, their own half
     * and the job's. Kept, so a changed tastes file or a new mod doesn't reshuffle anyone already living.
     */
    record Kept(String character, String job, Map<Taste, List<String>> own, Map<Taste, List<String>> work) {
    }

    private final Map<String, Kept> sets = new HashMap<>();
    /** What a player brought that wasn't in the colonist's set, a miss or a fair guess, by the same keys. */
    private final Map<String, java.util.Set<String>> missed = new HashMap<>();
    /** The day of the last birthday gift that counted double, by colonist and player. */
    private final Map<String, Long> birthdayGifts = new HashMap<>();
    /** The day the player last gave the colonist each thing, by the same keys: item id to day. */
    private final Map<String, Map<String, Long>> given = new HashMap<>();
    /** The day the colonist last told the player of something they can't stand, by the same keys. */
    private final Map<String, Long> dislikesTold = new HashMap<>();

    public static Factory<GiftData> factory() {
        return DataVersions.factory(NAME, VERSION, GiftData::new, GiftData::load,
                // 2: colonies are known by their dimension too.
                tag -> OldKeys.current().rename(tag, "birthdayGifts", "counted", "known", "missed", "sets"));
    }

    /** The day the player last gave the colonist this thing; null if not lately. */
    Long given(String key, String item) {
        return given.getOrDefault(key, Map.of()).get(item);
    }

    /** The player gave the colonist this thing; what was given before {@code since} is forgotten. */
    void given(String key, String item, long day, long since) {
        Map<String, Long> items = given.computeIfAbsent(key, k -> new HashMap<>());
        items.values().removeIf(at -> at < since || at > day);
        items.put(item, day);
        setDirty();
    }

    void forgetCounted(String key) {
        if (counted.remove(key) != null | given.remove(key) != null) {
            setDirty();
        }
    }

    /** Days on which gifts counted, oldest first. */
    List<Long> counted(String key) {
        return counted.computeIfAbsent(key, k -> new ArrayList<>());
    }

    /** Item id to taste, as the player has learned it. */
    public Map<String, Taste> known(String key) {
        return Map.copyOf(known.getOrDefault(key, Map.of()));
    }

    /** Whether the player learned what any colonist thinks of anything. */
    boolean learned(UUID player) {
        return known.entrySet().stream().anyMatch(one -> Citizens.isFor(one.getKey(), player) && !one.getValue().isEmpty());
    }

    /** Whether, of what the player gave lately, there is a thing its colonist loves. */
    boolean gaveLoved(UUID player) {
        return given.entrySet().stream().filter(one -> Citizens.isFor(one.getKey(), player))
                .anyMatch(one -> one.getValue().keySet().stream().anyMatch(item -> known(one.getKey()).get(item) == Taste.LOVE));
    }

    void learn(String key, String item, Taste taste) {
        known.computeIfAbsent(key, k -> new HashMap<>()).put(item, taste);
        setDirty();
    }

    java.util.Set<String> missed(String key) {
        return java.util.Set.copyOf(missed.getOrDefault(key, java.util.Set.of()));
    }

    Kept kept(String citizen) {
        return sets.get(citizen);
    }

    void keep(String citizen, Kept set) {
        sets.put(citizen, set);
        setDirty();
    }

    /** The set with others in the place of things that are gone: players forget those, and learn the new ones anew. */
    void mend(String citizen, Kept before, Kept after) {
        java.util.Set<String> was = things(before);
        java.util.Set<String> now = things(after);
        known.forEach((key, items) -> {
            if (Citizens.isAbout(key, citizen)) {
                items.keySet().removeIf(item -> was.contains(item) != now.contains(item));
            }
        });
        keep(citizen, after);
    }

    private static java.util.Set<String> things(Kept set) {
        java.util.Set<String> things = new java.util.HashSet<>();
        set.own().values().forEach(things::addAll);
        set.work().values().forEach(things::addAll);
        return things;
    }

    void forgetMissed(String key) {
        if (missed.remove(key) != null) {
            setDirty();
        }
    }

    void miss(String key, String item) {
        if (missed.computeIfAbsent(key, k -> new java.util.HashSet<>()).add(item)) {
            setDirty();
        }
    }

    Long birthdayGift(String key) {
        return birthdayGifts.get(key);
    }

    void birthdayGift(String key, long day) {
        birthdayGifts.put(key, day);
        setDirty();
    }

    Long dislikeTold(String key) {
        return dislikesTold.get(key);
    }

    void dislikeTold(String key, long day) {
        dislikesTold.put(key, day);
        setDirty();
    }

    void forgetDislikeTold(String key) {
        if (dislikesTold.remove(key) != null) {
            setDirty();
        }
    }

    void move(String from, String to) {
        if (Citizens.move(dislikesTold, from, to) | Citizens.move(given, from, to) | Citizens.move(birthdayGifts, from, to) | Citizens.move(counted, from, to)
                | Citizens.move(known, from, to) | Citizens.move(missed, from, to)
                | Citizens.move(sets, from, to)) {
            setDirty();
        }
    }

    void removeIf(Predicate<String> citizen) {
        Predicate<String> ofCitizen = key -> citizen.test(Citizens.citizenOf(key));
        if (dislikesTold.keySet().removeIf(ofCitizen) | given.keySet().removeIf(ofCitizen) | birthdayGifts.keySet().removeIf(ofCitizen) | counted.keySet().removeIf(ofCitizen)
                | known.keySet().removeIf(ofCitizen) | missed.keySet().removeIf(ofCitizen)
                | sets.keySet().removeIf(citizen)) {
            setDirty();
        }
    }

    private static GiftData load(CompoundTag tag) {
        GiftData data = new GiftData();
        CompoundTag birthdays = tag.getCompound("birthdayGifts");
        birthdays.getAllKeys().forEach(key -> data.birthdayGifts.put(key, birthdays.getLong(key)));
        // Not there in a world from before 0.4.1: nobody has told anything yet.
        CompoundTag told = tag.getCompound("dislikesTold");
        told.getAllKeys().forEach(key -> data.dislikesTold.put(key, told.getLong(key)));
        CompoundTag lately = tag.getCompound("given");
        for (String key : lately.getAllKeys()) {
            CompoundTag items = lately.getCompound(key);
            Map<String, Long> at = new HashMap<>();
            items.getAllKeys().forEach(item -> at.put(item, items.getLong(item)));
            data.given.put(key, at);
        }
        CompoundTag days = tag.getCompound("counted");
        for (String key : days.getAllKeys()) {
            List<Long> list = new ArrayList<>();
            for (long day : days.getLongArray(key)) {
                list.add(day);
            }
            data.counted.put(key, list);
        }
        CompoundTag learned = tag.getCompound("known");
        for (String key : learned.getAllKeys()) {
            CompoundTag items = learned.getCompound(key);
            Map<String, Taste> tastes = new HashMap<>();
            for (String item : items.getAllKeys()) {
                try {
                    tastes.put(item, Taste.valueOf(items.getString(item)));
                } catch (IllegalArgumentException ignored) {
                    // A taste this version doesn't know is dropped.
                }
            }
            data.known.put(key, tastes);
        }
        CompoundTag misses = tag.getCompound("missed");
        for (String key : misses.getAllKeys()) {
            java.util.Set<String> items = new java.util.HashSet<>();
            misses.getList(key, net.minecraft.nbt.Tag.TAG_STRING).forEach(item -> items.add(item.getAsString()));
            data.missed.put(key, items);
        }
        CompoundTag kept = tag.getCompound("sets");
        for (String key : kept.getAllKeys()) {
            CompoundTag one = kept.getCompound(key);
            data.sets.put(key, new Kept(one.getString("character"), one.getString("job"), tastes(one.getCompound("own")),
                    tastes(one.getCompound("work"))));
        }
        return data;
    }

    private static Map<Taste, List<String>> tastes(CompoundTag tag) {
        Map<Taste, List<String>> tastes = new java.util.EnumMap<>(Taste.class);
        for (Taste taste : Taste.values()) {
            List<String> ids = new ArrayList<>();
            tag.getList(taste.name(), net.minecraft.nbt.Tag.TAG_STRING).forEach(id -> ids.add(id.getAsString()));
            tastes.put(taste, ids);
        }
        return tastes;
    }

    private static CompoundTag tastes(Map<Taste, List<String>> tastes) {
        CompoundTag tag = new CompoundTag();
        tastes.forEach((taste, ids) -> {
            net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
            ids.forEach(id -> list.add(net.minecraft.nbt.StringTag.valueOf(id)));
            tag.put(taste.name(), list);
        });
        return tag;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        CompoundTag birthdays = new CompoundTag();
        birthdayGifts.forEach(birthdays::putLong);
        tag.put("birthdayGifts", birthdays);
        CompoundTag told = new CompoundTag();
        dislikesTold.forEach(told::putLong);
        tag.put("dislikesTold", told);
        CompoundTag lately = new CompoundTag();
        given.forEach((key, at) -> {
            CompoundTag items = new CompoundTag();
            at.forEach(items::putLong);
            lately.put(key, items);
        });
        tag.put("given", lately);
        CompoundTag days = new CompoundTag();
        counted.forEach((key, list) -> days.put(key, new LongArrayTag(list)));
        tag.put("counted", days);
        CompoundTag learned = new CompoundTag();
        known.forEach((key, tastes) -> {
            CompoundTag items = new CompoundTag();
            tastes.forEach((item, taste) -> items.putString(item, taste.name()));
            learned.put(key, items);
        });
        tag.put("known", learned);
        CompoundTag misses = new CompoundTag();
        missed.forEach((key, items) -> {
            net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
            items.forEach(item -> list.add(net.minecraft.nbt.StringTag.valueOf(item)));
            misses.put(key, list);
        });
        tag.put("missed", misses);
        CompoundTag kept = new CompoundTag();
        sets.forEach((key, set) -> {
            CompoundTag one = new CompoundTag();
            one.putString("character", set.character());
            one.putString("job", set.job());
            one.put("own", tastes(set.own()));
            one.put("work", tastes(set.work()));
            kept.put(key, one);
        });
        tag.put("sets", kept);
        return DataVersions.stamp(tag, VERSION);
    }
}
