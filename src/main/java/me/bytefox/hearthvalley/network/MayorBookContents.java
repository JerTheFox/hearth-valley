package me.bytefox.hearthvalley.network;

import java.util.List;
import java.util.Optional;

import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.api.FeedEntry;
import me.bytefox.hearthvalley.bonus.ColonyLife;
import me.bytefox.hearthvalley.bonus.Effect;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Server → client: what is in the player's mayor's book; the client lays it out on the pages and opens it. */
public record MayorBookContents(MayorBook.Contents contents) implements CustomPacketPayload {
    public static final Type<MayorBookContents> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "mayor_book"));

    /** Before the codec of the whole, which uses it. */
    private static final StreamCodec<RegistryFriendlyByteBuf, List<MayorBook.Asked>> ASKED =
            StreamCodec.of(MayorBookContents::writeAsked, MayorBookContents::readAsked).apply(ByteBufCodecs.list());

    public static final StreamCodec<RegistryFriendlyByteBuf, MayorBookContents> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> {
                MayorBook.Contents contents = packet.contents();
                buf.writeCollection(contents.friends(), (out, friend) -> {
                    out.writeUtf(friend.colony());
                    out.writeVarInt(friend.colonyId());
                    out.writeVarInt(friend.citizenId());
                    out.writeUtf(friend.name());
                    out.writeUtf(friend.jobKey());
                    out.writeVarInt(friend.halfHearts());
                    out.writeVarInt(friend.days());
                    out.writeUtf(friend.status());
                    out.writeBoolean(friend.newLevel());
                    out.writeBoolean(friend.birthday());
                    out.writeBoolean(friend.sick());
                    out.writeBoolean(friend.child());
                    writePlace(out, friend.place());
                });
                buf.writeCollection(contents.album(), (out, known) -> {
                    out.writeVarInt(known.colonyId());
                    out.writeVarInt(known.citizenId());
                    out.writeUtf(known.name());
                    out.writeCollection(known.tastes(), (o, items) -> o.writeCollection(items, (i, id) -> i.writeUtf(id)));
                    out.writeVarInt(known.giftsThisWeek());
                    out.writeVarInt(known.giftIn());
                    out.writeUtf(known.praise());
                    out.writeVarInt(known.praiseIn());
                    writeIds(out, known.friends());
                    writeIds(out, known.odds());
                    writeNames(out, known.newTastes());
                    writeDate(out, known.birthday());
                    out.writeUtf(known.character());
                    out.writeVarInt(known.past());
                });
                buf.writeVarInt(contents.albumPercent());
                buf.writeCollection(contents.villages(), MayorBookContents::writeVillage);
                buf.writeCollection(contents.calendars(), (out, calendar) -> {
                    out.writeUtf(calendar.colony());
                    out.writeVarInt(calendar.colonyId());
                    writeDate(out, calendar.date());
                    out.writeBoolean(calendar.today());
                    out.writeUtf(calendar.holiday());
                    out.writeVarInt(calendar.seasonDays());
                    out.writeCollection(calendar.holidays(), MayorBookContents::writeDay);
                    out.writeCollection(calendar.birthdays(), (o, birthday) -> {
                        o.writeVarInt(birthday.day());
                        o.writeVarInt(birthday.citizenId());
                    });
                    writeYear(out, calendar.year());
                    writeYear(out, calendar.last());
                    writeNames(out, calendar.departed());
                    writeFestivity(out, calendar.festivity());
                    out.writeCollection(calendar.past(), (o, past) -> {
                        o.writeVarInt(past.year());
                        o.writeUtf(past.holiday());
                        o.writeUtf(past.event());
                        writeNames(o, past.names());
                    });
                    out.writeCollection(calendar.titles(), (o, title) -> {
                        o.writeVarInt(title.citizenId());
                        o.writeUtf(title.holiday());
                        o.writeVarInt(title.percent());
                    });
                });
                buf.writeCollection(contents.letters(), (out, letter) -> {
                    out.writeVarInt(letter.id());
                    out.writeUtf(letter.author());
                    out.writeUtf(letter.key());
                    out.writeUtf(letter.holiday());
                    out.writeUtf(letter.present(), 32767);
                    out.writeBoolean(letter.read());
                    out.writeBoolean(letter.taken());
                    writeDate(out, letter.date());
                    out.writeVarInt(letter.colony());
                });
                writeBoard(buf, contents.requests());
                buf.writeVarInt(contents.chronicle().colonyId());
                // Nothing unread: -1 goes as 0.
                buf.writeVarInt(contents.chronicle().unread() + 1);
            },
            buf -> new MayorBookContents(new MayorBook.Contents(
                    buf.readList(in -> new MayorBook.Friend(in.readUtf(), in.readVarInt(), in.readVarInt(), in.readUtf(), in.readUtf(),
                            in.readVarInt(), in.readVarInt(), in.readUtf(), in.readBoolean(), in.readBoolean(), in.readBoolean(), in.readBoolean(), readPlace(in))),
                    buf.readList(in -> new MayorBook.Known(in.readVarInt(), in.readVarInt(), in.readUtf(),
                            in.readList(o -> o.readList(i -> i.readUtf())), in.readVarInt(), in.readVarInt(), in.readUtf(), in.readVarInt(),
                            readIds(in), readIds(in), readNames(in),
                            readDate(in), in.readUtf(), in.readVarInt())),
                    buf.readVarInt(),
                    buf.readList(MayorBookContents::readVillage),
                    buf.readList(in -> new MayorBook.Calendar(in.readUtf(), in.readVarInt(), readDate(in), in.readBoolean(), in.readUtf(), in.readVarInt(),
                            in.readList(MayorBookContents::readDay),
                            in.readList(i -> new MayorBook.Birthday(i.readVarInt(), i.readVarInt())), readYear(in), readYear(in),
                            readNames(in), readFestivity(in),
                            in.readList(i -> new MayorBook.Past(i.readVarInt(), i.readUtf(), i.readUtf(), readNames(i))),
                            in.readList(i -> new MayorBook.Title(i.readVarInt(), i.readUtf(), i.readVarInt())))),
                    buf.readList(in -> new MayorBook.Letter(in.readVarInt(), in.readUtf(), in.readUtf(), in.readUtf(), in.readUtf(32767),
                            in.readBoolean(), in.readBoolean(), readDate(in), in.readVarInt())),
                    readBoard(buf),
                    new MayorBook.Chronicle(buf.readVarInt(), buf.readVarInt() - 1))));

    private static void writeBoard(RegistryFriendlyByteBuf buf, MayorBook.Board board) {
        buf.writeVarInt(board.most());
        buf.writeVarInt(board.freeDays());
        buf.writeVarInt(board.waryDays());
        ASKED.encode(buf, board.all());
    }

    private static MayorBook.Board readBoard(RegistryFriendlyByteBuf buf) {
        return new MayorBook.Board(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), ASKED.decode(buf));
    }

    private static void writeAsked(RegistryFriendlyByteBuf buf, MayorBook.Asked asked) {
        buf.writeVarInt(asked.colonyId());
        buf.writeEnum(asked.standing());
        buf.writeUtf(asked.kind());
        buf.writeVarInt(asked.author());
        buf.writeUtf(asked.name());
        buf.writeVarInt(asked.due());
        ComponentSerialization.STREAM_CODEC.encode(buf, asked.what());
        buf.writeVarInt(asked.count());
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, asked.icon());
        buf.writeVarInt(asked.have());
        ItemStack.OPTIONAL_LIST_STREAM_CODEC.encode(buf, asked.money());
        ComponentSerialization.OPTIONAL_STREAM_CODEC.encode(buf, Optional.ofNullable(asked.whose()));
        buf.writeUtf(asked.taker());
        buf.writeCollection(asked.people(), (out, side) -> {
            out.writeVarInt(side.citizenId());
            out.writeUtf(side.name());
            out.writeBoolean(side.done());
            out.writeBoolean(side.tomorrow());
        });
        buf.writeVarInt(asked.mistakes());
        buf.writeVarInt(asked.allowed());
        buf.writeUtf(asked.ending());
    }

    private static MayorBook.Asked readAsked(RegistryFriendlyByteBuf buf) {
        return new MayorBook.Asked(buf.readVarInt(), buf.readEnum(MayorBook.Standing.class), buf.readUtf(), buf.readVarInt(), buf.readUtf(), buf.readVarInt(),
                ComponentSerialization.STREAM_CODEC.decode(buf), buf.readVarInt(), ItemStack.OPTIONAL_STREAM_CODEC.decode(buf), buf.readVarInt(),
                ItemStack.OPTIONAL_LIST_STREAM_CODEC.decode(buf), ComponentSerialization.OPTIONAL_STREAM_CODEC.decode(buf).orElse(null), buf.readUtf(),
                buf.readList(in -> new MayorBook.Side(in.readVarInt(), in.readUtf(), in.readBoolean(), in.readBoolean())),
                buf.readVarInt(), buf.readVarInt(), buf.readUtf());
    }

    private static void writePlace(FriendlyByteBuf out, MayorBook.Place place) {
        out.writeBoolean(place != null);
        if (place != null) {
            out.writeUtf(place.building());
            // Another dimension's -1 goes as 0.
            out.writeVarInt(place.away() + 1);
            out.writeByte(place.direction());
        }
    }

    private static MayorBook.Place readPlace(FriendlyByteBuf in) {
        return in.readBoolean() ? new MayorBook.Place(in.readUtf(), in.readVarInt() - 1, in.readByte()) : null;
    }

    static void writeDate(FriendlyByteBuf out, MayorBook.Date date) {
        out.writeBoolean(date != null);
        if (date != null) {
            out.writeVarInt(date.season());
            out.writeVarInt(date.day());
            out.writeVarInt(date.year());
        }
    }

    static MayorBook.Date readDate(FriendlyByteBuf in) {
        return in.readBoolean() ? new MayorBook.Date(in.readVarInt(), in.readVarInt(), in.readVarInt()) : null;
    }

    private static void writeFestivity(FriendlyByteBuf out, MayorBook.Festivity festivity) {
        out.writeBoolean(festivity != null);
        if (festivity != null) {
            out.writeUtf(festivity.state());
            out.writeCollection(festivity.people(), (o, one) -> {
                o.writeVarInt(one.citizenId());
                o.writeUtf(one.name());
                o.writeUtf(one.note());
            });
        }
    }

    private static MayorBook.Festivity readFestivity(FriendlyByteBuf in) {
        return in.readBoolean() ? new MayorBook.Festivity(in.readUtf(),
                in.readList(i -> new MayorBook.Somebody(i.readVarInt(), i.readUtf(), i.readUtf()))) : null;
    }

    private static void writeDay(FriendlyByteBuf out, MayorBook.Day day) {
        out.writeVarInt(day.day());
        out.writeUtf(day.what());
    }

    private static MayorBook.Day readDay(FriendlyByteBuf in) {
        return new MayorBook.Day(in.readVarInt(), in.readUtf());
    }

    private static void writeYear(FriendlyByteBuf out, MayorBook.Year year) {
        for (int n : new int[] {year.arrived(), year.born(), year.died(), year.birthdays(), year.holidays(), year.wished()}) {
            out.writeVarInt(n);
        }
    }

    private static MayorBook.Year readYear(FriendlyByteBuf in) {
        return new MayorBook.Year(in.readVarInt(), in.readVarInt(), in.readVarInt(), in.readVarInt(), in.readVarInt(), in.readVarInt());
    }

    private static void writeVillage(FriendlyByteBuf out, MayorBook.Village village) {
        out.writeUtf(village.colony());
        out.writeVarInt(village.colonyId());
        out.writeVarInt(village.cohesion());
        out.writeUtf(village.band());
        out.writeVarInt(village.trend());
        out.writeDouble(village.happiness());
        out.writeUtf(village.mood());
        out.writeUtf(village.why());
        out.writeVarInt(village.grownUps());
        out.writeVarInt(village.friendPairs());
        out.writeVarInt(village.quarrelCount());
        out.writeVarInt(village.lonelyCount());
        out.writeCollection(village.needed(), (o, need) -> {
            o.writeUtf(need.kind());
            writeIds(o, need.who());
            o.writeVarInt(need.days());
            // Nobody's -1 goes as 0.
            o.writeVarInt(need.speaker() + 1);
            o.writeUtf(need.line());
            o.writeBoolean(need.hidden());
        });
        out.writeCollection(village.yesterday(), MayorBookContents::writeEntry);
        out.writeVarInt(village.yesterdayMore());
        out.writeCollection(village.today(), MayorBookContents::writeEntry);
        out.writeVarInt(village.todayMore());
        writeIds(out, village.lonely());
        out.writeCollection(village.quarrels(), MayorBookContents::writeIds);
        out.writeCollection(village.friends(), MayorBookContents::writeIds);
        writeEffect(out, village.effect());
        writeEffect(out, village.steps().good());
        writeEffect(out, village.steps().top());
        out.writeBoolean(village.steps().open());
        writeDate(out, village.date());
    }

    private static MayorBook.Village readVillage(FriendlyByteBuf in) {
        return new MayorBook.Village(in.readUtf(), in.readVarInt(), in.readVarInt(), in.readUtf(), in.readVarInt(), in.readDouble(), in.readUtf(), in.readUtf(),
                in.readVarInt(),
                in.readVarInt(), in.readVarInt(), in.readVarInt(),
                in.readList(i -> new MayorBook.Needed(i.readUtf(), readIds(i), i.readVarInt(), i.readVarInt() - 1, i.readUtf(), i.readBoolean())),
                in.readList(MayorBookContents::readEntry), in.readVarInt(), in.readList(MayorBookContents::readEntry), in.readVarInt(), readIds(in),
                in.readList(MayorBookContents::readIds), in.readList(MayorBookContents::readIds),
                readEffect(in), new ColonyLife.Steps(readEffect(in), readEffect(in), in.readBoolean()), readDate(in));
    }

    private static void writeEffect(FriendlyByteBuf out, Effect effect) {
        out.writeDouble(effect.walk());
        out.writeDouble(effect.xp());
        out.writeDouble(effect.guardHealth());
    }

    private static Effect readEffect(FriendlyByteBuf in) {
        return new Effect(in.readDouble(), in.readDouble(), in.readDouble());
    }

    private static void writeIds(FriendlyByteBuf out, java.util.List<Integer> ids) {
        out.writeCollection(ids, (o, id) -> o.writeVarInt(id));
    }

    private static java.util.List<Integer> readIds(FriendlyByteBuf in) {
        return in.readList(i -> i.readVarInt());
    }

    private static void writeEntry(FriendlyByteBuf out, FeedEntry entry) {
        out.writeUtf(entry.kind());
        out.writeVarLong(entry.day());
        out.writeUtf(entry.colony().toString());
        out.writeCollection(entry.citizens(), (o, id) -> o.writeVarInt(id));
        writeNames(out, entry.names());
    }

    private static FeedEntry readEntry(FriendlyByteBuf in) {
        return new FeedEntry(in.readUtf(), in.readVarLong(), ColonyKey.parse(in.readUtf()), in.readList(i -> i.readVarInt()), readNames(in));
    }

    private static void writeNames(FriendlyByteBuf out, java.util.List<String> names) {
        out.writeCollection(names, (o, name) -> o.writeUtf(name));
    }

    private static java.util.List<String> readNames(FriendlyByteBuf in) {
        return in.readList(i -> i.readUtf());
    }

    @Override
    public Type<MayorBookContents> type() {
        return TYPE;
    }
}
