package me.bytefox.hearthvalley.network;

import java.util.List;

import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client → server: the player hid those who need them from the village page for a day: one, or a whole group as it is
 * now, by {@code MayorBook.Needed.id()}.
 */
public record NeedsAside(int colonyId, List<String> needs) implements CustomPacketPayload {
    /** More than the colonists and the quarrels of a large colony. */
    public static final int MOST = 1024;
    public static final Type<NeedsAside> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "needs_aside"));

    public static final StreamCodec<RegistryFriendlyByteBuf, NeedsAside> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, NeedsAside::colonyId,
            ByteBufCodecs.stringUtf8(64).apply(ByteBufCodecs.list(MOST)), NeedsAside::needs,
            NeedsAside::new);

    @Override
    public Type<NeedsAside> type() {
        return TYPE;
    }
}
