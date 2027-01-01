package me.bytefox.hearthvalley.network;

import java.util.List;

import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.book.ChroniclePages;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.chronicle.Kind;
import me.bytefox.hearthvalley.chronicle.VillageChronicle.Numbers;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Server → client: the page of the chronicle the player turned to, with what they asked, for they may have turned
 * further since; {@code page} is null if there is none, or not for them.
 */
public record ChronicleAnswer(ChronicleRequest asked, ChroniclePages.Page page) implements CustomPacketPayload {
    public static final Type<ChronicleAnswer> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "chronicle_answer"));

    private static final StreamCodec<RegistryFriendlyByteBuf, List<Component>> TEXTS = ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list());
    private static final StreamCodec<RegistryFriendlyByteBuf, List<ChroniclePages.Line>> LINES =
            StreamCodec.of(ChronicleAnswer::writeLine, ChronicleAnswer::readLine).apply(ByteBufCodecs.list());
    private static final StreamCodec<RegistryFriendlyByteBuf, List<ChroniclePages.Season>> SEASONS =
            StreamCodec.of(ChronicleAnswer::writeSeason, ChronicleAnswer::readSeason).apply(ByteBufCodecs.list());

    public static final StreamCodec<RegistryFriendlyByteBuf, ChronicleAnswer> STREAM_CODEC = StreamCodec.of(
            (buf, answer) -> {
                ChronicleRequest.STREAM_CODEC.encode(buf, answer.asked());
                buf.writeBoolean(answer.page() != null);
                switch (answer.page()) {
                    case ChroniclePages.Year year -> writeYear(buf, year);
                    case ChroniclePages.Former former -> buf.writeCollection(former.all(), (out, one) -> {
                        out.writeVarInt(one.number());
                        out.writeUtf(one.name());
                        out.writeUtf(one.job());
                        MayorBookContents.writeDate(out, one.died());
                    });
                    case ChroniclePages.Past past -> {
                        buf.writeVarInt(past.number());
                        buf.writeUtf(past.name());
                        buf.writeBoolean(past.dead());
                        buf.writeUtf(past.job());
                        MayorBookContents.writeDate(buf, past.born());
                        MayorBookContents.writeDate(buf, past.died());
                        LINES.encode(buf, past.lines());
                    }
                    case null -> {
                    }
                }
            },
            buf -> {
                ChronicleRequest asked = ChronicleRequest.STREAM_CODEC.decode(buf);
                return new ChronicleAnswer(asked, !buf.readBoolean() ? null : switch (asked.what()) {
                    case YEAR -> readYear(buf);
                    case FORMER -> new ChroniclePages.Former(buf.readList(in ->
                            new ChroniclePages.Departed(in.readVarInt(), in.readUtf(), in.readUtf(), MayorBookContents.readDate(in))));
                    case PAST -> new ChroniclePages.Past(buf.readVarInt(), buf.readUtf(), buf.readBoolean(), buf.readUtf(), MayorBookContents.readDate(buf),
                            MayorBookContents.readDate(buf), LINES.decode(buf));
                    case SEEN -> null;
                });
            });

    private static void writeYear(RegistryFriendlyByteBuf buf, ChroniclePages.Year year) {
        buf.writeVarInt(year.year());
        buf.writeVarInt(year.first());
        buf.writeVarInt(year.last());
        MayorBookContents.writeDate(buf, year.today());
        MayorBookContents.writeDate(buf, year.begins());
        buf.writeBoolean(year.chronicler() != null);
        if (year.chronicler() != null) {
            buf.writeVarInt(year.chronicler().number());
            buf.writeUtf(year.chronicler().name());
        }
        SEASONS.encode(buf, year.seasons());
    }

    private static ChroniclePages.Year readYear(RegistryFriendlyByteBuf buf) {
        return new ChroniclePages.Year(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), MayorBookContents.readDate(buf), MayorBookContents.readDate(buf),
                buf.readBoolean() ? new ChroniclePages.Name(buf.readVarInt(), buf.readUtf()) : null, SEASONS.decode(buf));
    }

    private static void writeSeason(RegistryFriendlyByteBuf buf, ChroniclePages.Season season) {
        buf.writeEnum(season.state());
        Numbers numbers = season.numbers();
        for (int number : new int[] {numbers.arrived(), numbers.born(), numbers.grownUp(), numbers.died(), numbers.returned()}) {
            buf.writeVarInt(number);
        }
        // Nobody knows: -1 goes as 0.
        buf.writeVarInt(season.residents() + 1);
        LINES.encode(buf, season.lines());
        buf.writeVarInt(season.left());
        TEXTS.encode(buf, season.end());
    }

    private static ChroniclePages.Season readSeason(RegistryFriendlyByteBuf buf) {
        return new ChroniclePages.Season(buf.readEnum(ChroniclePages.State.class),
                new Numbers(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt()), buf.readVarInt() - 1,
                LINES.decode(buf), buf.readVarInt(), TEXTS.decode(buf));
    }

    private static void writeLine(RegistryFriendlyByteBuf buf, ChroniclePages.Line line) {
        MayorBookContents.writeDate(buf, line.date());
        buf.writeEnum(line.kind());
        buf.writeBoolean(line.personal());
        ComponentSerialization.STREAM_CODEC.encode(buf, line.fact());
        TEXTS.encode(buf, line.words());
    }

    private static ChroniclePages.Line readLine(RegistryFriendlyByteBuf buf) {
        return new ChroniclePages.Line(MayorBookContents.readDate(buf), buf.readEnum(Kind.class), buf.readBoolean(),
                ComponentSerialization.STREAM_CODEC.decode(buf), TEXTS.decode(buf));
    }

    @Override
    public Type<ChronicleAnswer> type() {
        return TYPE;
    }
}
