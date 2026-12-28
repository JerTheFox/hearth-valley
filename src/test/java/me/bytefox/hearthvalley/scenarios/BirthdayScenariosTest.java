package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.api.event.GiftGiven;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.gifts.Taste;
import me.bytefox.hearthvalley.talk.TalkMenu;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Birthdays on the colony calendar: everyone has one, the village hears of it on the day, the mayor may wish them well
 * once a year, a birthday gift counts beyond the week's two and twice as much, and the player learns birthdays from
 * friends and rumours.
 */
class BirthdayScenariosTest {
    private Stage stage;
    private ICitizenData darcy;
    private ICitizenData hunter;
    private UUID alex;
    private final List<GiftGiven> given = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey", "Ann Lowe");
        darcy = stage.citizens.get(0);
        hunter = stage.citizens.get(1);
        alex = stage.player.getUUID();
        stage.events.on(GiftGiven.class, given::add);
        // Birthdays fall on random days, given out as the calendar begins: from a fixed seed, so no test meets one on the
        // first day by chance.
        me.bytefox.hearthvalley.Dice.use(new java.util.Random(3));
        stage.calendar.next(stage.colony);
        stage.citizens.forEach(citizen -> assertFalse(stage.birthdays.today(citizen), citizen.getName()));
        me.bytefox.hearthvalley.Dice.use(null);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    /** Today becomes Darcy's birthday, once the calendar day has begun. */
    private void darcysBirthday() {
        CalendarDate date = stage.calendar.date(Stage.COLONY).orElseThrow();
        stage.calendar.set(stage.colony, date.season(), date.dayOfSeason());
        stage.birthdays.setToday(darcy);
    }

