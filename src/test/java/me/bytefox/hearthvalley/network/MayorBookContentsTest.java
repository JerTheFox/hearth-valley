package me.bytefox.hearthvalley.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import io.netty.buffer.Unpooled;
import me.bytefox.hearthvalley.api.FeedEntry;
import me.bytefox.hearthvalley.bonus.ColonyLife;
import me.bytefox.hearthvalley.bonus.Effect;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.village.VillageReport;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

/** The book on the wire: nothing lost on the way, and a large colony's still small. */
class MayorBookContentsTest {
    private static RegistryFriendlyByteBuf buffer() {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
    }

    /** A colony of so many where everyone is known in full and needs the mayor. */
    private static MayorBook.Contents book(int people) {
        List<MayorBook.Friend> friends = new ArrayList<>();
        List<MayorBook.Known> album = new ArrayList<>();
        List<MayorBook.Needed> needed = new ArrayList<>();
        List<MayorBook.Birthday> birthdays = new ArrayList<>();
        for (int id = 1; id <= people; id++) {
            String name = "Dearbhfhorghaill Mac Giolla " + id;
            MayorBook.Place place = id % 3 == 0 ? null : id % 3 == 1 ? new MayorBook.Place("com.minecolonies.building.netherworker", 128, id % 8)
                    : new MayorBook.Place("", -1, 0);
            friends.add(new MayorBook.Friend("Bytefox", 1, id, name, "com.minecolonies.job.netherworker", id % 11, id % 60 - 1, "lonely",
                    id % 2 == 0, false, id % 5 == 0, id % 4 == 0, place));
            album.add(new MayorBook.Known(1, id, name, Collections.nCopies(5, Collections.nCopies(5, "minecraft:enchanted_golden_apple")), id % 3, id % 7,
                    id % 2 == 0 ? "tournament" : "", id % 7, List.of(1, 2, 3, 4), List.of(5, 6), List.of(), new MayorBook.Date(3, 24, 0), "optimist", 1000 + id));
            needed.add(new MayorBook.Needed("homeless", List.of(id), 0, id, "alert.homeless.optimist.3", id % 2 == 0));
            needed.add(new MayorBook.Needed("request_waiting", List.of(id), 9, id, "alert.request_waiting.optimist.3", false));
            needed.add(new MayorBook.Needed("neighbor_lonely", List.of(id), 0, -1, "", false));
            birthdays.add(new MayorBook.Birthday(id % 96, id));
        }
        // As many as a day can bring, the longest there are.
        FeedEntry line = new FeedEntry("holiday.flowers.friends", 7, new ColonyKey(1, Level.NETHER), List.of(1, 2),
                List.of("Dearbhfhorghaill Mac Giolla 1", "Dearbhfhorghaill Mac Giolla 2", "SixteenLettersAB"));
        List<FeedEntry> yesterday = Collections.nCopies(VillageReport.DEATHS + VillageReport.YESTERDAY, line);
        List<FeedEntry> today = Collections.nCopies(VillageReport.DEATHS + VillageReport.TODAY, line);
        MayorBook.Date date = new MayorBook.Date(2, 14, 2);
        MayorBook.Village village = new MayorBook.Village("Bytefox", 1, 68, "warm", 1, 7.4, "calm", "", people, 61, 7, 9, needed, yesterday, 176, today, 200,
                List.of(1, 2, 3), List.of(List.of(1, 2)), Collections.nCopies(48, List.of(3, 4)), new Effect(0.05, 0.1, 0.05),
                new ColonyLife.Steps(new Effect(0.05, 0.1, 0.05), new Effect(0.07, 0.15, 0.1), false), date);
        MayorBook.Year year = new MayorBook.Year(1, 2, 3, 4, 5, 6);
        MayorBook.Calendar calendar = new MayorBook.Calendar("Bytefox", 1, date, true, "", 24, List.of(new MayorBook.Day(5, "founding")), birthdays, year, year, List.of("Old Tom"),
                new MayorBook.Festivity("carry", List.of(new MayorBook.Somebody(1, "Darcy Abbott", ""), new MayorBook.Somebody(2, "Hunter Casey", "master"))),
                List.of(new MayorBook.Past(1, "flowers", "flowers.met", List.of("Darcy Abbott", "Hunter Casey", "Maxim"))),
                List.of(new MayorBook.Title(2, "fair", 15)));
        return new MayorBook.Contents(friends, album, 31, List.of(village), List.of(calendar), List.of(), new MayorBook.Board(2, 2, 14, requests()), new MayorBook.Chronicle(1, 46));
    }

    private static List<MayorBook.Asked> requests() {
        return List.of(new MayorBook.Asked(1, MayorBook.Standing.MINE, "bring", 3, "Ann", 1, Component.translatable("block.minecraft.lantern"), 6,
                        new ItemStack(Items.LANTERN, 6), 2, List.of(new ItemStack(Items.EMERALD, 64), new ItemStack(Items.EMERALD, 3)),
                        Component.translatable("com.minecolonies.job.builder"), "", List.of(), 0, 0, ""),
                new MayorBook.Asked(1, MayorBook.Standing.OTHERS, "reconcile", 4, "Bob", 0, Component.literal("Cat, Dan"), 1, ItemStack.EMPTY, 0, List.of(),
                        null, "Sam", List.of(new MayorBook.Side(5, "Cat", true, false), new MayorBook.Side(6, "Dan", false, true)), 1, 3, "made_up"));
    }

