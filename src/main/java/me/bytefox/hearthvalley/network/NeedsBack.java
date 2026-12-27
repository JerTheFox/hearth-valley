package me.bytefox.hearthvalley.network;

import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client → server: the player wants everyone they hid from a colony's village page back. */
public record NeedsBack(int colonyId) implements CustomPacketPayload {
    public static final Type<NeedsBack> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "needs_back"));

    public static final StreamCodec<RegistryFriendlyByteBuf, NeedsBack> STREAM_CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, NeedsBack::colonyId, NeedsBack::new);

    @Override
    public Type<NeedsBack> type() {
        return TYPE;
    }
}
