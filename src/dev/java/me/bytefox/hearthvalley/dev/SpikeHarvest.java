package me.bytefox.hearthvalley.dev;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.loot.IGlobalLootModifier;
import net.neoforged.neoforge.common.loot.LootModifier;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;

/** Spike 006: one more wheat from ripe wheat while {@link #on}; its JSON lives in {@code src/dev/resources}. */
@EventBusSubscriber(modid = HearthValley.MODID)
public final class SpikeHarvest extends LootModifier {
    static final MapCodec<SpikeHarvest> CODEC = RecordCodecBuilder.mapCodec(instance -> codecStart(instance).apply(instance, SpikeHarvest::new));
    static volatile boolean on;
    static volatile boolean sawPlayer;

    SpikeHarvest(LootItemCondition[] conditions) {
        super(conditions);
    }

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(NeoForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS,
                helper -> helper.register(ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "spike_harvest"), CODEC));
    }

    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext context) {
        if (on && loot.stream().anyMatch(s -> s.is(Items.WHEAT))) {
            sawPlayer = context.getParamOrNull(LootContextParams.THIS_ENTITY) instanceof ServerPlayer;
            loot.add(new ItemStack(Items.WHEAT));
        }
        return loot;
    }

    @Override
    public MapCodec<? extends IGlobalLootModifier> codec() {
        return CODEC;
    }
}
