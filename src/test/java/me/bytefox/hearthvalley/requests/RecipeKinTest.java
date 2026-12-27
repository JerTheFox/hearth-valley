package me.bytefox.hearthvalley.requests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** What is made of what by Minecraft's own recipes: the examples of the approved lists (decision-75). */
class RecipeKinTest {
    private static RegistryAccess registries;
    private static final List<RecipeHolder<?>> RECIPES = new ArrayList<>();

    @BeforeAll
    static void loadTheGamesRecipes() throws Exception {
        try (var resources = new MultiPackResourceManager(PackType.SERVER_DATA, List.of(ServerPacksSource.createVanillaPackSource()))) {
            var layers = RegistryLayer.createRegistryAccess();
            registries = layers.replaceFrom(RegistryLayer.WORLDGEN, RegistryDataLoader.load(resources,
                    layers.getAccessForLoading(RegistryLayer.WORLDGEN), RegistryDataLoader.WORLDGEN_REGISTRIES)).compositeAccess();
            bindTags(resources, BuiltInRegistries.ITEM);
            var ops = registries.createSerializationContext(JsonOps.INSTANCE);
            for (var file : resources.listResources("recipe", id -> id.getPath().endsWith(".json")).entrySet()) {
                try (var in = new InputStreamReader(file.getValue().open(), StandardCharsets.UTF_8)) {
                    RECIPES.add(new RecipeHolder<>(file.getKey(), Recipe.CODEC.parse(ops, JsonParser.parseReader(in)).getOrThrow()));
                }
            }
        }
        assertTrue(RECIPES.size() > 1000, "" + RECIPES.size());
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
        RECIPES.clear();
    }

    private static Set<Item> kin(Item asked) {
        return RecipeKin.of(RECIPES, registries, Set.of(asked));
    }

    @Test
    void aRewardMadeOfTheThingAskedForIsKnown() {
        Map<Item, List<Item>> lists = Map.of(
                Items.COCOA_BEANS, List.of(Items.COOKIE),
                Items.TORCH, List.of(Items.LANTERN),
                Items.BLUE_DYE, List.of(Items.LIGHT_BLUE_DYE, Items.PURPLE_DYE),
                Items.REDSTONE, List.of(Items.REPEATER),
                Items.QUARTZ, List.of(Items.OBSERVER),
                Items.FEATHER, List.of(Items.ARROW, Items.WRITABLE_BOOK),
                Items.BOOK, List.of(Items.WRITABLE_BOOK));
        lists.forEach((asked, not) -> assertTrue(kin(asked).containsAll(not), asked + ": " + kin(asked)));
    }

    @Test
    void soIsWhatTheThingAskedForIsMadeOf() {
        assertTrue(kin(Items.LANTERN).containsAll(List.of(Items.TORCH, Items.IRON_NUGGET)));
        assertTrue(kin(Items.TERRACOTTA).contains(Items.CLAY), "in a furnace too");
        assertTrue(kin(Items.BARREL).contains(Items.BIRCH_PLANKS), "whichever of a tag");
    }

    @Test
    void theRestIsntTouched() {
        assertFalse(kin(Items.LANTERN).contains(Items.AMETHYST_SHARD));
        assertEquals(Set.of(), RecipeKin.of(RECIPES, registries, Set.of()));
    }
}
