package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenAddedModEvent.CitizenAddedSource;
import me.bytefox.hearthvalley.book.BookNewsData;
import me.bytefox.hearthvalley.book.ChroniclePages;
import me.bytefox.hearthvalley.book.ChroniclePages.Ask;
import me.bytefox.hearthvalley.book.ChroniclePages.Former;
import me.bytefox.hearthvalley.book.ChroniclePages.Past;
import me.bytefox.hearthvalley.book.ChroniclePages.Season;
import me.bytefox.hearthvalley.book.ChroniclePages.State;
import me.bytefox.hearthvalley.book.ChroniclePages.Year;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.CalendarData;
import me.bytefox.hearthvalley.calendar.CalendarTable;
import me.bytefox.hearthvalley.chronicle.ChronicleData;
import me.bytefox.hearthvalley.chronicle.Kind;
import me.bytefox.hearthvalley.chronicle.VillageChronicle.Numbers;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.level.saveddata.SavedData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * An administrator gives the seasons another length in the middle of a game (HV-154): what was written keeps its pages, what
 * comes goes by the new length, and the star shows the end of a season that is new.
 */
class SeasonLengthScenariosTest {
    private static final int SPRING = 0;
    private static final int SUMMER = 1;
    private static final int AUTUMN = 2;
    private static final int WINTER = 3;

    private Stage stage;
    private ChroniclePages pages;
    private ChronicleData chronicle = new ChronicleData();
    private BookNewsData news = new BookNewsData();
    private UUID alex;
    private int day = -1;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Tom Abbott", "Ann Abbott", "Kim Lee");
        pages = stage.parts.chronicles.pages;
        alex = stage.player.getUUID();
        stage.raid(false);
        // Nobody remembers the year before at a season's end: each has one text.
        stage.dice(0.99);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private void begin(int length) {
        attach();
        length(length);
        until(0);
    }

    private void attach() {
        stage.news.attach(news);
        stage.parts.chronicles.attach(chronicle);
    }

    private void length(int days) {
        stage.calendarTable = CalendarTable.parse("{\"seasonDays\": " + days + ", \"nearMinutes\": 1}");
    }

    /** The days go by up to this one, counted from the calendar's first. */
    private void until(int last) {
        while (day < last) {
            stage.calendar.next(stage.colony);
            day++;
        }
    }

    private static <T extends SavedData> T again(SavedData.Factory<T> factory, SavedData data) {
        return factory.deserializer().apply(data.save(new CompoundTag(), RegistryAccess.EMPTY), RegistryAccess.EMPTY);
    }

    private void restart() {
        stage.chronicle.look(stage.colony);
        chronicle = again(ChronicleData.factory(), chronicle);
        news = again(BookNewsData.factory(), news);
        attach();
        stage.chronicle.look(stage.colony);
    }

    private ICitizenData comes(int id) {
        return stage.arrives(id, "Colonist " + id, CitizenAddedSource.HIRED);
    }

    private void dies(ICitizenData dead) {
        stage.citizens.remove(dead);
        stage.afterlife.died(dead, stage.now());
        stage.sweep();
        stage.chronicle.look(stage.colony);
    }

    private void fair() {
        stage.chronicle.write(stage.colony, Kind.FAIR, List.of(1), null, 0);
    }

    private Season page(int year, int season) {
        Year page = pages.year(Stage.COLONY, year);
        assertNotNull(page, "no year " + year);
        return page.seasons().get(season);
    }

    /** What the chronicler had to say at the end: hard, usual or quiet, one for each time the season was lived through. */
    private List<String> ends(int year, int season) {
        return page(year, season).end().stream().map(one -> ((TranslatableContents) one.getContents()).getKey().split("chronicle\\.season\\.")[1].split("\\.")[0]).toList();
    }

    private static String date(MayorBook.Date date) {
        return date.day() + "." + date.season() + "." + date.year();
    }

    private List<String> dates(int year, int season) {
        return page(year, season).lines().stream().map(line -> date(line.date())).toList();
    }

