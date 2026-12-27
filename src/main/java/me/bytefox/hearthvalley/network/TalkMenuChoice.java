package me.bytefox.hearthvalley.network;

import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client → server: the player picked something to say in the talk menu. */
public record TalkMenuChoice(int colonyId, int citizenId, String option) implements CustomPacketPayload {
    public static final Type<TalkMenuChoice> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "talk_choice"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TalkMenuChoice> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, TalkMenuChoice::colonyId,
            ByteBufCodecs.VAR_INT, TalkMenuChoice::citizenId,
            ByteBufCodecs.STRING_UTF8, TalkMenuChoice::option,
            TalkMenuChoice::new);

    @Override
    public Type<TalkMenuChoice> type() {
        return TYPE;
    }
}
