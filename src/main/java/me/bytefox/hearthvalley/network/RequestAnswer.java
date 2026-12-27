package me.bytefox.hearthvalley.network;

import java.util.UUID;

import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.requests.Answer;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client → server: what the player says to a colonist about a request, their own or one they are part of. A friend of the
 * colony may too, whom MineColonies' own message refuses.
 */
public record RequestAnswer(UUID request, int citizen, Answer answer) implements CustomPacketPayload {
    public static final Type<RequestAnswer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "request_answer"));

    public static final StreamCodec<RegistryFriendlyByteBuf, RequestAnswer> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, RequestAnswer::request, ByteBufCodecs.VAR_INT, RequestAnswer::citizen, Answer.STREAM_CODEC, RequestAnswer::answer, RequestAnswer::new);

    @Override
    public Type<RequestAnswer> type() {
        return TYPE;
    }
}