    /** Where the star is, as year and season; then it is read. */
    private String star() {
        int unread = pages.unread(stage.colony, alex);
        if (unread < 0) {
            return "none";
        }
        pages.page(stage.colony, stage.player, Ask.SEEN, unread);
        assertEquals(-1, pages.unread(stage.colony, alex), "read");
        return unread / 4 + 1 + "." + unread % 4;
    }

    private void same(List<Season> before, int... places) {
        List<Season> now = IntStream.of(places).mapToObj(at -> page(at / 4 + 1, at % 4)).toList();
        assertEquals(before.toString(), now.toString());
    }

    private List<Season> pagesOf(int... places) {
        return IntStream.of(places).mapToObj(at -> page(at / 4 + 1, at % 4)).toList();
    }

    @Test
    void shorterSeasonsLeaveWhatWasWrittenOnItsPages() {
        begin(24);
        until(10);
        comes(7);
        until(30);
        dies(stage.citizens.get(2));
        fair();
        until(54);
        assertEquals("1.1", star());
        List<Season> before = pagesOf(SPRING, SUMMER);
        // Autumn 7 of the first year is spring 7 of the second from now on.
        length(12);
        restart();
        same(before, SPRING, SUMMER);
        assertEquals("none", star());
        until(55);
        same(before, SPRING, SUMMER);
        assertEquals(List.of("quiet"), ends(1, AUTUMN), "it broke off");
        assertEquals("1.2", star());
        assertEquals(State.AHEAD, page(1, WINTER).state(), "nobody lived through it");
        assertEquals(List.of(), ends(1, WINTER));
        assertEquals(State.NOW, page(2, SPRING).state());
        until(59);
        assertEquals("none", star());
        until(60);
        assertEquals("2.0", star());
        until(72);
        assertEquals("2.1", star());
        restart();
        assertEquals("none", star());
        same(before, SPRING, SUMMER);
        assertEquals(List.of("quiet"), ends(2, SPRING));
    }

    @Test
    void aSeasonLivedThroughAgainInLongerOnesHasBothOnItsPage() {
        begin(12);
        until(14);
        comes(7);
        until(20);
        dies(stage.citizens.get(2));
        until(30);
        assertEquals("1.1", star());
        Season before = page(1, SUMMER);
        assertEquals(List.of("hard"), ends(1, SUMMER));
        // Autumn 7 is summer 7 from now on.
        length(24);
        restart();
        until(31);
        assertEquals(List.of("quiet"), ends(1, AUTUMN));
        assertEquals("1.2", star());
        assertEquals(State.NOW, page(1, SUMMER).state());
        assertEquals(List.of("hard"), ends(1, SUMMER), "what was told of the first time stays");
        assertEquals(before.lines().toString(), page(1, SUMMER).lines().toString());
        assertEquals(State.OVER, page(1, AUTUMN).state());
        comes(8);
        fair();
        until(47);
        assertEquals("none", star());
        until(48);
        assertEquals(List.of("hard", "usual"), ends(1, SUMMER), "nobody died this time");
        assertEquals("1.1", star());
        assertEquals(new Numbers(2, 0, 0, 1, 0), page(1, SUMMER).numbers(), "of both");
        assertEquals(List.of("9.1.1", "8.1.1"), dates(1, SUMMER));
        assertEquals(4, page(1, SUMMER).residents(), "as the last one ended");
        until(72);
        assertEquals("1.2", star());
        assertEquals(List.of("quiet", "quiet"), ends(1, AUTUMN));
        restart();
        assertEquals("none", star());
        assertEquals(List.of("hard", "usual"), ends(1, SUMMER));
    }

