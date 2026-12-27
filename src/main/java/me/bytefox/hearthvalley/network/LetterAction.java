package me.bytefox.hearthvalley.network;

import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client → server: the player opened a letter in their book ({@link #READ}), took what came with it ({@link #TAKE}), or
 * threw away a colony's read letters with nothing left in them ({@link #CLEAR}, {@code id} the colony's).
 */
public record LetterAction(int id, int what) implements CustomPacketPayload {
    public static final int READ = 0;
    public static final int TAKE = 1;
    public static final int CLEAR = 2;
    public static final Type<LetterAction> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "letter"));

    public static final StreamCodec<RegistryFriendlyByteBuf, LetterAction> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, LetterAction::id,
            ByteBufCodecs.VAR_INT, LetterAction::what,
            LetterAction::new);

    @Override
    public Type<LetterAction> type() {
        return TYPE;
    }
}
