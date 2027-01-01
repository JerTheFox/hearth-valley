package me.bytefox.hearthvalley.network;

import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.book.ChroniclePages;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;

/** Client → server: the player turns to a page of a colony's chronicle, or has read of a season's end. */
public record ChronicleRequest(int colonyId, ChroniclePages.Ask what, int number) implements CustomPacketPayload {
    public static final Type<ChronicleRequest> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "chronicle_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ChronicleRequest> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ChronicleRequest::colonyId,
            NeoForgeStreamCodecs.enumCodec(ChroniclePages.Ask.class), ChronicleRequest::what,
            ByteBufCodecs.VAR_INT, ChronicleRequest::number,
            ChronicleRequest::new);

    @Override
    public Type<ChronicleRequest> type() {
        return TYPE;
    }
}
