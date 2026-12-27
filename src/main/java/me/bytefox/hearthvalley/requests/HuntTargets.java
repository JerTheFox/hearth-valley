package me.bytefox.hearthvalley.requests;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.content.ContentLibrary;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

/**
 * What colonists ask to hunt, from {@code content/request_hunts.json}.
 *
 * @param restDays     how long a target isn't asked for after it was asked for in vain
 * @param helperBlocks how far from its taker another player's kills still count
 * @param nether       what is found in the Nether only
 */
public record HuntTargets(int restDays, int helperBlocks, Eager eager, Set<String> nether, Map<Difficulty, List<Target>> byDifficulty) {
    public static final String FILE = "request_hunts.json";
    /** Any monster at all. */
    static final String HOSTILE = "hostile";
    /** The rules this code goes by. */
    static final int FORMAT = 1;
    /** The most of one thing a window can show. */
    private static final int MOST = 99;

    /**
     * @param id   a monster's id or {@link #HOSTILE}; an item's id if it is {@code loot}
     * @param also the other monsters that count, by id
     */
    public record Target(String id, int count, Set<String> also, boolean loot) {
        /** Whether the game or an installed mod has it. */
        boolean exists() {
            return loot ? RequestThings.item(id).isPresent() : id.equals(HOSTILE) || monster(id).isPresent();
        }
    }

    /** Whoever has one of these jobs or characters asks to hunt so many times as often as others. */
    public record Eager(double times, Set<String> jobs, Set<String> characters) {
    }

    static Optional<EntityType<?>> monster(String id) {
        ResourceLocation location = ResourceLocation.tryParse(id);
        return location == null ? Optional.empty() : BuiltInRegistries.ENTITY_TYPE.getOptional(location);
    }

    /** What to kill, then what to bring; a difficulty without any has none. */
    List<Target> of(Difficulty difficulty) {
        return byDifficulty.getOrDefault(difficulty, List.of());
    }

    /** The lists; a file for other rules, or one that can't be read, gives way to the mod's own. */
    public static HuntTargets parse(String json) {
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

    private static HuntTargets read(JsonObject root) {
        JsonObject eager = root.getAsJsonObject("eager");
        double times = eager.get("times").getAsDouble();
        if (!(times > 0)) {
            throw new IllegalArgumentException("times is " + times + ", not above 0");
        }
        Map<Difficulty, List<Target>> lists = new EnumMap<>(Difficulty.class);
        for (Difficulty difficulty : Difficulty.values()) {
            List<Target> targets = new ArrayList<>(targets(root.getAsJsonObject("kill"), difficulty, false));
            targets.addAll(targets(root.getAsJsonObject("loot"), difficulty, true));
            lists.put(difficulty, List.copyOf(targets));
        }
        return new HuntTargets(root.get("restDays").getAsInt(), root.get("helperBlocks").getAsInt(),
                new Eager(times, ids(eager.getAsJsonArray("jobs")), ids(eager.getAsJsonArray("characters"))), ids(root.getAsJsonArray("nether")), Map.copyOf(lists));
    }

    private static List<Target> targets(JsonObject byDifficulty, Difficulty difficulty, boolean loot) {
        List<Target> targets = new ArrayList<>();
        if (byDifficulty.has(difficulty.id())) {
            byDifficulty.getAsJsonObject(difficulty.id()).entrySet().forEach(entry -> {
                JsonObject target = entry.getValue().getAsJsonObject();
                int count = target.get("count").getAsInt();
                if (count < 1 || count > MOST) {
                    throw new IllegalArgumentException(entry.getKey() + " x" + count + ", not from 1 to " + MOST);
                }
                targets.add(new Target(entry.getKey(), count, target.has("also") ? ids(target.getAsJsonArray("also")) : Set.of(), loot));
            });
        }
        return targets;
    }

    private static Set<String> ids(JsonArray array) {
        Set<String> ids = new HashSet<>();
        array.forEach(id -> ids.add(id.getAsString()));
        return Set.copyOf(ids);
    }
}
