package me.bytefox.hearthvalley.network;

import java.util.List;
import java.util.UUID;

import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.requests.Answer;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → client: what the colonist says to an answer, in the window it was given in; with no more buttons the window closes. */
public record RequestReply(UUID request, Component words, List<Answer> answers) implements CustomPacketPayload {
    public static final Type<RequestReply> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "request_reply"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestReply> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, RequestReply::request, ComponentSerialization.TRUSTED_STREAM_CODEC, RequestReply::words,
            Answer.STREAM_CODEC.apply(ByteBufCodecs.list()), RequestReply::answers, RequestReply::new);

    @Override
    public Type<RequestReply> type() {
        return TYPE;
    }
}
