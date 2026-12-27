package me.bytefox.hearthvalley.network;

import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client → server: the player looked at something new in their book about a colonist (the mouse over it): a taste's
 * item id, or {@code #level} for a friendship grown a level.
 */
public record BookSeen(int colonyId, int citizenId, String what) implements CustomPacketPayload {
    public static final Type<BookSeen> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "book_seen"));

    public static final StreamCodec<RegistryFriendlyByteBuf, BookSeen> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BookSeen::colonyId,
            ByteBufCodecs.VAR_INT, BookSeen::citizenId,
            ByteBufCodecs.stringUtf8(256), BookSeen::what,
            BookSeen::new);

    @Override
    public Type<BookSeen> type() {
        return TYPE;
    }
}
