package me.bytefox.hearthvalley.gifts;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.content.ContentLibrary;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

/**
 * What colonists think of gifts, from {@code content/gifts.json}, as in Stardew Valley: each colonist has a set of
 * their own (sizes by taste), picked from the lists by their id, so it stays the same and every colonist is a little
 * different. Half of each taste comes from their job; the other half (their character's lists, everyone's, the items
 * that are always there and their odd love) is picked without the job, so a new job changes only the job's half.
 * Anything outside the set means nothing to them, unless their job's or character's lists love or like it: a fair guess
 * ({@link #fits}). Only items the game has are picked.
 */
public final class GiftTastes {
    public static final String FILE = "gifts.json";
    /**
     * Tastes for other mods' items, a file a mod ({@code content/gifts/<mod>.json}), each read only where its mod is
     * installed: its lists go after the main file's.
     */
    public static final List<String> INTEGRATIONS = List.of("gifts/farmersdelight.json", "gifts/tide.json", "gifts/create.json",
            "gifts/mekanism.json", "gifts/ae2.json", "gifts/spectrum.json", "gifts/quark.json", "gifts/supplementaries.json",
            "gifts/handcrafted.json", "gifts/naturalist.json", "gifts/immersive_melodies.json", "gifts/comforts.json",
            "gifts/croptopia.json", "gifts/aquaculture.json", "gifts/aether.json", "gifts/twilightforest.json", "gifts/biomesoplenty.json",
            "gifts/ars_nouveau.json", "gifts/irons_spellbooks.json", "gifts/immersiveengineering.json", "gifts/productivebees.json");

