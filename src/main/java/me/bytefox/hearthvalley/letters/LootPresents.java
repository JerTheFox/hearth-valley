package me.bytefox.hearthvalley.letters;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;

/**
 * Presents from the server's loot tables. A list is the table {@code letters/<list>} and what mods add to it,
 * {@code letters/mods/<mod>/<list>}, each file for one mod and not read without it. A datapack adds to a list with the same
 * paths in a namespace of its own, or puts its file in place of the mod's. Entries of all of them make one list, so the
 * mod counts them itself (see {@link PresentChoice}); whose a thing is, its id says.
 */
public final class LootPresents implements PresentLists {
    private static final String ROOT = "letters/";
    private static final String MODS = ROOT + "mods/";
    /** Whose things aren't a mod's. */
    private static final Set<String> OWN = Set.of("minecraft", "minecolonies", HearthValley.MODID);

    private final Supplier<MinecraftServer> server;

    public LootPresents(Supplier<MinecraftServer> server) {
        this.server = server;
    }

    @Override
    public List<Thing> of(String list) {
        MinecraftServer running = server.get();
        if (running == null) {
            return List.of();
        }
        var tables = running.reloadableRegistries();
        return of(list, tables.getKeys(Registries.LOOT_TABLE), id -> tables.getLootTable(ResourceKey.create(Registries.LOOT_TABLE, id)),
                running.overworld());
    }

    static List<Thing> of(String list, Collection<ResourceLocation> ids, Function<ResourceLocation, LootTable> tables, ServerLevel level) {
        List<Thing> things = new ArrayList<>();
        ids.stream().filter(id -> belongs(id.getPath(), list))
                // The mod's own first, then by name: the same list every time.
                .sorted(Comparator.<ResourceLocation, Boolean>comparing(id -> !id.getNamespace().equals(HearthValley.MODID))
                        .thenComparing(id -> id.getPath().startsWith(MODS)).thenComparing(Comparator.naturalOrder()))
                .forEach(id -> things.addAll(things(id, tables.apply(id), level)));
        return things;
    }

    private static boolean belongs(String path, String list) {
        if (path.equals(ROOT + list)) {
            return true;
        }
        int mod = path.startsWith(MODS) ? path.indexOf('/', MODS.length()) : -1;
        return mod > 0 && path.substring(mod + 1).equals(list);
    }

    /** The table's entries, each rolled as a table of its own: with the functions and conditions of its pool and table. */
    private static List<Thing> things(ResourceLocation id, LootTable table, ServerLevel level) {
        List<Thing> things = new ArrayList<>();
        RegistryOps<JsonElement> ops = level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        try {
            JsonObject json = LootTable.DIRECT_CODEC.encodeStart(ops, table).getOrThrow().getAsJsonObject();
            if (!json.has("pools")) {
                return things;
            }
            for (JsonElement pool : json.getAsJsonArray("pools")) {
                for (JsonElement entry : pool.getAsJsonObject().getAsJsonArray("entries")) {
                    LootTable one = LootTable.DIRECT_CODEC.parse(ops, alone(json, pool.getAsJsonObject(), entry)).getOrThrow();
                    one.setLootTableId(id);
                    JsonObject said = entry.getAsJsonObject();
                    things.add(new Thing(mod(said, id), said.has("weight") ? Math.max(0, said.get("weight").getAsDouble()) : 1, () -> roll(one, level)));
                }
            }
        } catch (RuntimeException e) {
            HearthValley.LOGGER.warn("The presents in {} can't be read: {}", id, e.toString());
        }
        things.removeIf(thing -> thing.weight() <= 0);
        return things;
    }

    private static JsonObject alone(JsonObject table, JsonObject pool, JsonElement entry) {
        JsonObject onePool = pool.deepCopy();
        JsonArray entries = new JsonArray();
        entries.add(entry);
        onePool.add("entries", entries);
        onePool.addProperty("rolls", 1);
        onePool.remove("bonus_rolls");
        JsonArray pools = new JsonArray();
        pools.add(onePool);
        JsonObject one = table.deepCopy();
        one.add("pools", pools);
        one.remove("random_sequence");
        return one;
    }

    /** Whose the entry is, by the id it names: an item, a tag or another table; one that names none is its file's. */
    private static String mod(JsonObject entry, ResourceLocation file) {
        JsonElement named = entry.has("name") ? entry.get("name") : entry.get("value");
        ResourceLocation id = named != null && named.isJsonPrimitive() ? ResourceLocation.tryParse(named.getAsString()) : null;
        String namespace = (id == null ? file : id).getNamespace();
        return OWN.contains(namespace) ? "" : namespace;
    }

    /** What came of the entry, without what other mods add to all loot: a present is one thing. */
    @SuppressWarnings("deprecation")
    private static ItemStack roll(LootTable table, ServerLevel level) {
        List<ItemStack> all = new ArrayList<>();
        table.getRandomItemsRaw(new LootParams.Builder(level).create(LootContextParamSets.EMPTY), LootTable.createStackSplitter(level, all::add));
        return all.isEmpty() ? ItemStack.EMPTY : all.get(0);
    }
}
