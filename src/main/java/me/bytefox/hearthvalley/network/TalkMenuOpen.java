package me.bytefox.hearthvalley.network;

import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client → server: the player clicked a colonist the way that opens the talk menu (the client knows its settings). */
public record TalkMenuOpen(int colonyId, int citizenId) implements CustomPacketPayload {
    public static final Type<TalkMenuOpen> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "talk_open"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TalkMenuOpen> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, TalkMenuOpen::colonyId,
            ByteBufCodecs.VAR_INT, TalkMenuOpen::citizenId,
            TalkMenuOpen::new);

    @Override
    public Type<TalkMenuOpen> type() {
        return TYPE;
    }
}
