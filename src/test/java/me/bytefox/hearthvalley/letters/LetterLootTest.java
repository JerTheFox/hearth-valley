package me.bytefox.hearthvalley.letters;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import me.bytefox.hearthvalley.calendar.CalendarTable;
import me.bytefox.hearthvalley.calendar.Holiday;
import me.bytefox.hearthvalley.letters.PresentLists.Thing;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.storage.loot.LootDataType;
import net.minecraft.world.level.storage.loot.LootTable;
import net.neoforged.neoforge.common.conditions.ConditionalOps;
import net.neoforged.neoforge.common.conditions.ICondition;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The presents in letters, rolled as the game rolls them: Minecraft's own enchantments and tags from its data pack, the
 * mod's loot tables as they are in the jar, read as the server reads them. Here no other mod is installed.
 */
class LetterLootTest {
    private static RegistryAccess registries;
    private static ServerLevel level;
    private static final Map<String, JsonObject> FILES = new TreeMap<>();
    /** The files as the server has them once read: a mod's aren't there without the mod. */
    private static final Map<ResourceLocation, LootTable> TABLES = new TreeMap<>();

    @BeforeAll
    static void loadTheGamesData() throws Exception {
        try (var resources = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(ServerPacksSource.createVanillaPackSource()))) {
            var layers = RegistryLayer.createRegistryAccess();
            registries = layers.replaceFrom(RegistryLayer.WORLDGEN, RegistryDataLoader.load(resources,
                    layers.getAccessForLoading(RegistryLayer.WORLDGEN), RegistryDataLoader.WORLDGEN_REGISTRIES)).compositeAccess();
            bindTags(resources, BuiltInRegistries.ITEM);
            bindTags(resources, registries.registryOrThrow(Registries.ENCHANTMENT));
        }
        level = mock(ServerLevel.class, RETURNS_DEEP_STUBS);
        when(level.registryAccess()).thenReturn(registries);
        when(level.enabledFeatures()).thenReturn(FeatureFlags.VANILLA_SET);
        Path root = Path.of(LetterLootTest.class.getResource("/data/hearthvalley/loot_table/letters").toURI());
        try (var files = Files.walk(root)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".json")).toList()) {
                try (Reader reader = Files.newBufferedReader(file)) {
                    FILES.put(root.relativize(file).toString().replace('\\', '/').replace(".json", ""),
                            JsonParser.parseReader(reader).getAsJsonObject());
                }
            }
        }
        FILES.forEach((name, json) -> read(id("hearthvalley", name), json).ifPresent(table -> TABLES.put(id("hearthvalley", name), table)));
    }

    private static ResourceLocation id(String namespace, String table) {
        return ResourceLocation.fromNamespaceAndPath(namespace, "letters/" + table);
    }

    /** The file as the server reads it; empty without its mod, or if it can't be read, which the server logs. */
    private static Optional<LootTable> read(ResourceLocation id, JsonObject json) {
        var ops = new ConditionalOps<>(registries.createSerializationContext(JsonOps.INSTANCE), ICondition.IContext.EMPTY);
        return LootDataType.TABLE.deserialize(id, ops, json);
    }

    private static List<Thing> list(String list, Map<ResourceLocation, LootTable> tables) {
        return LootPresents.of(list, tables.keySet(), tables::get, level);
    }

    /** Every list of the mod, whoever adds to it: "baker/common", "child". */
    private static Set<String> lists() {
        return FILES.keySet().stream().map(name -> name.replaceFirst("^mods/[^/]+/", "")).collect(Collectors.toCollection(TreeSet::new));
    }

    private static List<JsonObject> entries(JsonObject table) {
        return table.getAsJsonArray("pools").get(0).getAsJsonObject().getAsJsonArray("entries").asList().stream().map(JsonElement::getAsJsonObject).toList();
    }

    private static <T> void bindTags(MultiPackResourceManager resources, Registry<T> registry) {
        Map<TagKey<T>, List<Holder<T>>> tags = new TagLoader<Holder<T>>(registry::getHolder, Registries.tagsDirPath(registry.key()))
                .loadAndBuild(resources).entrySet().stream()
                .collect(Collectors.toMap(tag -> TagKey.create(registry.key(), tag.getKey()), tag -> List.copyOf(tag.getValue())));
        registry.bindTags(tags);
    }

    @AfterAll
    static void forgetTheTags() {
        BuiltInRegistries.ITEM.resetTags();
    }

    @Test
    void everyPresentIsOneStackOfWhatItsFileSays() {
        for (String list : lists()) {
            List<JsonObject> said = entries(FILES.get(list));
            List<Thing> things = list(list, TABLES);
            assertEquals(said.size(), things.size(), list);
            for (int i = 0; i < said.size(); i++) {
                String name = said.get(i).get("name").getAsString();
                ItemStack stack = things.get(i).make().get();
                String item = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
                // An enchanted book is an item of its own.
                assertEquals(name, item.replace("enchanted_book", "book"), list);
                assertEquals(count(said.get(i)), stack.getCount(), list + ": " + item);
                assertTrue(stack.getCount() <= stack.getMaxStackSize(), list + ": " + item);
                assertEquals(stack.getCount(), things.get(i).make().get().getCount(), "the same every time");
                for (Holder<Enchantment> enchantment : EnchantmentHelper.getEnchantmentsForCrafting(stack).keySet()) {
                    assertFalse(enchantment.is(EnchantmentTags.CURSE) || enchantment.is(Enchantments.MENDING), list + ": " + enchantment.getRegisteredName());
                    assertTrue(EnchantmentHelper.getEnchantmentsForCrafting(stack).getLevel(enchantment) <= 2, list);
                }
            }
        }
        assertTrue(lists().size() > 230, "all the lists: " + lists().size());
    }

    private static int count(JsonObject entry) {
        int count = 1;
        if (entry.has("functions")) {
            for (JsonElement function : entry.getAsJsonArray("functions")) {
                JsonObject one = function.getAsJsonObject();
                count = one.get("function").getAsString().equals("minecraft:set_count") ? one.get("count").getAsInt() : count;
            }
        }
        return count;
    }

    @Test
    void noRawGoodsNoMoneyAndNoRandomEnchantments() {
        var raw = java.util.regex.Pattern.compile("raw_|_ore$|ingot|nugget|_dust$|^coal$|charcoal|diamond$|emerald|golden_apple|experience_bottle|elytra"
                + "|totem|beacon|spawn_egg$|^string$|leather$|_wool$|redstone$|lapis_lazuli|^quartz$|iron_(sword|pickaxe|axe|helmet|chestplate|leggings|boots)$");
        FILES.forEach((name, json) -> {
            assertFalse(json.toString().contains("enchant_with") || json.toString().contains("enchant_randomly"), name);
            for (JsonObject entry : entries(json)) {
                String item = entry.get("name").getAsString();
                assertFalse(raw.matcher(item.substring(item.indexOf(':') + 1)).find(), name + ": " + item);
            }
        });
    }

    @Test
    void withoutOtherModsOnlyTheGamesAndMineColoniesThingsCome() {
        for (String list : lists()) {
            List<Thing> things = list(list, TABLES);
            assertFalse(things.isEmpty(), list);
            for (Thing thing : things) {
                assertEquals("", thing.mod(), list);
                String namespace = BuiltInRegistries.ITEM.getKey(thing.make().get().getItem()).getNamespace();
                assertTrue(namespace.equals("minecraft") || namespace.equals("minecolonies"), list + ": " + namespace);
            }
        }
    }

    @Test
    void aModsFileAsksForThatModAndHasOnlyItsThings() {
        Set<String> mods = new TreeSet<>();
        FILES.forEach((name, json) -> {
            if (!name.startsWith("mods/")) {
                assertFalse(json.has("neoforge:conditions"), name);
                return;
            }
            String mod = name.split("/")[1];
            mods.add(mod);
            JsonObject condition = json.getAsJsonArray("neoforge:conditions").get(0).getAsJsonObject();
            assertEquals("neoforge:mod_loaded", condition.get("type").getAsString(), name);
            assertEquals(mod, condition.get("modid").getAsString(), name);
            entries(json).forEach(entry -> assertTrue(entry.get("name").getAsString().startsWith(mod + ":"), name));
            assertTrue(FILES.containsKey(name.substring(("mods/" + mod + "/").length())), "a list of the mod's own: " + name);
            assertNull(TABLES.get(id("hearthvalley", name)), "without the mod the server doesn't have it: " + name);
        });
        assertEquals(24, mods.size(), "" + mods);
    }

    @Test
    void everyTradeInTheCalendarHasItsListsAndEveryFestiveHolidayToo() throws Exception {
        CalendarTable calendar = CalendarTable.parse(new String(LetterLootTest.class.getResourceAsStream("/defaults/content/calendar.json").readAllBytes(),
                java.nio.charset.StandardCharsets.UTF_8));
        Set<String> groups = new TreeSet<>(calendar.presents().values());
        assertEquals(43, groups.size(), "" + groups);
        for (String group : groups) {
            for (String tier : List.of("common", "good", "special_1", "special_2", "special_3")) {
                assertTrue(FILES.containsKey(group + "/" + tier), group + "/" + tier);
            }
        }
        for (Holiday holiday : calendar.holidays()) {
            assertEquals(holiday.festive(), FILES.containsKey("holiday/" + holiday.id()), holiday.id());
        }
    }

    @Test
    void foundingDaysFireworksHaveColoredStars() {
        ItemStack rockets = list("holiday/founding", TABLES).get(0).make().get();
        assertEquals(2, rockets.get(net.minecraft.core.component.DataComponents.FIREWORKS).explosions().size());
    }

    @Test
    void everySpecialPresentIsOfItsOwnKind() {
        Map<String, String> seen = new TreeMap<>();
        FILES.forEach((name, json) -> {
            if (name.contains("/special_") && !name.startsWith("mods/")) {
                assertEquals(1, entries(json).size(), name);
                String twin = seen.put(entries(json).get(0).toString(), name);
                assertNull(twin, name + " and " + twin);
            }
        });
        assertEquals(43 * 3, seen.size());
    }

    @Test
    void everySpecialPresentIsRareAndNoneIsMadeLessRareOrEpic() {
        Map<Rarity, Integer> were = new TreeMap<>();
        TABLES.keySet().stream().map(ResourceLocation::getPath).map(path -> path.replaceFirst("^letters/", ""))
                .filter(name -> name.contains("/special_")).forEach(name -> {
            ItemStack stack = list(name, TABLES).get(0).make().get();
            Rarity was = stack.getRarity();
            were.merge(was, 1, Integer::sum);
            LetterPresents.rare(stack);
            assertEquals(was == Rarity.EPIC ? Rarity.EPIC : Rarity.RARE, stack.getRarity(), name + ": " + stack);
        });
        assertEquals(43 * 3, were.values().stream().mapToInt(Integer::intValue).sum(), "" + were);
    }

    @Test
    void aThingRareByItselfOrByItsEnchantmentsKeepsItsRarity() {
        ItemStack apple = new ItemStack(Items.ENCHANTED_GOLDEN_APPLE);
        LetterPresents.rare(apple);
        assertEquals(Rarity.EPIC, apple.getRarity());
        // The game shows an enchanted thing a step rarer: a rare one would come out epic.
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        sword.enchant(registries.registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.SHARPNESS), 1);
        LetterPresents.rare(sword);
        assertEquals(Rarity.RARE, sword.getRarity());
    }

    /** A table with {@code count} things of the mod: tags, as the items themselves aren't in the game here. */
    private static LootTable pack(String mod, int count) {
        StringBuilder entries = new StringBuilder();
        for (int i = 0; i < count; i++) {
            entries.append(i == 0 ? "" : ",").append("{\"type\": \"minecraft:tag\", \"expand\": false, \"name\": \"" + mod + ":thing_" + i + "\"}");
        }
        return read(id("server", "x"), JsonParser.parseString("{\"type\": \"minecraft:empty\", \"pools\": [{\"rolls\": 1, \"entries\": ["
                + entries + "]}]}").getAsJsonObject()).orElseThrow();
    }

    private static Map<String, Double> parts(List<Thing> things) {
        Map<String, Double> parts = new TreeMap<>();
        double[] shares = PresentChoice.shares(things);
        for (int i = 0; i < shares.length; i++) {
            parts.merge(things.get(i).mod(), shares[i], Double::sum);
        }
        return parts;
    }

    @Test
    void aServersOwnThingsAreAddedWithinTheSameLimits() {
        Map<ResourceLocation, LootTable> tables = new TreeMap<>(TABLES);
        tables.put(id("server", "baker/common"), pack("bigmod", 200));
        assertEquals(203, list("baker/common", tables).size(), "the baker's three and the server's");
        assertEquals(1 / 3.0, parts(list("baker/common", tables)).get("bigmod"), 1e-9);
        tables.put(id("server", "mods/smallmod/baker/common"), pack("smallmod", 50));
        Map<String, Double> parts = parts(list("baker/common", tables));
        assertEquals(0.5, parts.get(""), 1e-9, "all mods together: " + parts);
        assertEquals(3, list("baker/good", tables).size() + 1, "another list stays as it was");
        // In place of the mod's own file: the limits are the same.
        tables.put(id("hearthvalley", "baker/common"), pack("bigmod", 200));
        assertEquals(1, parts(list("baker/common", tables)).values().stream().mapToDouble(Double::doubleValue).sum(), 1e-9);
    }

    @Test
    void aFileWithAThingThatIsGoneDoesNotSpoilTheRest() {
        JsonObject broken = JsonParser.parseString(FILES.get("baker/common").toString().replace("minecraft:cookie", "minecraft:no_such_thing")).getAsJsonObject();
        assertEquals(Optional.empty(), read(id("server", "baker/common"), broken));
        assertEquals(3, list("baker/common", TABLES).size());
    }
}