    /** When neither the server's file nor the mod's own can be read: nobody wants anything. */
    public static final GiftTastes NONE = new GiftTastes(Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), List.of(), List.of());

    private final Map<Taste, Integer> sizes;
    private final Map<Taste, List<String>> everyone;
    private final Map<String, Map<Taste, List<String>>> characters;
    private final Map<String, Map<Taste, List<String>>> jobs;
    /** Item id to the taste each character has for it ("default" for the rest). */
    private final Map<String, Map<String, Taste>> always;
    private final List<String> oddLoves;
    /** What anyone is glad of on their birthday, whatever they think of it on other days. */
    private final List<String> birthday;

    private GiftTastes(Map<Taste, Integer> sizes, Map<Taste, List<String>> everyone, Map<String, Map<Taste, List<String>>> characters,
                       Map<String, Map<Taste, List<String>>> jobs, Map<String, Map<String, Taste>> always, List<String> oddLoves,
                       List<String> birthday) {
        this.sizes = sizes;
        this.everyone = everyone;
        this.characters = characters;
        this.jobs = jobs;
        this.always = always;
        this.oddLoves = oddLoves;
        this.birthday = birthday;
    }

    /** The mod a tastes file of another mod is for ({@code "mod"} in it), or "" if it can't be read. */
    public static String modOf(String json) {
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            return root.has("mod") ? root.get("mod").getAsString() : "";
        } catch (RuntimeException e) {
            return "";
        }
    }

    /** The table with other mods' files added, each one's lists after the main file's; a broken one is left out. */
    public static GiftTastes parse(String json, List<String> integrations) {
        GiftTastes base = parse(json);
        if (base == NONE || integrations.isEmpty()) {
            return base;
        }
        Map<Taste, List<String>> everyone = new EnumMap<>(Taste.class);
        base.everyone.forEach((taste, ids) -> everyone.put(taste, new ArrayList<>(ids)));
        Map<String, Map<Taste, List<String>>> characters = deepCopy(base.characters);
        Map<String, Map<Taste, List<String>>> jobs = deepCopy(base.jobs);
        List<String> odd = new ArrayList<>(base.oddLoves);
        for (String extra : integrations) {
            try {
                JsonObject root = JsonParser.parseString(extra).getAsJsonObject();
                merge(everyone, lists(root.getAsJsonObject("everyone")));
                groups(root, "characters").forEach((name, lists) -> merge(characters.computeIfAbsent(name, k -> new EnumMap<>(Taste.class)), lists));
                groups(root, "jobs").forEach((name, lists) -> merge(jobs.computeIfAbsent(name, k -> new EnumMap<>(Taste.class)), lists));
                if (root.has("oddLoves")) {
                    root.getAsJsonArray("oddLoves").forEach(id -> odd.add(id.getAsString()));
                }
            } catch (RuntimeException e) {
                HearthValley.LOGGER.warn("A tastes file for {} can't be read and is left out: {}", modOf(extra), e.toString());
            }
        }
        return new GiftTastes(base.sizes, everyone, characters, jobs, base.always, List.copyOf(odd), base.birthday);
    }

    private static Map<String, Map<Taste, List<String>>> deepCopy(Map<String, Map<Taste, List<String>>> groups) {
        Map<String, Map<Taste, List<String>>> copy = new HashMap<>();
        groups.forEach((name, lists) -> {
            Map<Taste, List<String>> inner = new EnumMap<>(Taste.class);
            lists.forEach((taste, ids) -> inner.put(taste, new ArrayList<>(ids)));
            copy.put(name, inner);
        });
        return copy;
    }

    private static void merge(Map<Taste, List<String>> into, Map<Taste, List<String>> extra) {
        extra.forEach((taste, ids) -> into.computeIfAbsent(taste, k -> new ArrayList<>()).addAll(ids));
    }

    /** The table; a file of the old format (before the sets) or a broken one gives way to the mod's own. */
    public static GiftTastes parse(String json) {
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (!root.has("sizes")) {
                HearthValley.LOGGER.warn("{} is of the old format, from before each colonist had a set of tastes; the mod's own is used. "
                        + "Delete the file to get the new one, then edit it again.", FILE);
                return read(JsonParser.parseString(ContentLibrary.bundled(FILE)).getAsJsonObject());
            }
            return read(root);
        } catch (RuntimeException e) {
            HearthValley.LOGGER.warn("{} can't be read, the mod's own is used: {}", FILE, e.toString());
            try {
                return read(JsonParser.parseString(ContentLibrary.bundled(FILE)).getAsJsonObject());
            } catch (RuntimeException again) {
                return NONE;
            }
        }
    }

    private static GiftTastes read(JsonObject root) {
        Map<Taste, Integer> sizes = new EnumMap<>(Taste.class);
        JsonObject size = root.getAsJsonObject("sizes");
        for (Taste taste : Taste.values()) {
            sizes.put(taste, size.has(key(taste)) ? size.get(key(taste)).getAsInt() : 0);
        }
        Map<String, Map<String, Taste>> always = new LinkedHashMap<>();
        if (root.has("always")) {
            root.getAsJsonObject("always").entrySet().forEach(item -> {
                Map<String, Taste> byCharacter = new HashMap<>();
                item.getValue().getAsJsonObject().entrySet().forEach(entry ->
                        byCharacter.put(entry.getKey(), Taste.valueOf(entry.getValue().getAsString().toUpperCase(Locale.ROOT))));
                always.put(item.getKey(), Map.copyOf(byCharacter));
            });
        }
        return new GiftTastes(Map.copyOf(sizes), lists(root.getAsJsonObject("everyone")), groups(root, "characters"), groups(root, "jobs"),
                Collections.unmodifiableMap(always), root.getAsJsonArray("oddLoves").asList().stream().map(JsonElement::getAsString).toList(),
                // A server's file from before there was such a list has the mod's own cake.
                root.has("birthday") ? root.getAsJsonArray("birthday").asList().stream().map(JsonElement::getAsString).toList() : List.of("minecraft:cake"));
    }

    private static String key(Taste taste) {
        return taste.name().toLowerCase(Locale.ROOT);
    }

    private static Map<String, Map<Taste, List<String>>> groups(JsonObject root, String name) {
        Map<String, Map<Taste, List<String>>> groups = new HashMap<>();
        if (root.has(name)) {
            root.getAsJsonObject(name).entrySet().forEach(entry -> groups.put(entry.getKey(), lists(entry.getValue().getAsJsonObject())));
        }
        return Map.copyOf(groups);
    }

    private static Map<Taste, List<String>> lists(JsonObject object) {
        Map<Taste, List<String>> lists = new EnumMap<>(Taste.class);
        for (Taste taste : Taste.values()) {
            if (object != null && object.has(key(taste))) {
                lists.put(taste, object.getAsJsonArray(key(taste)).asList().stream().map(JsonElement::getAsString).toList());
            }
        }
        return Map.copyOf(lists);
    }

    /**
     * The colonist's own half, without the job: what is always there for their character, their odd love, and their
     * character's and everyone's lists. A new job doesn't change it.
     */
    public Map<Taste, List<String>> own(String character, String citizenKey) {
        return own(character, citizenKey, oddLoveId(citizenKey));
    }

    /** The own half around an odd love the colonist already has: it stays theirs when they grow up. */
    Map<Taste, List<String>> own(String character, String citizenKey, String oddLove) {
        Map<Taste, List<String>> set = noThings();
        Set<String> taken = new HashSet<>();
        always.forEach((id, byCharacter) -> {
            Taste taste = byCharacter.getOrDefault(character, byCharacter.get("default"));
            if (taste != null) {
                add(set, taken, taste, id, sizes.get(taste));
            }
        });
        add(set, taken, Taste.LOVE, oddLove, sizes.get(Taste.LOVE));
        for (Taste taste : Taste.values()) {
            int half = sizes.get(taste) - sizes.get(taste) / 2;
            ownPool(character, citizenKey, taste).forEach(id -> add(set, taken, taste, id, half));
        }
        return set;
    }

    /** What a colonist's own half of the taste is picked from, in their own order: their character's list, then everyone's. */
    private List<String> ownPool(String character, String citizenKey, Taste taste) {
        List<String> pool = new ArrayList<>(shuffled(characters.getOrDefault(character, Map.of()).getOrDefault(taste, List.of()), citizenKey + "|own|" + taste));
        pool.addAll(shuffled(everyone.getOrDefault(taste, List.of()), citizenKey + "|everyone|" + taste));
        return pool;
    }

    /** What the job's half of the taste is picked from, in the colonist's own order: the job's list, then everyone's. */
    private List<String> workPool(String job, String citizenKey, Taste taste) {
        List<String> pool = new ArrayList<>(shuffled(jobs.getOrDefault(job, Map.of()).getOrDefault(taste, List.of()), citizenKey + "|" + job + "|" + taste));
        pool.addAll(shuffled(everyone.getOrDefault(taste, List.of()), citizenKey + "|" + job + "|everyone|" + taste));
        return pool;
    }

    /** What an odd love is picked from: the one dealt to the colonist, then the others in their own order. */
    private List<String> oddPool(String citizenKey) {
        List<String> pool = new ArrayList<>(List.of(oddLoveId(citizenKey)));
        pool.addAll(shuffled(oddLoves, citizenKey + "|odd"));
        return pool;
    }

    /** Whether the table has nothing to pick from: neither file could be read. */
    boolean empty() {
        return sizes.isEmpty();
    }

    /**
     * The colonist's kept set with another thing in the place of each the game no longer has: of the same taste and
     * half, picked as for a new colonist, an odd love for an odd love. The rest and the order stay; with nothing left to
     * pick, the place goes.
     */
    GiftData.Kept mend(GiftData.Kept kept, String citizenKey) {
        Set<String> taken = new HashSet<>();
        kept.own().values().forEach(taken::addAll);
        kept.work().values().forEach(taken::addAll);
        String odd = oddLoveIn(kept.own());
        var own = mend(kept.own(), taken, (taste, id) -> taste == Taste.LOVE && id.equals(odd) ? oddPool(citizenKey)
                : ownPool(kept.character(), citizenKey, taste));
        var work = mend(kept.work(), taken, (taste, id) -> workPool(kept.job(), citizenKey, taste));
        return new GiftData.Kept(kept.character(), kept.job(), own, work);
    }

    private static Map<Taste, List<String>> mend(Map<Taste, List<String>> half, Set<String> taken,
                                                 java.util.function.BiFunction<Taste, String, List<String>> pool) {
        Map<Taste, List<String>> mended = noThings();
        half.forEach((taste, ids) -> ids.forEach(id -> {
            if (exists(id)) {
                mended.get(taste).add(id);
            } else {
                pool.apply(taste, id).stream().filter(other -> exists(other) && !taken.contains(other)).findFirst().ifPresent(other -> {
                    taken.add(other);
                    mended.get(taste).add(other);
                });
            }
        }));
        return mended;
    }

    /** Whether the game has the item. */
    static boolean exists(String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        return location != null && BuiltInRegistries.ITEM.containsKey(location);
    }

    /** The job's half: the rest of each taste, from the job's lists first, around the colonist's own half. */
    public Map<Taste, List<String>> work(String job, String citizenKey, Map<Taste, List<String>> own) {
        Map<Taste, List<String>> set = noThings();
        Set<String> taken = new HashSet<>();
        own.values().forEach(taken::addAll);
        for (Taste taste : Taste.values()) {
            int room = sizes.get(taste) - own.getOrDefault(taste, List.of()).size();
            workPool(job, citizenKey, taste).forEach(id -> add(set, taken, taste, id, room));
        }
        return set;
    }

    /**
     * Whether someone with this job and character would be thought to love or like the item: it is in their lists. In
     * their set or not, it is a fair guess, and will do.
     */
    public boolean fits(String job, String character, String id) {
        return wants(jobs.get(job), id) || wants(characters.get(character), id);
    }

    private static boolean wants(Map<Taste, List<String>> lists, String id) {
        return lists != null && (lists.getOrDefault(Taste.LOVE, List.of()).contains(id) || lists.getOrDefault(Taste.LIKE, List.of()).contains(id));
    }

    /** Whether anyone is glad of the item on their birthday. */
    boolean forBirthday(String id) {
        return birthday.contains(id);
    }

    /** Whether the item has a place of its own in everyone's set, whatever the lists say. */
    boolean always(String id) {
        return always.containsKey(id);
    }

    /** Both halves as one set, the own half first in each taste. */
    public static GiftSet join(Map<Taste, List<String>> own, Map<Taste, List<String>> work) {
        Map<Taste, List<String>> set = new EnumMap<>(Taste.class);
        for (Taste taste : Taste.values()) {
            List<String> ids = new ArrayList<>(own.getOrDefault(taste, List.of()));
            ids.addAll(work.getOrDefault(taste, List.of()));
            set.put(taste, ids);
        }
        return new GiftSet(set);
    }

    private static Map<Taste, List<String>> noThings() {
        Map<Taste, List<String>> set = new EnumMap<>(Taste.class);
        for (Taste taste : Taste.values()) {
            set.put(taste, new ArrayList<>());
        }
        return set;
    }

    /** Puts the item in the taste while there is room, it isn't in the set yet and the game has it. */
    private static void add(Map<Taste, List<String>> set, Set<String> taken, Taste taste, String id, int room) {
        List<String> list = set.get(taste);
        if (list.size() >= room || taken.contains(id)) {
            return;
        }
        if (exists(id)) {
            list.add(id);
            taken.add(id);
        }
    }

    private static List<String> shuffled(List<String> list, String seed) {
        List<String> copy = new ArrayList<>(list);
        Collections.shuffle(copy, new Random(seed.hashCode()));
        return copy;
    }

    /**
     * The odd love in a colonist's own half: the first love {@link #own} puts there after what is always loved. Read from
     * the set, not picked again: the list may have changed since, and theirs has to stay theirs and secret. "" for none.
     */
    String oddLoveIn(Map<Taste, List<String>> own) {
        return own.getOrDefault(Taste.LOVE, List.of()).stream().filter(id -> !always.containsKey(id)).findFirst().orElse("");
    }

    /**
     * The one thing a new colonist loves more than anyone would guess, "" if the table has none. Colonists are numbered
     * in a row, so the list is dealt out like a shuffled deck, a new shuffle when it runs out: a colony as large as the
     * list has every one of them.
     */
    String oddLoveId(String citizenKey) {
        if (oddLoves.isEmpty()) {
            return "";
        }
        int number = Citizens.numberOf(citizenKey) - 1;
        int deck = Math.floorDiv(number, oddLoves.size());
        return shuffled(oddLoves, Citizens.colonyOf(citizenKey) + "|odd|" + deck).get(Math.floorMod(number, oddLoves.size()));
    }
}
