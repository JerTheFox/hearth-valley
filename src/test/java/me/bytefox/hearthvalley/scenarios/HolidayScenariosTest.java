package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.api.event.ColonistDied;
import me.bytefox.hearthvalley.api.event.GiftGiven;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.calendar.Holiday;
import me.bytefox.hearthvalley.gifts.Taste;
import me.bytefox.hearthvalley.mood.Mood;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Holidays on the colony calendar: each comes on its day; the bell rings for members in the colony, the village is
 * festive and talks of it, the day's favourites count as loved. The Night of Remembrance is quiet and kept only once
 * someone has died; Founding Day from the second year.
 */
class HolidayScenariosTest {
    private Stage stage;
    private ICitizenData darcy;
    private final List<GiftGiven> given = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey");
        darcy = stage.citizens.get(0);
        stage.events.on(GiftGiven.class, given::add);
        stage.calendar.next(stage.colony);
    }

    @AfterEach
    void tearDown() {
        stage.close();
        BuiltInRegistries.ITEM.resetTags();
    }

    private Optional<String> holiday() {
        return stage.holidays.today(stage.colony).map(Holiday::id);
    }

    @Test
    void theDebugBellRingsForTheNextHolidayWhenTodayHasNone() {
        clearInvocations(stage.player);
        // The first morning of the first year: Founding Day isn't kept until the second.
        String rung = stage.morning.bell(stage.colony).orElseThrow();
        assertEquals("flowers", rung);
        verify(stage.player).playNotifySound(eq(net.minecraft.sounds.SoundEvents.BELL_BLOCK), any(), org.mockito.ArgumentMatchers.anyFloat(),
                org.mockito.ArgumentMatchers.anyFloat());
    }

    @Test
    void theHarvestFestivalComesOnItsDay() {
        stage.bornToday();
        clearInvocations(stage.player);
        stage.calendar.set(stage.colony, 2, 11);
        assertEquals(Optional.of("harvest"), holiday());
        assertEquals(Mood.FESTIVE, stage.moods.leading(stage.colony).mood());
        assertTrue(stage.feed.recent(Stage.COLONY, 1).stream().anyMatch(entry -> entry.kind().equals("holiday.harvest")));
        verify(stage.player).displayClientMessage(any(Component.class), eq(true));
        assertEquals("holiday.harvest", stage.calendarBarks.occasion(darcy).orElseThrow());
        stage.calendar.next(stage.colony);
        assertEquals(Optional.empty(), holiday(), "the next day is an ordinary one");
    }

    @Test
    void theDayBeforeAHolidayTheMorningSaysSo() {
        var said = org.mockito.ArgumentCaptor.forClass(Component.class);
        clearInvocations(stage.player);
        stage.calendar.set(stage.colony, 2, 10);
        verify(stage.player).displayClientMessage(said.capture(), eq(true));
        assertEquals("hearthvalley.holiday.tomorrow",
                ((net.minecraft.network.chat.contents.TranslatableContents) said.getValue().getContents()).getKey());
    }

    @Test
    void withHolidaysSwitchedOffTheyAreOnlyADate() {
        stage.holidays.on(() -> false);
        stage.customs.on(() -> false);
        stage.calendar.set(stage.colony, 0, 6);
        assertEquals(Optional.of("flowers"), holiday());
        assertEquals(Mood.CALM, stage.moods.leading(stage.colony).mood(), "no festive mood");
        assertEquals(0, stage.bonds.rapport(darcy, stage.citizens.get(1)), "no flowers between colonists");
        assertTrue(!stage.holidays.favoured(stage.colony, new ItemStack(net.minecraft.world.item.Items.POPPY)), "no loved gifts");
    }

    @Test
    void theBellRingsOnlyForMembersInTheColony() {
        stage.playerAway(true);
        clearInvocations(stage.player);
        stage.calendar.set(stage.colony, 2, 11);
        verify(stage.player, never()).displayClientMessage(any(Component.class), eq(true));
    }

    /** How many times the bell has rung for the player since the last {@code clearInvocations}. */
    private void rang(int times) {
        verify(stage.player, org.mockito.Mockito.times(times)).playNotifySound(eq(net.minecraft.sounds.SoundEvents.BELL_BLOCK), any(),
                org.mockito.ArgumentMatchers.anyFloat(), org.mockito.ArgumentMatchers.anyFloat());
    }

    @Test
    void whoeverComesLaterIsToldOnceAndNotAgainAfterARestart() {
        stage.playerAway(true);
        clearInvocations(stage.player);
        stage.calendar.set(stage.colony, 2, 11);
        stage.morning.check(stage.onlinePlayers());
        rang(0);
        stage.playerAway(false);
        stage.chat.clear();
        stage.morning.check(stage.onlinePlayers());
        rang(1);
        verify(stage.player).displayClientMessage(any(Component.class), eq(true));
        assertEquals(1, stage.chat.size(), "the line stays in the chat: " + stage.chat);
        stage.playerAway(true);
        stage.morning.check(stage.onlinePlayers());
        stage.playerAway(false);
        stage.calendar.attach(me.bytefox.hearthvalley.calendar.CalendarData.factory().deserializer().apply(
                stage.calendarData.save(new net.minecraft.nbt.CompoundTag(), null), null));
        stage.morning.check(stage.onlinePlayers());
        rang(1);
        assertEquals(1, stage.chat.size());
    }

    @Test
    void whoeverHeardTheMorningsBellIsNotToldAgain() {
        clearInvocations(stage.player);
        stage.calendar.set(stage.colony, 2, 11);
        stage.morning.check(stage.onlinePlayers());
        rang(1);
        // The next year's festival is another day.
        stage.calendar.set(stage.colony, 2, 12);
        stage.calendar.set(stage.colony, 2, 11);
        rang(2);
    }

    @Test
    void aStrangerWhoComesLaterHearsNothing() {
        stage.playerAway(true);
        stage.calendar.set(stage.colony, 2, 11);
        stage.playerAway(false);
        stage.rank(com.minecolonies.api.colony.permissions.IPermissions.NEUTRAL_RANK_ID);
        clearInvocations(stage.player);
        stage.morning.check(stage.onlinePlayers());
        rang(0);
        verify(stage.player, never()).displayClientMessage(any(Component.class), eq(true));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"6,flowers", "10,", "15,", "25,fair", "28,", "33,", "78,gift_exchange", "80,", "96,"})
    void aWorldFromBeforeTheNewDatesKeepsItsDayAndHearsOfTodaysHoliday(int dayOfYear, String kept) {
        stage.playerAway(true);
        stage.calendar.set(stage.colony, (dayOfYear - 1) / 24, (dayOfYear - 1) % 24 + 1);
        var saved = stage.calendarData.save(new net.minecraft.nbt.CompoundTag(), null);
        // An older version didn't keep what happened on a holiday.
        saved.getCompound("colonies").getAllKeys().forEach(key -> saved.getCompound("colonies").getCompound(key).remove("festival"));
        stage.calendar.attach(me.bytefox.hearthvalley.calendar.CalendarData.factory().deserializer().apply(saved, null));
        assertEquals(dayOfYear - 1, stage.calendar.date(Stage.COLONY).orElseThrow().day());
        assertEquals(Optional.ofNullable(kept), holiday());
        stage.playerAway(false);
        clearInvocations(stage.player);
        stage.morning.check(stage.onlinePlayers());
        rang(kept == null ? 0 : 1);
    }

    @Test
    void theBookShowsTheNextFoundingDayInTheFirstYear() {
        stage.calendar.set(stage.colony, 3, 10);
        var days = stage.book.contents(stage.player).calendars().get(0).holidays();
        assertTrue(days.stream().anyMatch(day -> day.what().equals("founding") && day.day() == 0), days.toString());
        assertTrue(days.stream().anyMatch(day -> day.what().equals("flowers") && day.day() == 5), "this year's stay in the grid");
    }

    @Test
    void aHolidayIsNotTodayOnADayNobodyCame() {
        stage.calendar.set(stage.colony, 2, 11);
        stage.nextDay();
        assertEquals(Optional.empty(), holiday());
    }

    @Test
    void theNightOfRemembranceIsKeptOnceSomeoneHasDiedAndIsQuiet() {
        stage.calendar.set(stage.colony, 2, 22);
        assertEquals(Optional.empty(), holiday(), "nobody to remember yet");
        stage.events.post(new ColonistDied(stage.citizens.get(1)));
        stage.moods.clear();
        stage.calendar.set(stage.colony, 2, 22);
        assertEquals(Optional.of("remembrance"), holiday());
        assertEquals(Mood.CALM, stage.moods.leading(stage.colony).mood(), "not festive");
    }

    @Test
    void foundingDayComesFromTheSecondYear() {
        assertEquals(Optional.empty(), holiday(), "the colony's very first day");
        CalendarDate first = stage.calendar.date(Stage.COLONY).orElseThrow();
        for (int day = 0; day < first.seasonDays() * 4; day++) {
            stage.calendar.next(stage.colony);
        }
        assertEquals(2, stage.calendar.date(Stage.COLONY).orElseThrow().year());
        assertEquals(Optional.of("founding"), holiday());
    }

    @Test
    void aYearHasSevenHolidaysOnceSomeoneHasDied() {
        stage.events.post(new ColonistDied(stage.citizens.get(1)));
        List<String> year = new ArrayList<>();
        List<Integer> days = new ArrayList<>();
        for (int day = 0; day < 4 * 24; day++) {
            if (stage.calendar.holiday(Stage.COLONY, new CalendarDate(4 * 24 + day, 24)).isPresent()) {
                days.add(day);
            }
        }
        for (int day : days) {
            year.add(stage.calendar.holiday(Stage.COLONY, new CalendarDate(4 * 24 + day, 24)).orElseThrow().id());
        }
        assertEquals(List.of("founding", "flowers", "fair", "tournament", "harvest", "remembrance", "gift_exchange"), year);
        assertEquals(List.of(0, 5, 24, 43, 58, 69, 77), days);
        // Never more than nineteen days from one to the next, Founding Day of the next year among them.
        days.add(4 * 24);
        for (int i = 1; i < days.size(); i++) {
            assertTrue(days.get(i) - days.get(i - 1) <= 19, "days " + days.get(i - 1) + " to " + days.get(i));
        }
    }

    @Test
    void theDaysTreatsWarmTwoMoreThanTheirOwnTaste() {
        ItemStack food = null;
        for (String id : List.of("minecraft:bread", "minecraft:baked_potato", "minecraft:cooked_cod", "minecraft:pumpkin_pie",
                "minecraft:rabbit_stew", "minecraft:golden_carrot", "minecraft:dried_kelp")) {
            if (stage.gifts.tasteNow(darcy, id).isEmpty() && !stage.tastes.get().fits("", stage.personalities.archetype(darcy).id(), id)) {
                food = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)));
                break;
            }
        }
        assertTrue(food != null, "some food Darcy doesn't care for");
        stage.calendar.set(stage.colony, 2, 11);
        Map<String, Integer> kept = stage.gifts.gave(darcy, stage.player.getUUID(), Map.of(food, 1));
        assertEquals(1, kept.size(), "kept, not a miss");
        assertEquals(Taste.NEUTRAL, given.get(0).taste());
        assertEquals(2, stage.friendship.rapport(darcy, stage.player.getUUID()));
        assertTrue(stage.gifts.known(darcy, stage.player.getUUID()).isEmpty(), "the player learns nothing false of Darcy's tastes");
        assertEquals(me.bytefox.hearthvalley.gifts.GiftService.Hint.FAVOURED, hintNextWeek(darcy, food), "the gift window says so");
    }

    @Test
    void atTheGiftExchangeColonistsGiveEachOtherPresentsAndGrowCloser() {
        ICitizenData hunter = stage.citizens.get(1);
        int before = stage.bonds.rapport(darcy, hunter);
        stage.calendar.set(stage.colony, 3, 6);
        assertEquals(before + 5, stage.bonds.rapport(darcy, hunter));
    }

    /** Some food the colonist has no taste for and nobody of their trade or character would like. */
    private ItemStack plainFood(ICitizenData someone) {
        return List.of("minecraft:bread", "minecraft:baked_potato", "minecraft:cooked_cod", "minecraft:pumpkin_pie", "minecraft:rabbit_stew",
                        "minecraft:golden_carrot", "minecraft:dried_kelp", "minecraft:beetroot_soup", "minecraft:cooked_rabbit").stream()
                .filter(id -> stage.gifts.tasteNow(someone, id).isEmpty()
                        && !stage.tastes.get().fits("", stage.personalities.archetype(someone).id(), id))
                .findFirst().map(id -> new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)))).orElseThrow();
    }

    /** Guests with no birthday on the Harvest Festival or the day before, the first numbered 100: a birthday's gift counts apart. */
    private List<ICitizenData> guests(int count) {
        List<ICitizenData> guests = new ArrayList<>();
        for (int id = 100; guests.size() < count; id++) {
            ICitizenData guest = stage.newcomer(id, "Guest " + id);
            CalendarDate birthday = stage.birthdays.date(guest).orElseThrow();
            if (birthday.season() != 2 || birthday.dayOfSeason() != 10 && birthday.dayOfSeason() != 11) {
                guests.add(guest);
            }
        }
        return guests;
    }

    @Test
    void theFirstFiveColonistsGetATreatTheSixthAnOrdinaryGift() {
        java.util.UUID alex = stage.player.getUUID();
        java.util.UUID sam = java.util.UUID.randomUUID();
        stage.calendar.set(stage.colony, 2, 11);
        List<ICitizenData> guests = guests(6);
        assertEquals(5, stage.holidays.treatsLeft(stage.colony, alex));
        for (int i = 0; i < 5; i++) {
            ICitizenData guest = guests.get(i);
            ItemStack food = plainFood(guest);
            // A gift the week has no room for takes no place.
            stage.gifts.gave(guest, alex, Map.of(food, 1));
            assertEquals(2, stage.friendship.rapport(guest, alex));
            assertEquals(4 - i, stage.holidays.treatsLeft(stage.colony, alex));
            assertEquals(1, stage.gifts.gave(guest, alex, Map.of(food, 1)).size(), "they are among the five: still welcome");
            assertEquals(4 - i, stage.holidays.treatsLeft(stage.colony, alex), "the same colonist takes one place");
        }
        ICitizenData sixth = guests.get(5);
        ItemStack food = plainFood(sixth);
        assertEquals(me.bytefox.hearthvalley.gifts.GiftService.Hint.UNKNOWN,
                stage.hint(sixth, alex, BuiltInRegistries.ITEM.getKey(food.getItem()).toString()), "the window promises nothing");
        assertTrue(stage.gifts.gave(sixth, alex, Map.of(food, 1)).isEmpty(), "means nothing to them: a miss, as on any day");
        assertEquals(0, stage.friendship.rapport(sixth, alex));
        // Another player has their own five, and a restart gives nobody more.
        assertEquals(5, stage.holidays.treatsLeft(stage.colony, sam));
        stage.calendar.attach(me.bytefox.hearthvalley.calendar.CalendarData.factory().deserializer().apply(
                stage.calendarData.save(new net.minecraft.nbt.CompoundTag(), null), null));
        assertEquals(0, stage.holidays.treatsLeft(stage.colony, alex));
        stage.gifts.gave(sixth, sam, Map.of(food, 1));
        assertEquals(2, stage.friendship.rapport(sixth, sam));
    }

    @Test
    void aGiftThatDoesNotCountTakesNoPlaceAmongTheFive() {
        java.util.UUID alex = stage.player.getUUID();
        ICitizenData guest = guests(1).get(0);
        ItemStack food = plainFood(guest);
        stage.calendar.set(stage.colony, 2, 10);
        String loved = stage.gifts.set(guest).of(Taste.LOVE).get(0);
        stage.gifts.gave(guest, alex, Map.of(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(loved))), 1));
        stage.calendar.set(stage.colony, 2, 11);
        stage.gifts.gave(guest, alex, Map.of(food, 1));
        assertEquals(5, stage.holidays.treatsLeft(stage.colony, alex), "one gift a game day counts, and theirs was used");
        // A thing that is no treat takes none either.
        stage.gifts.resetWeek(guest, alex);
        stage.gifts.gave(guest, alex, Map.of(new ItemStack(net.minecraft.world.item.Items.STICK), 1));
        assertEquals(5, stage.holidays.treatsLeft(stage.colony, alex));
    }

    @Test
    void aPlaceTakenByOneWhoDiedDoesNotGoToANewcomerWithTheirId() {
        java.util.UUID alex = stage.player.getUUID();
        ICitizenData guest = guests(1).get(0);
        stage.calendar.set(stage.colony, 2, 11);
        stage.gifts.gave(guest, alex, Map.of(plainFood(guest), 1));
        assertEquals(4, stage.holidays.treatsLeft(stage.colony, alex));
        stage.citizens.remove(guest);
        stage.afterlife.forgetGone(stage.now());
        assertEquals(4, stage.holidays.treatsLeft(stage.colony, alex));
        assertTrue(!stage.calendarData.save(new net.minecraft.nbt.CompoundTag(), null).toString()
                .contains("\"" + me.bytefox.hearthvalley.colony.Citizens.key(guest) + "\""), "their number is free");
    }

    @Test
    void onADayWithoutTreatsTheWindowSaysNothingOfThem() {
        java.util.UUID alex = stage.player.getUUID();
        stage.calendar.set(stage.colony, 2, 20);
        assertEquals(-1, stage.holidays.treatsLeft(stage.colony, alex));
        stage.calendar.set(stage.colony, 1, 20);
        assertEquals(-1, stage.holidays.treatsLeft(stage.colony, alex), "the tournament has none");
        stage.calendar.set(stage.colony, 2, 11);
        stage.holidays.on(() -> false);
        assertEquals(-1, stage.holidays.treatsLeft(stage.colony, alex), "holidays are switched off");
    }

    @Test
    void atTheHarvestCakeIsATreatAndHarmfulFoodIsNot() {
        stage.calendar.set(stage.colony, 2, 11);
        for (var treat : List.of(net.minecraft.world.item.Items.CAKE, net.minecraft.world.item.Items.BREAD, net.minecraft.world.item.Items.GOLDEN_APPLE,
                net.minecraft.world.item.Items.HONEY_BOTTLE)) {
            assertTrue(stage.holidays.favoured(stage.colony, new ItemStack(treat)), treat.toString());
        }
        for (var bad : List.of(net.minecraft.world.item.Items.ROTTEN_FLESH, net.minecraft.world.item.Items.POISONOUS_POTATO,
                net.minecraft.world.item.Items.SPIDER_EYE, net.minecraft.world.item.Items.PUFFERFISH)) {
            assertTrue(!stage.holidays.favoured(stage.colony, new ItemStack(bad)), bad.toString());
        }
    }

    @Test
    void aTreatWarmsTwoMoreAndOffendsNobody() {
        stage.calendar.set(stage.colony, 2, 11);
        java.util.Set<Taste> met = new java.util.HashSet<>();
        for (int id = 100; id < 250; id++) {
            ICitizenData someone = stage.newcomer(id, "Guest " + id);
            if (stage.birthdays.today(someone)) {
                continue;
            }
            // One gift to each guest, every taste in turn; the day anew, or only the first five would have a treat.
            stage.calendar.set(stage.colony, 2, 11);
            Taste taste = Taste.values()[id % Taste.values().length];
            ItemStack food = stage.gifts.set(someone).of(taste).stream()
                    .map(item -> new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(item))))
                    .filter(item -> stage.holidays.favoured(stage.colony, item)).findFirst().orElse(null);
            if (food == null) {
                continue;
            }
            stage.gifts.gave(someone, stage.player.getUUID(), Map.of(food, 1));
            assertEquals(Math.max(0, taste.warmth()) + 2, stage.friendship.rapport(someone, stage.player.getUUID()), taste.name());
            assertEquals(taste, stage.gifts.known(someone, stage.player.getUUID())
                    .get(BuiltInRegistries.ITEM.getKey(food.getItem()).toString()), "the player learns their own taste");
            assertEquals(me.bytefox.hearthvalley.gifts.GiftService.Hint.FAVOURED, hintNextWeek(someone, food),
                    "a treat today, known to be " + taste);
            met.add(taste);
        }
        assertEquals(java.util.Set.of(Taste.values()), met, "food of every taste was tried");
    }

    /** Someone who hates a flower, and the flower: with the mod's own tastes nobody does, a server's file may differ. */
    private Map.Entry<ICitizenData, ItemStack> hatesAFlower() {
        String bundled = me.bytefox.hearthvalley.content.ContentLibrary.bundled(me.bytefox.hearthvalley.gifts.GiftTastes.FILE);
        String hated = bundled.replaceFirst("(?s)(\"grumbler\": \\{.*?)\"dislike\": \\[\"minecraft:poppy\", (.*?)\"hate\": \\[[^]]*]", "$1\"dislike\": [$2\"hate\": [\"minecraft:poppy\"]");
        assertTrue(!hated.equals(bundled), "grumblers dislike poppies");
        var table = me.bytefox.hearthvalley.gifts.GiftTastes.parse(hated);
        stage.tastes = () -> table;
        for (int id = 100; id < 400; id++) {
            ICitizenData someone = stage.newcomer(id, "Guest " + id);
            stage.personalities.setArchetype(someone, "grumbler");
            for (String item : stage.gifts.set(someone).of(Taste.HATE)) {
                ItemStack stack = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(item)));
                if (stage.holidays.favoured(stage.colony, stack) && !stage.birthdays.today(someone)) {
                    return Map.entry(someone, stack);
                }
            }
        }
        throw new AssertionError("nobody hates a flower");
    }

    @Test
    void aHatedFlowerIsWelcomeAtTheFlowerFestivalAsTheWindowPromises() {
        java.util.UUID alex = stage.player.getUUID();
        // The tests load no data packs, so the day's tag of flowers is empty until it's filled.
        BuiltInRegistries.ITEM.bindTags(Map.of(net.minecraft.tags.ItemTags.SMALL_FLOWERS, List.of(
                net.minecraft.world.item.Items.POPPY.builtInRegistryHolder(), net.minecraft.world.item.Items.DANDELION.builtInRegistryHolder(),
                net.minecraft.world.item.Items.CORNFLOWER.builtInRegistryHolder())));
        stage.calendar.set(stage.colony, 0, 6);
        var found = hatesAFlower();
        ICitizenData someone = found.getKey();
        ItemStack flower = found.getValue();
        String id = BuiltInRegistries.ITEM.getKey(flower.getItem()).toString();
        assertEquals(me.bytefox.hearthvalley.gifts.GiftService.Hint.FAVOURED, stage.hint(someone, alex, id));
        given.clear();
        stage.gifts.gave(someone, alex, Map.of(flower, 1));
        assertEquals(2, stage.friendship.rapport(someone, alex), "what the window promised");
        assertEquals(Taste.NEUTRAL, given.get(0).taste(), "they answer kindly");
        assertEquals(Taste.HATE, stage.gifts.known(someone, alex).get(id));

        // The same flower on an ordinary day, from another player.
        java.util.UUID sam = java.util.UUID.randomUUID();
        stage.calendar.set(stage.colony, 0, 8);
        if (stage.birthdays.today(someone)) {
            stage.calendar.set(stage.colony, 0, 9);
        }
        stage.gifts.gave(someone, sam, Map.of(flower, 1));
        assertEquals(-4, stage.friendship.rapport(someone, sam));
        assertEquals(Taste.HATE, given.get(1).taste());
    }

    /** What the window says of the thing with the week's gifts forgotten, the holiday still on. */
    private me.bytefox.hearthvalley.gifts.GiftService.Hint hintNextWeek(ICitizenData citizen, ItemStack item) {
        stage.gifts.resetWeek(citizen, stage.player.getUUID());
        return stage.hint(citizen, stage.player.getUUID(), BuiltInRegistries.ITEM.getKey(item.getItem()).toString());
    }

    @Test
    void theYearIsSummedUpAndTheDepartedRemembered() {
        stage.events.post(new ColonistDied(stage.citizens.get(1)));
        assertEquals(1, stage.calendar.year(Stage.COLONY, false)[2]);
        assertEquals(List.of("Hunter Casey"), stage.calendar.departed(Stage.COLONY));
        stage.calendar.set(stage.colony, 3, 6);
        stage.calendar.set(stage.colony, 3, 24);
        assertEquals(Optional.empty(), holiday(), "the year's last day is an ordinary one");
        stage.calendar.next(stage.colony);
        assertEquals(Optional.of("founding"), holiday(), "the year is summed up on Founding Day");
        int[] last = stage.calendar.year(Stage.COLONY, true);
        assertEquals(1, last[2], "last year's dead");
        assertEquals(1, last[4], "the Gift Exchange, the one holiday this test came to");
        assertEquals(0, stage.calendar.year(Stage.COLONY, false)[2], "a new year");
        var page = stage.book.contents(stage.player).calendars().get(0);
        assertEquals(List.of("Hunter Casey"), page.departed());
        assertEquals(1, page.last().died());
    }

    @Test
    void onAHolidayTheVillageTalksOfIt() {
        stage.dice(0);
        stage.calendar.set(stage.colony, 2, 11);
        assertEquals("news.holiday.harvest", stage.talk.answer(stage.player, darcy, "news").occasion());
        verify(stage.player, atLeastOnce()).displayClientMessage(any(Component.class), eq(true));
    }

    /** The holiday's own lines in one of the two columns of the village's news. */
    private static long told(List<me.bytefox.hearthvalley.api.FeedEntry> column) {
        return column.stream().filter(entry -> entry.kind().equals("holiday.gift_exchange")).count();
    }

    /** A day as it goes by itself: midnight, then a player on the colony's land long enough for its calendar. */
    private void aDayByItself() {
        stage.nextDay();
        for (int i = 0; i < 20; i++) {
            stage.calendar.check(stage.onlinePlayers());
        }
    }

    @Test
    void theVillagesNewsNameAHolidayOnceOnItsDayAndTheNextDayUnderYesterday() {
        stage.calendar.set(stage.colony, 3, 5);
        aDayByItself();
        assertEquals(Optional.of("gift_exchange"), holiday());
        var onTheDay = stage.village.report(stage.colony, stage.player.getUUID());
        assertEquals(List.of(0L, 1L), List.of(told(onTheDay.yesterday()), told(onTheDay.today())));
        aDayByItself();
        assertEquals(Optional.empty(), holiday());
        var after = stage.village.report(stage.colony, stage.player.getUUID());
        assertEquals(List.of(1L, 0L), List.of(told(after.yesterday()), told(after.today())));
    }
}