    @Test
    void theRequestsArriveWithTheirThings() {
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        MayorBook.Contents contents = book(1);
        MayorBookContents.STREAM_CODEC.encode(buf, new MayorBookContents(contents));
        // Stacks aren't equal to their copies, but they are written the same.
        assertEquals(contents.requests().toString(), MayorBookContents.STREAM_CODEC.decode(buf).contents().requests().toString());
        assertEquals(0, buf.readableBytes());
    }

    private static MayorBook.Contents without(MayorBook.Contents all) {
        return new MayorBook.Contents(all.friends(), all.album(), all.albumPercent(), all.villages(), all.calendars(), all.letters(), MayorBook.Board.NONE, new MayorBook.Chronicle(1, 46));
    }

    @Test
    void theBookArrivesAsItWasSent() {
        MayorBook.Contents contents = without(book(6));
        var buf = buffer();
        MayorBookContents.STREAM_CODEC.encode(buf, new MayorBookContents(contents));
        assertEquals(contents, MayorBookContents.STREAM_CODEC.decode(buf).contents());
        assertEquals(0, buf.readableBytes());
    }

    @Test
    void aColonyOfAHundredAndFiftyIsFarUnderTheLimitOfAPacket() {
        var buf = buffer();
        MayorBookContents.STREAM_CODEC.encode(buf, new MayorBookContents(without(book(150))));
        System.out.println("The book of 150, everyone known and needing the mayor thrice: " + buf.writerIndex() + " bytes");
        // Minecraft takes a megabyte from the server.
        assertTrue(buf.writerIndex() < 256 * 1024, buf.writerIndex() + " bytes");
    }

    @Test
    void theNewsOfTwoDaysFullOfDeathsAreSmall() {
        var village = book(150).villages().getFirst();
        var with = buffer();
        MayorBookContents.STREAM_CODEC.encode(with, new MayorBookContents(new MayorBook.Contents(List.of(), List.of(), 0, List.of(village), List.of(), List.of(), MayorBook.Board.NONE, new MayorBook.Chronicle(1, 46))));
        var without = buffer();
        MayorBookContents.STREAM_CODEC.encode(without, new MayorBookContents(new MayorBook.Contents(List.of(), List.of(), 0, List.of(new MayorBook.Village(village.colony(),
                village.colonyId(), village.cohesion(), village.band(), village.trend(), village.happiness(), village.mood(), village.why(), village.grownUps(),
                village.friendPairs(), village.quarrelCount(), village.lonelyCount(), village.needed(), List.of(), 0, List.of(), 0, village.lonely(), village.quarrels(),
                village.friends(), village.effect(), village.steps(), village.date())), List.of(), List.of(), MayorBook.Board.NONE, new MayorBook.Chronicle(1, 46))));
        int news = with.writerIndex() - without.writerIndex();
        System.out.println("The news of two full days, " + (village.today().size() + village.yesterday().size()) + " lines: " + news + " bytes");
        assertTrue(news < 16 * 1024, news + " bytes");
    }

    @Test
    void theWishToHaveTheHiddenBackArrives() {
        var buf = buffer();
        NeedsBack.STREAM_CODEC.encode(buf, new NeedsBack(3));
        assertEquals(new NeedsBack(3), NeedsBack.STREAM_CODEC.decode(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test
    void whatThePlayerHidesArrivesAndTooMuchDoesNot() {
        NeedsAside aside = new NeedsAside(3, List.of("homeless|citizen:5", "neighbor_quarrel|pair:1,2"));
        var buf = buffer();
        NeedsAside.STREAM_CODEC.encode(buf, aside);
        assertEquals(aside, NeedsAside.STREAM_CODEC.decode(buf));
        var many = buffer();
        many.writeVarInt(3);
        many.writeVarInt(NeedsAside.MOST + 1);
        assertThrows(RuntimeException.class, () -> NeedsAside.STREAM_CODEC.decode(many));
        var longer = buffer();
        longer.writeVarInt(3);
        longer.writeVarInt(1);
        longer.writeUtf("x".repeat(65));
        assertThrows(RuntimeException.class, () -> NeedsAside.STREAM_CODEC.decode(longer));
    }

    @Test
    void whatThePlayerAsksOfAHolidayArrives() {
        HolidayRequest request = new HolidayRequest(3, "candle:Rowan Ellis");
        var buf = buffer();
        HolidayRequest.STREAM_CODEC.encode(buf, request);
        assertEquals(request, HolidayRequest.STREAM_CODEC.decode(buf));
        var longer = buffer();
        longer.writeVarInt(3);
        longer.writeUtf("x".repeat(HolidayRequest.LONGEST + 1));
        assertThrows(RuntimeException.class, () -> HolidayRequest.STREAM_CODEC.decode(longer));
    }

    @Test
    void theMenuHearsOfEveryTitle() {
        TalkMenuState state = new TalkMenuState(3, 5, "Ann", "job", net.minecraft.network.chat.Component.literal("Hi"), true, List.of("bye"), 4, false,
                List.of("fair", "founding.pupil"));
        var buf = buffer();
        TalkMenuState.STREAM_CODEC.encode(buf, state);
        assertEquals(state, TalkMenuState.STREAM_CODEC.decode(buf));
        assertEquals(0, buf.readableBytes());
    }
}
