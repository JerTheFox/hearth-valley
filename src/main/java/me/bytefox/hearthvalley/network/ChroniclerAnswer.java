package me.bytefox.hearthvalley.network;

import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.book.Chroniclers;
import me.bytefox.hearthvalley.chronicle.VillageChronicle.Handed;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: who there is to write a colony's chronicle, as it stands after what was asked.
 *
 * @param number whom the player handed it to, 0 if they only asked
 * @param handed what came of it, null if they only asked
 * @param page   null if there is none, or not for them
 */
public record ChroniclerAnswer(int colonyId, int number, Handed handed, Chroniclers.Page page) implements CustomPacketPayload {
    public static final Type<ChroniclerAnswer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "chronicler_answer"));

    public static final StreamCodec<RegistryFriendlyByteBuf, ChroniclerAnswer> STREAM_CODEC = StreamCodec.of(
            (buf, answer) -> {
                buf.writeVarInt(answer.colonyId());
                buf.writeVarInt(answer.number());
                buf.writeNullable(answer.handed(), (out, handed) -> out.writeEnum(handed));
                Chroniclers.Page page = answer.page();
                buf.writeBoolean(page != null);
                if (page != null) {
                    buf.writeVarInt(page.chronicler());
                    buf.writeBoolean(page.may());
                    buf.writeCollection(page.writers(), (out, one) -> writeWriter(buf, one));
                }
            },
            buf -> new ChroniclerAnswer(buf.readVarInt(), buf.readVarInt(), buf.readNullable(in -> in.readEnum(Handed.class)),
                    !buf.readBoolean() ? null : new Chroniclers.Page(buf.readVarInt(), buf.readBoolean(), buf.readList(in -> readWriter(buf)))));

    private static void writeWriter(RegistryFriendlyByteBuf buf, Chroniclers.Writer one) {
        buf.writeVarInt(one.number());
        buf.writeUtf(one.name());
        buf.writeUtf(one.job());
        buf.writeUtf(one.character());
        buf.writeVarInt(one.year());
        ComponentSerialization.STREAM_CODEC.encode(buf, one.sample());
    }

    private static Chroniclers.Writer readWriter(RegistryFriendlyByteBuf buf) {
        return new Chroniclers.Writer(buf.readVarInt(), buf.readUtf(), buf.readUtf(), buf.readUtf(), buf.readVarInt(), ComponentSerialization.STREAM_CODEC.decode(buf));
    }

    @Override
    public Type<ChroniclerAnswer> type() {
        return TYPE;
    }
}
