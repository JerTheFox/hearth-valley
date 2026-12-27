package me.bytefox.hearthvalley.gifts;

import java.util.List;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CollectionTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;

/**
 * Whether another mod's item has something inside that would be gone with it. Most such items open their slots to
 * everyone through NeoForge; a few keep what they hold only in a component of their own, listed here by id and read as it
 * would be saved, so none of those mods is needed to build or to run.
 */
final class Contents {
    private static final List<ResourceLocation> HOLDING = java.util.stream.Stream.of(
            "quark:stored_item", "tide:bait_contents", "tide:satchel_contents", "farmersdelight:meal",
            "supplementaries:soft_fluid_content", "supplementaries:mob_holder_content").map(ResourceLocation::parse).toList();

    private Contents() {
    }

    static boolean inside(ItemStack stack, HolderLookup.Provider registries) {
        var slots = stack.getCapability(Capabilities.ItemHandler.ITEM);
        if (slots != null) {
            for (int slot = 0; slot < slots.getSlots(); slot++) {
                if (!slots.getStackInSlot(slot).isEmpty()) {
                    return true;
                }
            }
        }
        return HOLDING.stream().map(BuiltInRegistries.DATA_COMPONENT_TYPE::get)
                .anyMatch(type -> type != null && stack.has(type) && full(stack, type, registries));
    }

    /** Whether the component holds anything; one that can't be read is taken for full, so nothing is lost. */
    static <T> boolean full(ItemStack stack, DataComponentType<T> type, HolderLookup.Provider registries) {
        T value = stack.get(type);
        return value != null && type.codecOrThrow().encodeStart(registries.createSerializationContext(NbtOps.INSTANCE), value)
                .result().map(saved -> !empty(saved)).orElse(true);
    }

    /** Nothing saved, a stack or a fluid of none, or a holder of only such. */
    private static boolean empty(Tag saved) {
        if (saved instanceof CollectionTag<?> list) {
            return list.stream().allMatch(Contents::empty);
        }
        if (!(saved instanceof CompoundTag tag)) {
            return false;
        }
        // A Supplementaries jar drunk to the bottom keeps its component, with no fluid in it.
        if (tag.contains("fluid", Tag.TAG_COMPOUND)) {
            return empty(tag.getCompound("fluid"));
        }
        return tag.contains("count", Tag.TAG_ANY_NUMERIC) && tag.getInt("count") == 0 || tag.getString("id").equals("moonlight:empty")
                || tag.getAllKeys().stream().allMatch(key -> empty(tag.get(key)));
    }
}