    private ItemStack liked() {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(stage.gifts.set(darcy).of(Taste.LIKE).get(0))));
    }

    private int rapport() {
        return stage.friendship.rapport(darcy, alex);
    }

    @Test
    void everyoneHasTheirOwnBirthday() {
        Set<Integer> days = new HashSet<>();
        stage.citizens.forEach(citizen -> days.add(stage.birthdays.birthday(citizen).orElseThrow()));
        assertEquals(3, days.size(), "no two on one day while the year has room");
    }

    /** The village hears of birthdays as the day begins: one given out later that day would pass in silence. */
    @Test
    void whoComesToLiveHereIsntBornToday() throws Exception {
        List<Integer> before = stage.citizens.stream().map(citizen -> stage.birthdays.birthday(citizen).orElseThrow()).toList();
        CalendarDate now = stage.calendar.date(Stage.COLONY).orElseThrow();
        int year = now.seasonDays() * 4;
        Set<Integer> days = new HashSet<>(before);
        for (int id = 10; id < 10 + year - before.size() - 1; id++) {
            int day = stage.birthdays.birthday(stage.newcomer(id, "Newcomer " + id)).orElseThrow();
            assertTrue(day != now.dayOfYear(), id + " was born today");
            assertTrue(days.add(day), id + " shares a birthday while the year has room");
        }
        for (int id = 1000; id < 1000 + year; id++) {
            assertFalse(stage.birthdays.today(stage.newcomer(id, "Latecomer " + id)), "the year is full but for today");
        }
        assertEquals(before, stage.citizens.subList(0, 3).stream().map(citizen -> stage.birthdays.birthday(citizen).orElseThrow()).toList());
    }

    @Test
    void aChildIsBornOnTheDayTheCalendarMeetsThem() throws Exception {
        ICitizenData baby = stage.newcomer(9, "Baby Lowe");
        when(baby.isChild()).thenReturn(true);
        stage.calendar.next(stage.colony);
        assertEquals(stage.calendar.date(Stage.COLONY).orElseThrow().dayOfYear(), stage.birthdays.birthday(baby).orElseThrow());
        assertTrue(stage.birthdays.today(baby));
    }

    @Test
    void childrenLivingThereWhenTheCalendarBeginsAreNotAllBornOnItsFirstDay() throws Exception {
        stage.close();
        stage = new Stage("Kid One", "Kid Two", "Kid Three", "Kid Four");
        stage.citizens.forEach(kid -> when(kid.isChild()).thenReturn(true));
        stage.calendar.next(stage.colony);
        Set<Integer> days = new HashSet<>();
        stage.citizens.forEach(kid -> days.add(stage.birthdays.birthday(kid).orElseThrow()));
        assertEquals(4, days.size(), "four birthdays, not four on spring 1");
    }

    @Test
    void theVillageHearsOfABirthdayOnTheDay() {
        darcysBirthday();
        assertTrue(stage.birthdays.today(darcy));
        assertTrue(stage.feed.recent(Stage.COLONY, 1).stream().anyMatch(entry -> entry.kind().equals("birthday")
                && entry.citizens().contains(darcy.getId())));
        assertEquals("birthday.bark", stage.calendarBarks.occasion(darcy).orElseThrow());
    }

    /** How many of a hundred answers to "any news?" are of Darcy's birthday. */
    private long toldOfDarcysBirthday() {
        return java.util.stream.IntStream.range(0, 100).mapToObj(i -> stage.talk.answer(stage.player, stage.citizens.get(1), "news"))
                .filter(answer -> answer.occasion().equals("news.birthday") && answer.args()[0].equals("Darcy Abbott")).count();
    }

    @Test
    void aBirthdayIsNewsOnlyOnTheDay() {
        darcysBirthday();
        assertTrue(toldOfDarcysBirthday() > 0);
        stage.passDays(1);
        assertTrue(stage.feed.recent(Stage.COLONY, 3).stream().anyMatch(entry -> entry.kind().equals("birthday")
                && entry.citizens().contains(darcy.getId())), "still in the feed");
        assertEquals(0, toldOfDarcysBirthday(), "the lines say it is today");
    }

    @Test
    void theMorningSaysWhoseBirthdayItIsOnlyOfThoseThePlayerKnows() {
        var said = org.mockito.ArgumentCaptor.forClass(net.minecraft.network.chat.Component.class);
        org.mockito.Mockito.clearInvocations(stage.player);
        darcysBirthday();
        org.mockito.Mockito.verify(stage.player, org.mockito.Mockito.never()).displayClientMessage(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq(true));
        stage.birthdays.learn(darcy, alex);
        darcysBirthday();
        org.mockito.Mockito.verify(stage.player).displayClientMessage(said.capture(), org.mockito.ArgumentMatchers.eq(true));
        var line = (net.minecraft.network.chat.contents.TranslatableContents) said.getValue().getContents();
        assertEquals("hearthvalley.birthday.today", line.getKey());
        assertEquals("Darcy Abbott", line.getArgs()[0]);
    }

    @Test
    void aDayNobodyCameIsNobodysBirthday() {
        darcysBirthday();
        stage.nextDay();
        assertFalse(stage.birthdays.today(darcy), "the calendar day didn't begin today");
    }

    @Test
    void theMayorWishesThemWellOnceAYear() {
        darcysBirthday();
        assertEquals("birthday", stage.talk.options(darcy, alex).get(0));
        stage.talk.open(stage.player, darcy);
        int before = rapport();
        assertEquals("birthday.thanks", stage.talk.answer(stage.player, darcy, "birthday").occasion());
        assertEquals(before + 5, rapport());
        assertTrue(stage.birthdays.knows(darcy, alex), "wishing them well, the mayor knows the day");
        assertFalse(stage.talk.options(darcy, alex).contains("birthday"));
        assertEquals("", stage.talk.answer(stage.player, darcy, "birthday").occasion(), "once a year");
        // A year on, the same day.
        CalendarDate date = stage.calendar.date(Stage.COLONY).orElseThrow();
        for (int day = 0; day < date.seasonDays() * 4; day++) {
            stage.calendar.next(stage.colony);
        }
        assertTrue(stage.birthdays.today(darcy));
        assertTrue(stage.talk.options(darcy, alex).contains("birthday"));
    }

    @Test
    void lastYearsWishesStayCountedWhenTheSamePeopleAreWishedWellAgain() {
        darcysBirthday();
        stage.talk.answer(stage.player, darcy, "birthday");
        assertEquals(1, page().year().wished());
        for (int day = 0; day < stage.calendarTable.yearDays(); day++) {
            stage.calendar.next(stage.colony);
        }
        assertEquals(1, page().last().wished());
        assertEquals(0, page().year().wished());
        stage.talk.answer(stage.player, darcy, "birthday");
        assertEquals(1, page().year().wished());
        assertEquals(1, page().last().wished(), "last year's wish isn't taken back");
        // Both survive a restart.
        stage.calendar.attach(reloaded(stage.calendarData.save(new net.minecraft.nbt.CompoundTag(), null)));
        assertEquals(1, page().year().wished());
        assertEquals(1, page().last().wished());
    }

    @Test
    void aFileFromBeforeWishesWereCountedKeepsWhatItKnows() {
        darcysBirthday();
        stage.talk.answer(stage.player, darcy, "birthday");
        var saved = stage.calendarData.save(new net.minecraft.nbt.CompoundTag(), null);
        saved.remove("wished");
        stage.calendar.attach(reloaded(saved));
        assertEquals(1, page().year().wished());
    }

    private static me.bytefox.hearthvalley.calendar.CalendarData reloaded(net.minecraft.nbt.CompoundTag saved) {
        return me.bytefox.hearthvalley.calendar.CalendarData.factory().deserializer().apply(saved, null);
    }

    private me.bytefox.hearthvalley.book.MayorBook.Calendar page() {
        return stage.book.contents(stage.player).calendars().get(0);
    }

    @Test
    void notOnAnotherDay() {
        assertFalse(stage.talk.options(darcy, alex).contains("birthday"));
        assertEquals("", stage.talk.answer(stage.player, darcy, "birthday").occasion(), "a client could send it any day");
    }

    @Test
    void aBirthdayGiftCountsBeyondTheWeekAndTwiceAsMuch() {
        stage.gifts.gave(darcy, alex, Map.of(liked(), 1));
        int one = rapport();
        stage.gifts.gave(darcy, alex, Map.of(liked(), 1));
        assertFalse(given.get(1).counted(), "the day's gift is given, and that very thing");
        darcysBirthday();
        int before = rapport();
        stage.gifts.gave(darcy, alex, Map.of(liked(), 1));
        GiftGiven birthday = given.get(2);
        assertTrue(birthday.counted() && birthday.birthday());
        assertEquals(2 * one, rapport() - before);
        stage.gifts.gave(darcy, alex, Map.of(liked(), 1));
        assertFalse(given.get(3).counted(), "only the first gift of the day is a birthday gift");
    }

    @Test
    void onABirthdayTheGiftWindowOpensEvenWithTheWeeksTwoGiven() {
        stage.gifts.gave(darcy, alex, Map.of(liked(), 1));
        assertTrue(stage.gifts.nextGiftIn(darcy, alex) > 0);
        darcysBirthday();
        assertEquals(0, stage.gifts.nextGiftIn(darcy, alex), "the birthday gift waits");
        assertTrue(stage.gifts.birthdayGiftWaits(darcy, alex), "the gift window says so");
        assertTrue(stage.talk.options(darcy, alex).contains("gift"));
        stage.gifts.gave(darcy, alex, Map.of(liked(), 1));
        assertTrue(stage.gifts.nextGiftIn(darcy, alex) > 0, "given, the week's limit is back");
        assertFalse(stage.gifts.birthdayGiftWaits(darcy, alex));
    }

    @Test
    void aFriendTellsTheirBirthdayWhenAskedWhatTheyLike() {
        stage.friendship.change(darcy, alex, 30);
        assertFalse(stage.birthdays.knows(darcy, alex));
        TalkMenu.Answer answer = stage.talk.answer(stage.player, darcy, "likes");
        assertEquals("birthday.tell", answer.occasion());
        assertTrue(stage.birthdays.knows(darcy, alex));
        assertTrue(stage.talk.answer(stage.player, darcy, "likes").occasion().startsWith("likes."), "told once");
    }

    @Test
    void aStrangerDoesNotTellTheirBirthday() {
        assertTrue(stage.talk.answer(stage.player, darcy, "likes").occasion().startsWith("likes."));
        assertFalse(stage.birthdays.knows(darcy, alex));
    }

    @Test
    void aNeighbourLetsSlipABirthday() {
        stage.dice(0);
        stage.friendship.change(darcy, alex, 30);
        stage.bonds.nudge(darcy, hunter, 40);
        TalkMenu.Answer answer = stage.talk.answer(stage.player, darcy, "think:" + hunter.getId() + ":" + hunter.getName());
        assertEquals("birthday.rumour", answer.occasion());
        assertEquals(hunter.getName(), answer.args()[0]);
        assertTrue(stage.birthdays.knows(hunter, alex));
    }

    @Test
    void nobodyIsLonelyOnTheirBirthday() {
        assertFalse(stage.loneliness.isLonely(darcy), "settling in");
        stage.passDays(me.bytefox.hearthvalley.village.Loneliness.SETTLING_IN);
        assertTrue(stage.loneliness.isLonely(darcy), "nobody has talked to them");
        darcysBirthday();
        assertFalse(stage.loneliness.isLonely(darcy), "the village remembers them today");
        stage.nextDay();
        assertTrue(stage.loneliness.isLonely(darcy), "the day after, as before");
    }

    @Test
    void theDayAfterTheirBirthdayTheLonelyAreNotNewsAgain() {
        stage.loneliness.isLonely(darcy);
        stage.passDays(me.bytefox.hearthvalley.village.Loneliness.SETTLING_IN);
        stage.loneliness.newDay();
        darcysBirthday();
        stage.loneliness.newDay();
        stage.nextDay();
        stage.loneliness.newDay();
        assertTrue(stage.loneliness.isLonely(darcy));
        assertFalse(stage.feed.recent(Stage.COLONY, 30).stream().anyMatch(entry -> entry.kind().equals("lonely")),
                "lonely all along, the birthday aside");
    }

    @Test
    void theBookMarksATodaysBirthdayOnlyOfThoseThePlayerKnows() {
        darcysBirthday();
        assertFalse(friend(darcy).birthday(), "the player doesn't know it");
        stage.birthdays.learn(darcy, alex);
        assertTrue(friend(darcy).birthday());
        assertFalse(friend(hunter).birthday(), "not theirs");
    }

    private me.bytefox.hearthvalley.book.MayorBook.Friend friend(ICitizenData citizen) {
        return stage.book.contents(stage.player, stage.colony).friends().stream()
                .filter(friend -> friend.citizenId() == citizen.getId()).findFirst().orElseThrow();
    }

    @Test
    void anyoneIsGladOfACakeOnTheirBirthday() {
        stage.personalities.setArchetype(darcy, "grumbler");
        ItemStack cake = new ItemStack(net.minecraft.world.item.Items.CAKE);
        assertEquals(me.bytefox.hearthvalley.gifts.GiftService.Hint.UNKNOWN, stage.hint(darcy, alex, "minecraft:cake"));
        darcysBirthday();
        assertEquals(me.bytefox.hearthvalley.gifts.GiftService.Hint.BIRTHDAY_CAKE, stage.hint(darcy, alex, "minecraft:cake"), "the window says so");
        int before = rapport();
        assertEquals(1, stage.gifts.gave(darcy, alex, Map.of(cake, 1)).size());
        assertEquals(before + 8, rapport(), "liked, and twice as much");
        assertEquals(Taste.LIKE, given.get(0).taste(), "thanked for as a birthday gift");
        assertEquals(Taste.DISLIKE, stage.gifts.known(darcy, alex).get("minecraft:cake"), "the player learns what they think of it on other days");
        java.util.UUID sam = java.util.UUID.randomUUID();
        stage.gifts.gave(darcy, sam, Map.of(cake, 1));
        assertEquals(8, stage.friendship.rapport(darcy, sam), "each player's first gift");
    }

    @Test
    void onAnotherDayACakeIsWhatTheyThinkOfIt() {
        stage.personalities.setArchetype(darcy, "grumbler");
        stage.gifts.gave(darcy, alex, Map.of(new ItemStack(net.minecraft.world.item.Items.CAKE), 1));
        assertEquals(-2, rapport());
    }

    @Test
    void aSecondGiftOnTheBirthdayIsLikeAnyOther() {
        stage.personalities.setArchetype(darcy, "grumbler");
        darcysBirthday();
        stage.gifts.gave(darcy, alex, Map.of(liked(), 1));
        assertEquals(me.bytefox.hearthvalley.gifts.GiftService.Hint.UNKNOWN, stage.hint(darcy, alex, "minecraft:cake"));
        int before = rapport();
        stage.gifts.gave(darcy, alex, Map.of(new ItemStack(net.minecraft.world.item.Items.CAKE), 1));
        assertEquals(Taste.DISLIKE, given.get(1).taste());
        assertTrue(rapport() <= before);
    }

    /** The server makes the seasons shorter: a birthday past the new year's end still comes. */
    @Test
    void everyBirthdayIsADayOfTheYearThereIs() {
        int[] season = {24};
        var events = new me.bytefox.hearthvalley.events.ModEvents();
        var calendar = new me.bytefox.hearthvalley.calendar.ColonyCalendar(() -> me.bytefox.hearthvalley.calendar.CalendarTable.parse(
                "{\"seasonDays\": " + season[0] + ", \"nearMinutes\": 1, \"holidays\": []}"), stage::day, events);
        var birthdays = new me.bytefox.hearthvalley.calendar.Birthdays(calendar, stage.feed, events, stage.afterlife);
        stage.dice(0.99);
        calendar.next(stage.colony);
        assertTrue(birthdays.birthday(darcy).orElseThrow() >= 48);
        season[0] = 12;
        assertTrue(birthdays.birthday(darcy).orElseThrow() < 48);
    }

    @Test
    void newcomersShareNoDayWithTheOldOnesAsAShorterYearHasIt() {
        String home = Stage.COLONY.prefix();
        int year = stage.calendarTable.seasonDays() * 4;
        var saved = me.bytefox.hearthvalley.calendar.HolidayBase.save(stage.calendar);
        var births = new net.minecraft.nbt.CompoundTag();
        // Everyone's day but one, as a longer year numbered them.
        for (int day = 0; day < year; day++) {
            if (day != 7) {
                births.putInt(home + (1000 + day), day + year);
            }
        }
        saved.put("births", births);
        stage.calendar.attach(me.bytefox.hearthvalley.calendar.CalendarData.factory().deserializer().apply(saved, null));
        assertEquals(java.util.Optional.of(7), stage.birthdays.birthday(stage.newcomer(9, "Mia Kerr")));
    }
}
