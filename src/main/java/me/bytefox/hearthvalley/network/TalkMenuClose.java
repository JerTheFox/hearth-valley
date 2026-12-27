package me.bytefox.hearthvalley.network;

import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client → server: the player closed the talk menu with this colonist, who may go back to work. */
public record TalkMenuClose(int colonyId, int citizenId) implements CustomPacketPayload {
    public static final Type<TalkMenuClose> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "talk_close"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TalkMenuClose> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, TalkMenuClose::colonyId,
            ByteBufCodecs.VAR_INT, TalkMenuClose::citizenId,
            TalkMenuClose::new);

    @Override
    public Type<TalkMenuClose> type() {
        return TYPE;
    }
}
