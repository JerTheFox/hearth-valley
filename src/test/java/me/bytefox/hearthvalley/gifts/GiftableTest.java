package me.bytefox.hearthvalley.gifts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.serialization.Codec;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.ICapabilityProvider;
import net.neoforged.neoforge.capabilities.ItemCapability;
import net.neoforged.neoforge.items.ComponentItemHandler;
import net.neoforged.neoforge.items.IItemHandler;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Something with things inside isn't a gift: they would all be gone with it. Empty it is one. */
class GiftableTest {
    private static final HolderLookup.Provider REGISTRIES = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);

    @BeforeAll
    static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static boolean giftable(ItemStack stack) {
        return GiftMenu.giftable(stack, REGISTRIES);
    }

    @Test
    void aFilledShulkerBoxOrBundleIsNoGiftAnEmptyOneIs() {
        ItemStack box = new ItemStack(Items.SHULKER_BOX);
        assertTrue(giftable(box), "an empty box");
        box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND, 64))));
        assertFalse(giftable(box), "a box of diamonds");
        ItemStack bundle = new ItemStack(Items.BUNDLE);
        assertTrue(giftable(bundle));
        bundle.set(DataComponents.BUNDLE_CONTENTS, new BundleContents(List.of(new ItemStack(Items.EMERALD))));
        assertFalse(giftable(bundle));
        assertTrue(giftable(new ItemStack(Items.CAKE)));
    }

    /**
     * A component of another mod by its id, as that mod registers it: the mods aren't in the tests. Its value is the
     * mod's own data as saved.
     */
    private static DataComponentType<CompoundTag> data(String id) {
        return component(id, CompoundTag.CODEC);
    }

    @SuppressWarnings({"unchecked", "deprecation"})
    private static <T> DataComponentType<T> component(String id, Codec<T> codec) {
        ResourceLocation name = ResourceLocation.parse(id);
        if (!BuiltInRegistries.DATA_COMPONENT_TYPE.containsKey(name)) {
            MappedRegistry<DataComponentType<?>> registry = (MappedRegistry<DataComponentType<?>>) BuiltInRegistries.DATA_COMPONENT_TYPE;
            registry.unfreeze();
            Registry.register(registry, name, DataComponentType.<T>builder().persistent(codec).build());
            registry.freeze();
        }
        return (DataComponentType<T>) BuiltInRegistries.DATA_COMPONENT_TYPE.get(name);
    }

    private static <T> ItemStack with(DataComponentType<T> type, T value) {
        ItemStack stack = new ItemStack(Items.STICK);
        stack.set(type, value);
        return stack;
    }

    private static CompoundTag tag(String snbt) {
        try {
            return TagParser.parseTag(snbt);
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new AssertionError(e);
        }
    }

    /** Supplementaries' lunch basket and quiver: their own component, open to everyone through NeoForge's item handler. */
    @Test
    @SuppressWarnings("unchecked")
    void aFullLunchBasketIsNoGiftAnEmptyOneIs() throws ReflectiveOperationException {
        DataComponentType<ItemContainerContents> content = component("testmod:lunch_basket_content", ItemContainerContents.CODEC);
        var field = ItemCapability.class.getDeclaredField("providers");
        field.setAccessible(true);
        var providers = (Map<Item, List<ICapabilityProvider<ItemStack, Void, IItemHandler>>>) field.get(Capabilities.ItemHandler.ITEM);
        Map<Item, List<ICapabilityProvider<ItemStack, Void, IItemHandler>>> before = new IdentityHashMap<>(providers);
        providers.put(Items.STICK, List.of((stack, nothing) -> new ComponentItemHandler(stack, content, 6)));
        try {
            ItemStack basket = new ItemStack(Items.STICK);
            assertTrue(giftable(basket), "never used");
            basket.getCapability(Capabilities.ItemHandler.ITEM).insertItem(3, new ItemStack(Items.GOLDEN_APPLE, 5), false);
            assertFalse(giftable(basket), "five golden apples would be gone with it");
            basket.getCapability(Capabilities.ItemHandler.ITEM).extractItem(3, 5, false);
            assertTrue(giftable(basket), "emptied");
        } finally {
            providers.clear();
            providers.putAll(before);
        }
    }

    @Test
    void aSeedPouchWithSeedsIsNoGift() {
        // Quark takes the component away with the last seed.
        assertFalse(giftable(with(data("quark:stored_item"), tag("{stack: {id: 'minecraft:wheat_seeds', count: 1}}"))));
    }

    @Test
    void aRodWithBaitIsNoGiftOneWhoseBaitWasTakenOffIs() {
        for (String id : List.of("tide:bait_contents", "tide:satchel_contents")) {
            DataComponentType<List<ItemStack>> bait = component(id, ItemStack.CODEC.listOf());
            assertTrue(giftable(with(bait, List.of())), "an empty list stays on the rod: " + id);
            assertFalse(giftable(with(bait, List.of(new ItemStack(Items.SPIDER_EYE, 3)))), id);
        }
    }

    @Test
    void aCookingPotWithAMealIsNoGift() {
        DataComponentType<CompoundTag> meal = data("farmersdelight:meal");
        assertTrue(giftable(with(meal, new CompoundTag())), "the pot of a meal eaten up");
        assertFalse(giftable(with(meal, tag("{id: 'minecraft:rabbit_stew', count: 3}"))));
    }

    @Test
    void aJarWithHoneyOrAFishIsNoGiftADrunkUpOneIs() {
        DataComponentType<CompoundTag> fluid = data("supplementaries:soft_fluid_content");
        assertFalse(giftable(with(fluid, tag("{fluid: {id: 'minecraft:honey', count: 4}, capacity: 12}"))));
        assertFalse(giftable(with(fluid, tag("{fluid: {id: 'minecraft:honey'}, capacity: 12}"))), "one, the count left out");
        assertTrue(giftable(with(fluid, tag("{fluid: {id: 'moonlight:empty'}, capacity: 12}"))), "drunk to the bottom");
        assertTrue(giftable(with(fluid, tag("{fluid: {id: 'minecraft:honey', count: 0}, capacity: 12}"))));
        DataComponentType<CompoundTag> mob = data("supplementaries:mob_holder_content");
        assertFalse(giftable(with(mob, tag("{id: 'minecraft:cod', width: 0.5f, height: 0.3f, aquarium: 1b}"))));
    }

    @Test
    void whatCantBeReadIsTakenForFull() {
        Codec<String> broken = Codec.STRING.flatXmap(com.mojang.serialization.DataResult::success,
                value -> com.mojang.serialization.DataResult.error(() -> "no registry"));
        ItemStack jar = with(component("quark:item_count_unreadable", broken), "honey");
        assertTrue(giftable(jar), "a component the mod doesn't know");
        assertTrue(Contents.full(jar, component("quark:item_count_unreadable", broken), REGISTRIES));
        assertEquals(1, jar.getCount());
    }
}
