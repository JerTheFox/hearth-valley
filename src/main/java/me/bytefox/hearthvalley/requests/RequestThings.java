package me.bytefox.hearthvalley.requests;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.content.ContentLibrary;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** What colonists ask to bring them and give to take to others, from {@code content/request_things.json}. */
public record RequestThings(Bring bring, Deliver deliver) {
    public static final String FILE = "request_things.json";
    /** The rules this code goes by. */
    static final int FORMAT = 1;
    /** The most of one thing a window can show. */
    private static final int MOST = 99;

    /** An item's id and how many. */
    public record Thing(String id, int count) {
        /** Empty if no installed mod has it. */
        Optional<Item> item() {
            return RequestThings.item(id);
        }
    }

    /** One list for each difficulty; a difficulty without one has none. */
    public record Lists(Map<Difficulty, List<Thing>> byDifficulty) {
        static final Lists NONE = new Lists(Map.of());

        List<Thing> of(Difficulty difficulty) {
            return byDifficulty.getOrDefault(difficulty, List.of());
        }
    }

    /**
     * @param byCharacter the share of requests that go by the character and not by the job, where the character has a list
     * @param nether      what is found in the Nether only
     * @param restDays    how long a thing isn't asked for after it was asked for in vain
     */
    public record Bring(int restDays, double byCharacter, Set<String> nether, Map<String, Lists> jobs, Map<String, Lists> characters, Lists anyone) {
    }

    /** What each job gives to take to others, and what anyone of another job or without one does. */
    public record Deliver(Map<String, List<Thing>> jobs, List<Thing> anyone) {
        List<Thing> of(String job) {
            return jobs.getOrDefault(job, anyone);
        }
    }

    static Optional<Item> item(String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        return location == null ? Optional.empty() : BuiltInRegistries.ITEM.getOptional(location).filter(item -> item != Items.AIR);
    }

    /** The lists; a file for other rules, or one that can't be read, gives way to the mod's own. */
    public static RequestThings parse(String json) {
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (root.has("format") && root.get("format").getAsInt() == FORMAT) {
                return read(root);
            }
            HearthValley.LOGGER.warn("{} is for other rules than this version's, so the mod's own lists are used. "
                    + "Delete the file to get the new one, then change it again if you like.", FILE);
        } catch (RuntimeException e) {
            HearthValley.LOGGER.warn("{} can't be read, the mod's own lists are used: {}", FILE, e.toString());
        }
        return read(JsonParser.parseString(ContentLibrary.bundled(FILE)).getAsJsonObject());
    }

    private static RequestThings read(JsonObject root) {
        JsonObject bring = root.getAsJsonObject("bring");
        Set<String> nether = new HashSet<>();
        bring.getAsJsonArray("nether").forEach(id -> nether.add(id.getAsString()));
        JsonObject deliver = root.getAsJsonObject("deliver");
        Map<String, List<Thing>> jobs = new HashMap<>();
        deliver.getAsJsonArray("groups").forEach(one -> {
            JsonObject group = one.getAsJsonObject();
            List<Thing> things = things(group.getAsJsonObject("things"));
            group.getAsJsonArray("jobs").forEach(job -> jobs.put(job.getAsString(), things));
        });
        return new RequestThings(new Bring(bring.get("restDays").getAsInt(), bring.get("byCharacter").getAsDouble(), Set.copyOf(nether),
                byName(bring.getAsJsonObject("jobs")), byName(bring.getAsJsonObject("characters")), lists(bring.getAsJsonObject("anyone"))),
                new Deliver(Map.copyOf(jobs), things(deliver.getAsJsonObject("anyone"))));
    }

    private static Map<String, Lists> byName(JsonObject object) {
        Map<String, Lists> all = new HashMap<>();
        object.entrySet().forEach(entry -> all.put(entry.getKey(), lists(entry.getValue().getAsJsonObject())));
        return Map.copyOf(all);
    }

    private static Lists lists(JsonObject object) {
        Map<Difficulty, List<Thing>> lists = new EnumMap<>(Difficulty.class);
        for (Difficulty difficulty : Difficulty.values()) {
            if (object.has(difficulty.id())) {
                lists.put(difficulty, things(object.getAsJsonObject(difficulty.id())));
            }
        }
        return new Lists(Map.copyOf(lists));
    }

    private static List<Thing> things(JsonObject object) {
        List<Thing> things = new ArrayList<>();
        object.entrySet().forEach(entry -> {
            int count = entry.getValue().getAsInt();
            if (count < 1 || count > MOST) {
                throw new IllegalArgumentException(entry.getKey() + " x" + count + ", not from 1 to " + MOST);
            }
            things.add(new Thing(entry.getKey(), count));
        });
        return List.copyOf(things);
    }
}