    @Test
    void yearsTheCalendarWentBackFromCanStillBeRead() {
        begin(12);
        until(195);
        fair();
        until(200);
        assertEquals("4.3", star());
        List<Season> before = pagesOf(16, 15, 9);
        length(24);
        until(201);
        Year now = pages.year(Stage.COLONY, 0);
        assertEquals("10.0.3", date(now.today()));
        assertEquals("5.0", star(), "the season that broke off");
        assertEquals(List.of("usual"), ends(5, SPRING));
        assertEquals(before.get(0).lines().toString(), page(5, SPRING).lines().toString());
        assertEquals(before.get(1).toString(), page(4, WINTER).toString());
        assertEquals(before.get(2).toString(), page(3, SUMMER).toString());
        assertEquals(State.AHEAD, page(5, SUMMER).state());
    }

    /** A village whose chronicle is younger than the seasons it goes back to. */
    @Test
    void aChronicleBegunInALaterYearThanItIsNowOpens() {
        length(12);
        until(199);
        begin(12);
        until(200);
        length(24);
        until(201);
        Year now = pages.year(Stage.COLONY, 0);
        assertNotNull(now);
        assertEquals(3, now.year());
        assertEquals("9.0.5", date(now.begins()));
        assertEquals(State.NOW, page(3, SPRING).state());
        assertEquals(State.NOW, now.seasons().getFirst().state());
    }

    @Test
    void aSeasonThatGoesOnEndsOnce() {
        begin(12);
        until(3);
        dies(stage.citizens.get(2));
        until(5);
        length(24);
        until(6);
        fair();
        until(12);
        assertEquals(List.of(), ends(1, SPRING));
        assertEquals("none", star());
        restart();
        until(23);
        assertEquals("none", star());
        until(24);
        assertEquals(List.of("hard"), ends(1, SPRING), "the death was in it, by whatever length");
        assertEquals("1.0", star());
        assertEquals(List.of("1.0.1", "4.0.1", "7.0.1"), dates(1, SPRING));
    }

    /** What is told of a season has room for six by whatever length, each time it is lived through. */
    @Test
    void eachTimeHasRoomOfItsOwn() {
        begin(12);
        IntStream.range(12, 20).forEach(at -> {
            until(at);
            fair();
        });
        until(30);
        Season before = page(1, SUMMER);
        assertEquals(List.of(6, 2), List.of(before.lines().size(), before.left()));
        length(24);
        IntStream.range(31, 39).forEach(at -> {
            until(at);
            fair();
        });
        Season both = page(1, SUMMER);
        assertEquals(List.of(12, 4), List.of(both.lines().size(), both.left()));
        assertEquals(before.lines().toString(), both.lines().subList(0, 6).toString());
    }

    /** A spring of two lengths is one spring. */
    @Test
    void aSeasonThatGoesOnHasRoomForSix() {
        begin(12);
        IntStream.range(0, 4).forEach(at -> {
            until(at);
            fair();
        });
        length(24);
        IntStream.range(4, 8).forEach(at -> {
            until(at);
            fair();
        });
        // And the introduction to an old village's chronicle.
        assertEquals(List.of(7, 2), List.of(page(1, SPRING).lines().size(), page(1, SPRING).left()));
    }

    /** 24, 12, 8: each time the star comes once for each season that is over, and nothing written moves. */
    @Test
    void oneChangeAfterAnother() {
        begin(24);
        until(30);
        fair();
        assertEquals("1.0", star());
        length(12);
        until(31);
        assertEquals("1.1", star());
        List<Season> first = pagesOf(SPRING, SUMMER);
        restart();
        until(34);
        fair();
        length(8);
        until(35);
        // Autumn of twelve days, then the second year's spring of eight.
        assertEquals("1.2", star());
        List<Season> second = pagesOf(AUTUMN);
        restart();
        assertEquals("none", star());
        until(40);
        assertEquals("2.0", star());
        length(24);
        restart();
        until(41);
        assertEquals("2.1", star());
        assertEquals(State.NOW, page(1, SUMMER).state());
        same(second, AUTUMN);
        until(48);
        assertEquals("1.1", star());
        same(first.subList(0, 1), SPRING);
        assertEquals(List.of("usual", "quiet"), ends(1, SUMMER));
    }

