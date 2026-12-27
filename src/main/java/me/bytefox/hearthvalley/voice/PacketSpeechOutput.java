package me.bytefox.hearthvalley.voice;

import java.util.Collection;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.network.ColonistSpeech;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Colonists' words to the players' clients, which show them over the head and in the chat as each player chose. The
 * chat copy reads like player chat ({@code <Name> text}), the name in the colony's color with the job and colony on
 * hover; every line also goes to the server log, as player chat does.
 */
public final class PacketSpeechOutput implements SpeechOutput {
    @Override
    public void typing(ICitizenData citizen, Collection<ServerPlayer> audience, boolean on) {
        int entity = entity(citizen);
        if (entity >= 0) {
            send(audience, new ColonistSpeech(entity, on ? ColonistSpeech.TYPING : ColonistSpeech.STOPPED,
                    Component.empty(), Component.empty(), false));
        }
    }

    @Override
    public void line(ICitizenData citizen, Collection<ServerPlayer> audience, Component line, boolean personal) {
        HearthValley.LOGGER.info("[{}] <{}> {}", citizen.getColony().getName(), citizen.getName(), line.getString());
        Component chat = Component.translatable("chat.type.text", name(citizen), line);
        send(audience, new ColonistSpeech(entity(citizen), ColonistSpeech.LINE, line, chat, personal));
    }

    private static int entity(ICitizenData citizen) {
        return citizen.getEntity().map(body -> body.getId()).orElse(-1);
    }

    /** The colonist's name in the colony's color, the job and colony on hover. */
    private static Component name(ICitizenData citizen) {
        Component job = citizen.getJob() == null ? Component.translatable("hearthvalley.chat.no_job")
                : Component.translatable(citizen.getJob().getJobRegistryEntry().getTranslationKey());
        Component hover = Component.empty().append(job).append("\n" + citizen.getColony().getName());
        ChatFormatting color = citizen.getColony().getTeamColonyColor();
        return Component.literal(citizen.getName()).withStyle(style -> {
            style = style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, hover));
            return color != null && color.isColor() && color != ChatFormatting.WHITE ? style.withColor(color) : style;
        });
    }

    private static void send(Collection<ServerPlayer> audience, ColonistSpeech speech) {
        for (ServerPlayer player : audience) {
            PacketDistributor.sendToPlayer(player, speech);
        }
    }
}
