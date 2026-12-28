package me.bytefox.hearthvalley.client;

import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import me.bytefox.hearthvalley.bubbles.SpeechBubbles;
import me.bytefox.hearthvalley.requests.window.RequestInteraction;
import me.bytefox.hearthvalley.requests.window.RequestMarks;
import net.minecraft.client.Minecraft;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/** Client only: the Config button in the mod list opens the player's own settings; speech bubbles are drawn. */
public final class ClientSetup {
    private ClientSetup() {
    }

    public static void init(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        container.getEventBus().addListener((net.neoforged.neoforge.client.event.RegisterMenuScreensEvent event) ->
                event.register(me.bytefox.hearthvalley.gifts.GiftMenu.TYPE.get(), GiftScreen::new));
        container.getEventBus().addListener((net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent event) ->
                event.registerBlock(new Crumbs(), me.bytefox.hearthvalley.calendar.GiftBoxBlock.BOX.get(),
                        me.bytefox.hearthvalley.box.PresentBoxBlock.BOX.get()));
        // MineColonies draws colonists at different heights, while the entity itself stays the same.
        SpeechBubbles.drawnScale(entity -> entity instanceof AbstractEntityCitizen citizen && citizen.getCitizenDataView() != null
                ? citizen.getCitizenDataView().getHeightModifier() : 1);
        SpeechBubbles.room(RequestMarks::room);
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent event) -> RequestMarks.render(event));
        NeoForge.EVENT_BUS.addListener((RenderLevelStageEvent event) -> SpeechBubbles.render(event));
        NeoForge.EVENT_BUS.addListener((RenderGuiEvent.Pre event) -> SpeechBubbles.renderOnScreen(event));
        NeoForge.EVENT_BUS.addListener((RenderGuiEvent.Post event) -> BlockLabel.render(event.getGuiGraphics()));
        RequestInteraction.client(() -> Minecraft.getInstance().player == null ? null : Minecraft.getInstance().player.getUUID(), RequestRefusals::closing);
        NeoForge.EVENT_BUS.addListener((ClientChatReceivedEvent.System event) -> RequestRefusals.chat(event));
        NeoForge.EVENT_BUS.addListener((ClientChatReceivedEvent.System event) ->
                event.setMessage(TalkHint.said(event.getMessage(), ClientSettings.SWAP_TALK_CLICK.get())));
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> SpeechBubbles.clear());
        // A new world or a respawn reuses entity ids: a bubble left over would show over someone else.
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.Clone event) -> SpeechBubbles.clear());
    }
}