    /** Changed and changed back before the day was over: as if nothing had been. */
    @Test
    void aLengthPutBackTheSameDay() {
        begin(24);
        until(30);
        star();
        length(12);
        length(24);
        until(47);
        assertEquals("none", star());
        until(48);
        assertEquals("1.1", star());
        assertEquals(1, ends(1, SUMMER).size());
    }

    /** The day a season ended and the day it changed are the same one. */
    @Test
    void aChangeOnASeasonsLastDay() {
        begin(12);
        until(23);
        star();
        length(24);
        until(24);
        assertEquals("1.1", star(), "the summer of twelve days is over");
        assertEquals(State.NOW, page(1, SUMMER).state());
        until(48);
        assertEquals("1.1", star());
        assertEquals(List.of("quiet", "quiet"), ends(1, SUMMER));
    }

    @Test
    void theDeadAndThePastHaveTheDatesOfTheTab() {
        begin(24);
        until(10);
        comes(7);
        until(30);
        ICitizenData kim = stage.citizens.get(2);
        int number = stage.chronicle.person(kim).number();
        dies(kim);
        int rowan = stage.chronicle.person(stage.citizens.getLast()).number();
        List<Object> before = List.of(pages.page(stage.colony, stage.player, Ask.FORMER, 0).toString(),
                pages.page(stage.colony, stage.player, Ask.PAST, number).toString(), pages.page(stage.colony, stage.player, Ask.PAST, rowan).toString());
        until(54);
        length(12);
        until(56);
        assertEquals("7.1.1", date(((Former) pages.page(stage.colony, stage.player, Ask.FORMER, 0)).all().getFirst().died()));
        assertEquals("11.0.1", date(((Past) pages.page(stage.colony, stage.player, Ask.PAST, rowan)).lines().getFirst().date()));
        restart();
        assertEquals(before, List.of(pages.page(stage.colony, stage.player, Ask.FORMER, 0).toString(),
                pages.page(stage.colony, stage.player, Ask.PAST, number).toString(), pages.page(stage.colony, stage.player, Ask.PAST, rowan).toString()));
    }

    /** By the days it would be a year, by the pages it isn't. */
    @Test
    void nobodyRemembersAsAYearAgoWhatThePagesHaveElsewhere() {
        begin(24);
        stage.parts.past.recollections.lines(occasion -> true);
        until(30);
        stage.chronicle.write(stage.colony, Kind.HELPED, List.of(1, 2), null, 0);
        until(54);
        length(12);
        until(78);
        assertEquals(List.of(), stage.parts.past.recollections.all(stage.citizens.getFirst(), alex));
        stage.chronicle.write(stage.colony, Kind.HELPED, List.of(1, 2), null, 0);
        until(78 + 48);
        assertEquals(List.of("past.year.helped"), stage.parts.past.recollections.all(stage.citizens.getFirst(), alex).stream()
                .map(one -> one.occasion()).toList());
    }

    // Worlds from before

