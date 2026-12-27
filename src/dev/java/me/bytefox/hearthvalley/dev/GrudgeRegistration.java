package me.bytefox.hearthvalley.dev;

import com.minecolonies.api.colony.interactionhandling.registry.InteractionResponseHandlerEntry;
import com.minecolonies.apiimp.CommonMinecoloniesAPIImpl;
import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/** Spike 005b: registers {@link GrudgeInteraction} in MineColonies' interaction registry, under its namespace; and the trouble of MineColonies' own that {@code request} puts beside a request. */
@EventBusSubscriber(modid = HearthValley.MODID)
public final class GrudgeRegistration {
    private GrudgeRegistration() {
    }

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("minecolonies", GrudgeInteraction.TYPE);
        event.register(CommonMinecoloniesAPIImpl.INTERACTION_RESPONSE_HANDLERS, helper -> helper.register(id,
                new InteractionResponseHandlerEntry.Builder().setResponseHandlerProducer(GrudgeInteraction::new).setRegistryName(id).createEntry()));
        com.minecolonies.api.colony.interactionhandling.InteractionValidatorRegistry.registerStandardPredicate(GrudgeInteraction.VALIDATOR,
                citizen -> GrudgeInteraction.HOLDING.contains(citizen.getId()));
        com.minecolonies.api.colony.interactionhandling.InteractionValidatorRegistry.registerStandardPredicate(RequestSetup.THEIRS,
                citizen -> RequestSetup.theirs);
    }
}
