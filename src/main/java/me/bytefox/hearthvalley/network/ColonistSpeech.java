package me.bytefox.hearthvalley.network;

import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: a colonist types or says a line. The client shows it over their head and copies it into the chat,
 * as the player chose in their settings.
 *
 * @param entity   the colonist's network id in the client's world, -1 if their body isn't loaded (chat only)
 * @param kind     {@link #LINE}, {@link #TYPING} or {@link #STOPPED}
 * @param line     what they say (empty unless a line)
 * @param chat     the chat copy, with their name (empty unless a line)
 * @param personal said to this player, not in passing to whoever stands near
 */
public record ColonistSpeech(int entity, int kind, Component line, Component chat, boolean personal) implements CustomPacketPayload {
    public static final int LINE = 0;
    public static final int TYPING = 1;
    public static final int STOPPED = 2;

    public static final Type<ColonistSpeech> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "speech"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ColonistSpeech> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ColonistSpeech::entity,
            ByteBufCodecs.VAR_INT, ColonistSpeech::kind,
            ComponentSerialization.TRUSTED_STREAM_CODEC, ColonistSpeech::line,
            ComponentSerialization.TRUSTED_STREAM_CODEC, ColonistSpeech::chat,
            ByteBufCodecs.BOOL, ColonistSpeech::personal,
            ColonistSpeech::new);

    @Override
    public Type<ColonistSpeech> type() {
        return TYPE;
    }
}