    private static CompoundTag saved(String world, String name) throws Exception {
        try (var in = SeasonLengthScenariosTest.class.getResourceAsStream("/world-" + world + "/" + name + ".snbt")) {
            return TagParser.parseTag(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static <T extends SavedData> T open(SavedData.Factory<T> factory, String world, String name) throws Exception {
        return factory.deserializer().apply(saved(world, name), RegistryAccess.EMPTY);
    }

    /** Tom, Ann and Rowan on day 54, autumn 7; Kim died on day 30. */
    private void world(String world) throws Exception {
        stage.citizens.remove(2);
        stage.newcomer(7, "Rowan Hale");
        stage.calendar.attach(open(CalendarData.factory(), world, "calendar"));
        day = 54;
        news = open(BookNewsData.factory(), world, "book_news");
        chronicle = world.equals("0.6.1") ? new ChronicleData() : open(ChronicleData.factory(), world, "chronicle");
        attach();
    }

    /** Saved by the code of 48fa5da, the last before the chronicle knew lengths: spring's end was read, summer's not. */
    @Test
    void aWorldOfA07BuildKeepsEverything() throws Exception {
        world("0.7-dev");
        assertTrue(stage.news.newLevel(stage.citizens.getFirst(), alex));
        restart();
        assertEquals(List.of(List.of("quiet"), List.of("hard")), List.of(ends(1, SPRING), ends(1, SUMMER)));
        assertEquals(new Numbers(1, 0, 0, 0, 0), page(1, SPRING).numbers());
        assertEquals(new Numbers(0, 0, 0, 1, 0), page(1, SUMMER).numbers());
        assertEquals("7.1.1", date(((Former) pages.page(stage.colony, stage.player, Ask.FORMER, 0)).all().getFirst().died()));
        List<Season> before = pagesOf(SPRING, SUMMER);
        length(12);
        until(55);
        same(before, SPRING, SUMMER);
        assertEquals("1.2", star());
        restart();
        same(before, SPRING, SUMMER);
        assertEquals("none", star());
    }

    @Test
    void whatWasReadInA07BuildHasNoStar() throws Exception {
        world("0.7-dev");
        assertEquals("1.1", star(), "summer's end is new, as it was");
        world2SpringRead();
    }

    /** Somebody had read of both seasons. */
    private void world2SpringRead() throws Exception {
        CompoundTag file = saved("0.7-dev", "book_news");
        CompoundTag read = file.getCompound("read");
        read.putInt(read.getAllKeys().iterator().next(), 1);
        news = BookNewsData.factory().deserializer().apply(file, RegistryAccess.EMPTY);
        attach();
        assertEquals("none", star());
    }

    /** 0.6.1 had no chronicle: it begins with what the calendar knows, and a change after that is like any other. */
    @Test
    void aWorldOf061BeginsItsChronicle() throws Exception {
        world("0.6.1");
        stage.chronicle.look(stage.colony);
        assertTrue(stage.news.newLevel(stage.citizens.getFirst(), alex));
        assertEquals(List.of("7.1.1"), dates(1, SUMMER));
        List<Season> before = pagesOf(SPRING, SUMMER);
        assertEquals("none", star());
        length(12);
        restart();
        until(55);
        same(before, SPRING, SUMMER);
        assertEquals("1.2", star());
        assertEquals("7.2.1", date(pages.year(Stage.COLONY, 1).begins()));
    }

    /** The mod's own length is a guess then, and a guess must not be written into a world that had another. */
    @Test
    void withAnUnreadableCalendarFileAnOldWorldWaits() throws Exception {
        stage.calendarTable = CalendarTable.parse("{ broken");
        world("0.7-dev");
        until(55);
        star();
        // The file is saved as it stands, and the calendar is repaired: its seasons have 18 days.
        chronicle = again(ChronicleData.factory(), chronicle);
        news = again(BookNewsData.factory(), news);
        assertFalse(mentions(chronicle.save(new CompoundTag(), RegistryAccess.EMPTY), "seasonDays"));
        length(18);
        attach();
        assertEquals("13.1.1", date(((Former) pages.page(stage.colony, stage.player, Ask.FORMER, 0)).all().getFirst().died()));
        assertTrue(mentions(chronicle.save(new CompoundTag(), RegistryAccess.EMPTY), "seasonDays"));
    }

    /** One that has its length goes on with it. */
    @Test
    void withAnUnreadableCalendarFileTheLastLengthHolds() {
        begin(12);
        until(20);
        fair();
        assertEquals("1.0", star());
        Season before = page(1, SUMMER);
        stage.calendarTable = CalendarTable.parse("{ broken");
        restart();
        assertEquals(before.lines().toString(), page(1, SUMMER).lines().toString());
        assertEquals(State.NOW, page(1, SUMMER).state());
        until(24);
        assertEquals(List.of("usual"), ends(1, SUMMER));
        assertEquals("1.1", star());
        length(12);
        restart();
        until(36);
        assertEquals("1.2", star());
        assertEquals(1, ends(1, AUTUMN).size());
    }

    private static boolean mentions(Tag tag, String key) {
        return tag.toString().contains(key);
    }
}
