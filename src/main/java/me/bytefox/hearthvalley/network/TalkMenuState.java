package me.bytefox.hearthvalley.network;

import java.util.List;

import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: the talk menu, with what the colonist just said.
 *
 * @param open       true opens the menu; false only shows the answer if the menu for this colonist is open
 * @param typing     the colonist is about to answer: dots instead of the line, choices wait
 * @param halfHearts friendship in half hearts, 0 to 10
 * @param titles     the titles the colonist has from holidays
 */
public record TalkMenuState(int colonyId, int citizenId, String name, String jobKey, Component line, boolean open,
                            List<String> options, int halfHearts, boolean typing, List<String> titles) implements CustomPacketPayload {
    public static final Type<TalkMenuState> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "talk_menu"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TalkMenuState> STREAM_CODEC = StreamCodec.of(
            (buf, state) -> {
                buf.writeVarInt(state.colonyId());
                buf.writeVarInt(state.citizenId());
                buf.writeUtf(state.name());
                buf.writeUtf(state.jobKey());
                ComponentSerialization.STREAM_CODEC.encode(buf, state.line());
                buf.writeBoolean(state.open());
                buf.writeCollection(state.options(), (out, option) -> out.writeUtf(option));
                buf.writeVarInt(state.halfHearts());
                buf.writeBoolean(state.typing());
                buf.writeCollection(state.titles(), (out, title) -> out.writeUtf(title));
            },
            buf -> new TalkMenuState(buf.readVarInt(), buf.readVarInt(), buf.readUtf(), buf.readUtf(),
                    ComponentSerialization.STREAM_CODEC.decode(buf), buf.readBoolean(), buf.readList(in -> in.readUtf()), buf.readVarInt(),
                    buf.readBoolean(), buf.readList(in -> in.readUtf())));

    @Override
    public Type<TalkMenuState> type() {
        return TYPE;
    }
}
