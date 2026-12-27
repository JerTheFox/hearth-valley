package me.bytefox.hearthvalley.network;

import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Client → server: the player pressed a button of today's holiday in the mayor's book. {@code what} is the holiday's own,
 * see {@code HolidayActivity.ask}.
 */
public record HolidayRequest(int colonyId, String what) implements CustomPacketPayload {
    public static final int LONGEST = 128;
    public static final Type<HolidayRequest> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "holiday_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, HolidayRequest> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, HolidayRequest::colonyId,
            ByteBufCodecs.stringUtf8(LONGEST), HolidayRequest::what,
            HolidayRequest::new);

    @Override
    public Type<HolidayRequest> type() {
        return TYPE;
    }
}
