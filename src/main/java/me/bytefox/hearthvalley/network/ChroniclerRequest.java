package me.bytefox.hearthvalley.network;

import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client → server: the player hands a colony's chronicle to the colonist with this number in it; 0 only asks who there is. */
public record ChroniclerRequest(int colonyId, int number) implements CustomPacketPayload {
    public static final Type<ChroniclerRequest> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "chronicler_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ChroniclerRequest> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ChroniclerRequest::colonyId,
            ByteBufCodecs.VAR_INT, ChroniclerRequest::number,
            ChroniclerRequest::new);

    @Override
    public Type<ChroniclerRequest> type() {
        return TYPE;
    }
}
