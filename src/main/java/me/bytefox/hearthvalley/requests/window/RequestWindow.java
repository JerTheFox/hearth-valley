package me.bytefox.hearthvalley.requests.window;

import java.util.List;
import java.util.function.Function;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.interactionhandling.InteractionValidatorRegistry;
import com.minecolonies.api.colony.interactionhandling.registry.InteractionResponseHandlerEntry;
import com.minecolonies.apiimp.CommonMinecoloniesAPIImpl;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.events.Guarded;
import me.bytefox.hearthvalley.requests.RequestWorld;
import me.bytefox.hearthvalley.requests.WindowEntry;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.RegisterEvent;

/** Colonists' requests in the game: MineColonies learns of {@link RequestInteraction}, and gives one to whoever asks for something. */
public final class RequestWindow implements RequestWorld {
    static final Component VALIDATOR = Component.literal("hearthvalley:request");
    /** A window opens within a few blocks, and the colonist may walk on a little while the player reads. */
    private static final double REACH = 10;
    private static final Guarded LOOK = new Guarded("Requests in MineColonies' window");

    private static boolean registered;

    /** @param entries what there is to see of a colonist's requests */
    public static void register(IEventBus modBus, Function<ICitizenData, List<WindowEntry>> entries) {
        RequestInteraction.source = entries;
        // MineColonies looks for interactions under its own name only.
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("minecolonies", RequestInteraction.TYPE);
        Guarded register = new Guarded("Requests' registration with MineColonies");
        modBus.addListener((RegisterEvent event) -> register.run(() -> event.register(CommonMinecoloniesAPIImpl.INTERACTION_RESPONSE_HANDLERS, helper -> {
            helper.register(id, new InteractionResponseHandlerEntry.Builder().setResponseHandlerProducer(RequestInteraction::new)
                    .setRegistryName(id).createEntry());
            InteractionValidatorRegistry.registerStandardPredicate(VALIDATOR, RequestWindow::has);
            registered = true;
        })));
    }

    /** Whatever goes wrong here, MineColonies goes on saving and sending its colonist. */
    static List<WindowEntry> entries(ICitizenData citizen) {
        List<List<WindowEntry>> found = new java.util.ArrayList<>();
        LOOK.run(() -> found.add(RequestInteraction.source.apply(citizen)));
        return found.isEmpty() ? List.of() : found.getFirst();
    }

    static boolean has(ICitizenData citizen) {
        return !entries(citizen).isEmpty();
    }

    @Override
    public boolean works() {
        return registered && LOOK.on();
    }

    @Override
    public void show(ICitizenData citizen) {
        keep(citizen);
        // MineColonies would wait five seconds with a new one.
        citizen.markDirty(0);
    }

    @Override
    public void keep(ICitizenData citizen) {
        // Nothing happens if it is there.
        if (has(citizen)) {
            citizen.triggerInteraction(new RequestInteraction(citizen));
        }
    }

    @Override
    public boolean awake(ICitizenData citizen) {
        return Colonies.awake(citizen) || citizen.getCitizenDiseaseHandler() != null && citizen.getCitizenDiseaseHandler().isSick();
    }

    @Override
    public boolean near(ICitizenData citizen, ServerPlayer player) {
        return citizen.getEntity().filter(body -> body.isAlive() && body.level() == player.level() && body.distanceTo(player) <= REACH).isPresent();
    }

    @Override
    public boolean beenToNether(ServerPlayer player) {
        ServerLevel nether = player.server.getLevel(Level.NETHER);
        AdvancementHolder entered = player.server.getAdvancements().get(ResourceLocation.withDefaultNamespace("story/enter_the_nether"));
        return nether != null && player.server.isLevelEnabled(nether) && (player.level().dimension() == Level.NETHER
                || entered != null && player.getAdvancements().getOrStartProgress(entered).isDone());
    }

    @Override
    public boolean monsters(IColony colony) {
        // The server's own switch is false on peaceful too.
        return !(colony.getWorld() instanceof ServerLevel level)
                || level.getServer().isSpawningMonsters() && level.getGameRules().getBoolean(GameRules.RULE_DOMOBSPAWNING);
    }
}
