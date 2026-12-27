package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.mojang.authlib.GameProfile;
import me.bytefox.hearthvalley.api.event.ColonistDied;
import me.bytefox.hearthvalley.calendar.Boxes;
import me.bytefox.hearthvalley.calendar.Candles;
import me.bytefox.hearthvalley.calendar.Evenings;
import me.bytefox.hearthvalley.calendar.ExchangeWords;
import me.bytefox.hearthvalley.calendar.HolidayItem;
import me.bytefox.hearthvalley.calendar.HolidayNote;
import me.bytefox.hearthvalley.gifts.Taste;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Two players of one colony on every holiday: Alex owns it, Sam is an officer, Kim only a friend. What each clicks was on
 * their screen before the other clicked, as in one tick of the server; nothing comes out twice and Kim gets nothing.
 */
class TwoMayorsScenariosTest {
    private static final BlockPos HOME = new BlockPos(100, 0, 0);
    private static final BlockPos AT = new BlockPos(105, 0, 0);
    private static final BlockPos BESIDE = new BlockPos(103, 0, 0);
    private static final BlockPos AWAY = new BlockPos(0, 0, 0);
    private static final String BREAD = "harvest:item.minecraft.bread";
    private static final String LATE = "";
    private Stage stage;
    private ServerPlayer alex;
    private ServerPlayer sam;
    private ServerPlayer kim;
    private final Map<Integer, BlockPos> places = new HashMap<>();

    /** Six colonists a block apart: two knights, then farmers. */
    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage(IntStream.rangeClosed(1, 6).mapToObj(i -> "Colonist " + i).toArray(String[]::new));
        for (int id = 1; id <= 6; id++) {
            FestivalYearSimulation.works(stage, who(id), id <= 2 ? "knight" : "farmer", id);
            IBuilding building = mock(IBuilding.class);
            when(building.getPosition()).thenReturn(HOME);
            when(building.getBuildingLevel()).thenReturn(1);
            when(who(id).getHomeBuilding()).thenReturn(building);
            when(who(id).getWorkBuilding()).thenReturn(building);
            stand(id, new BlockPos(id, 0, 0));
        }
        alex = stage.player;
        Inventory pockets = stage.inventory(alex.getUUID());
        when(alex.getInventory()).thenReturn(pockets);
        sam = player("Sam", IPermissions.OFFICER_RANK_ID);
        kim = player("Kim", IPermissions.FRIEND_RANK_ID);
        stage.bornToday();
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private ServerPlayer player(String name, int rank) {
        ServerPlayer player = mock(ServerPlayer.class);
        UUID id = UUID.randomUUID();
        when(player.getUUID()).thenReturn(id);
        when(player.getGameProfile()).thenReturn(new GameProfile(id, name));
        var level = stage.level();
        when(player.level()).thenReturn(level);
        when(player.blockPosition()).thenReturn(AWAY);
        Inventory pockets = stage.inventory(id);
        when(player.getInventory()).thenReturn(pockets);
        stage.member(id, rank);
        stage.others.add(player);
        return player;
    }

    private void rank(ServerPlayer player, int rank) {
        stage.member(player.getUUID(), rank);
    }

    /** The player leaves the game. */
    private void leaves(ServerPlayer player) {
        stage.others.remove(player);
    }

    private ICitizenData who(int id) {
        return stage.citizens.stream().filter(one -> one.getId() == id).findFirst().orElseThrow();
    }

    private void stand(int id, BlockPos at) {
        if (places.put(id, at) == null) {
            AbstractEntityCitizen body = mock(AbstractEntityCitizen.class);
            when(body.isAlive()).thenReturn(true);
            when(body.blockPosition()).thenAnswer(invocation -> places.get(id));
            when(who(id).getEntity()).thenReturn(Optional.of(body));
        }
    }

    private List<String> options(ServerPlayer player, int id, String start) {
        return stage.talk.options(who(id), player.getUUID()).stream().filter(option -> option.startsWith(start)).toList();
    }

    private String option(ServerPlayer player, int id, String start) {
        return options(player, id, start).getFirst();
    }

    private String say(ServerPlayer player, int id, String option) {
        var answer = stage.talk.answer(player, who(id), option);
        return answer == null ? "" : answer.occasion();
    }

    private int liking(ServerPlayer player, int id) {
        return stage.friendship.rapport(who(id), player.getUUID());
    }

    private String state(ServerPlayer player) {
        return stage.calendarPages.page(stage.colony, player.getUUID()).festivity().state();
    }

    private Inventory pockets(ServerPlayer player) {
        return stage.inventory(player.getUUID());
    }

    /** The mod's own things the player carries. */
    private List<HolidayNote> carries(ServerPlayer player) {
        return IntStream.range(0, pockets(player).getContainerSize()).mapToObj(pockets(player)::getItem).flatMap(stack -> HolidayItem.read(stack).stream()).toList();
    }

    /** All the player has goes to the other's pockets. */
    private void hands(ServerPlayer from, ServerPlayer to) {
        for (int slot = 0; slot < pockets(from).getContainerSize(); slot++) {
            ItemStack stack = pockets(from).getItem(slot);
            pockets(from).setItem(slot, ItemStack.EMPTY);
            if (!stack.isEmpty()) {
                pockets(to).add(stack);
            }
        }
    }

    private List<String> past() {
        return stage.calendarPages.page(stage.colony, alex.getUUID()).past().stream().map(one -> one.event() + " " + one.names()).toList();
    }

    // The fair: one Craftsperson of the Year for the colony.

    @Test
    void ofTwoWhoChooseInOneTickTheFirstDecides() {
        stage.calendar.set(stage.colony, 1, 1);
        List<Integer> named = IntStream.rangeClosed(1, 6).filter(id -> !options(alex, id, "fair.best:").isEmpty()).boxed().toList();
        int one = named.get(0);
        int other = named.get(1);
        String alexs = option(alex, one, "fair.best:");
        String sams = option(sam, other, "fair.best:");
        String same = option(sam, one, "fair.best:");
        assertFalse(say(alex, one, alexs).isEmpty());
        int liking = liking(alex, one);
        assertEquals(LATE, say(sam, other, sams));
        assertEquals(LATE, say(sam, one, same));
        assertEquals(LATE, say(alex, one, alexs), "a second click");
        assertEquals(liking, liking(alex, one));
        assertEquals(0, liking(sam, one));
        assertEquals(0, liking(sam, other));
        assertEquals(1, stage.honors.titles(stage.colony).size());
        assertEquals(1, past().size(), past().toString());
    }

    // Flowers: a bouquet each, and only its own mayor brings it.

    @Test
    void aBouquetIsTakenAndBroughtOnce() {
        stage.calendar.set(stage.colony, 0, 6);
        String take = "bouquet.for:4:stranger:Colonist 4";
        assertFalse(say(alex, 3, take).isEmpty());
        say(alex, 3, take);
        assertEquals(1, carries(alex).size(), "two clicks in one tick");
        String give = option(alex, 4, "bouquet.give:");
        assertFalse(say(alex, 4, give).isEmpty());
        int[] after = {liking(alex, 3), liking(alex, 4), stage.bonds.rapport(who(3), who(4))};
        assertEquals(LATE, say(alex, 4, give));
        assertEquals(LATE, say(sam, 4, give), "it was Alex's");
        assertEquals(List.of(after[0], after[1], after[2]), List.of(liking(alex, 3), liking(alex, 4), stage.bonds.rapport(who(3), who(4))));
        assertEquals(List.of(), carries(alex));
        assertEquals(1, past().size());
        assertEquals("choose", state(sam));
        assertEquals("done", state(alex));
    }

    @Test
    void aBouquetHandedToTheOtherOrTakenAwayByThemLeavingDoesNothingForThem() {
        stage.calendar.set(stage.colony, 0, 6);
        say(alex, 3, "bouquet.for:4:stranger:Colonist 4");
        hands(alex, sam);
        assertEquals(List.of(), options(sam, 4, "bouquet.give:"));
        leaves(sam);
        assertFalse(options(alex, 3, "bouquet").isEmpty(), "Alex can have a new one");
        say(alex, 3, option(alex, 3, "bouquet").startsWith("bouquet.for") ? option(alex, 3, "bouquet") : "bouquet.for:4:stranger:Colonist 4");
        say(alex, 4, option(alex, 4, "bouquet.give:"));
        assertEquals(1, past().size());
        assertEquals(1, carries(sam).size());
        assertEquals(List.of(), options(sam, 4, "bouquet.give:"), "the old one is a keepsake");
        assertEquals(LATE, say(alex, 4, "bouquet.give:Colonist 3"), "and nothing more for Alex");
        assertEquals(1, past().size());
    }

    // The tournament: a ribbon each, given and given back once.

    @Test
    void aRibbonIsGivenOnceAndComesBackOnce() {
        stage.calendar.set(stage.colony, 1, 20);
        long[] time = {1000};
        Evenings evenings = new Evenings(stage.calendar, stage.events, colony -> time[0], colony -> false);
        evenings.check(List.of(stage.colony));
        assertFalse(say(alex, 1, option(alex, 1, "ribbon.give")).isEmpty());
        int liking = liking(alex, 1);
        assertEquals(LATE, say(alex, 1, "ribbon.give"));
        assertEquals(LATE, say(alex, 2, "ribbon.give"), "one a year, whoever it is");
        assertEquals(liking, liking(alex, 1));
        assertFalse(say(sam, 1, option(sam, 1, "ribbon.give")).isEmpty(), "both root for the same one");
        // Sam leaves before the evening and is back the next day.
        leaves(sam);
        time[0] = 12000;
        evenings.check(List.of(stage.colony));
        assertEquals(LATE, say(kim, 1, "ribbon.back"), "Kim has none there");
        assertFalse(say(alex, 1, "ribbon.back").isEmpty());
        assertEquals(LATE, say(alex, 1, "ribbon.back"));
        assertEquals(1, carries(alex).size());
        stage.calendar.next(stage.colony);
        stage.others.add(sam);
        assertFalse(say(sam, 1, option(sam, 1, "ribbon.back")).isEmpty());
        assertEquals(LATE, say(sam, 1, "ribbon.back"));
        assertEquals(1, carries(sam).size());
        assertEquals(sam.getUUID(), carries(sam).getFirst().mayor());
        assertEquals(List.of(), carries(kim));
    }

    // The harvest: three treats each, a pair brought together once.

    @Test
    void aTreatIsEatenOnceAndOnlyWhenItCounts() {
        stage.calendar.set(stage.colony, 2, 11);
        pockets(alex).setItem(0, new ItemStack(Items.BREAD, 16));
        pockets(sam).setItem(0, new ItemStack(Items.BREAD, 16));
        String alexs = stage.talk.choices(who(3), alex.getUUID(), BREAD).getFirst();
        String sams = stage.talk.choices(who(3), sam.getUUID(), BREAD).getFirst();
        assertEquals(alexs, sams, "both have the same two in mind");
        assertFalse(say(alex, 3, alexs).isEmpty());
        assertEquals(LATE, say(alex, 3, alexs));
        assertEquals(LATE, say(sam, 3, sams));
        assertEquals(15, pockets(alex).countItem(Items.BREAD));
        assertEquals(16, pockets(sam).countItem(Items.BREAD), "nothing is eaten for nothing");
        int with = Integer.parseInt(alexs.split(":")[1]);
        assertEquals(10, stage.bonds.rapport(who(3), who(with)));
        for (int round = 0; round < 2; round++) {
            for (int id = 1; id <= 6; id++) {
                for (ServerPlayer mayor : List.of(alex, sam)) {
                    for (String choice : List.copyOf(stage.talk.choices(who(id), mayor.getUUID(), BREAD))) {
                        say(mayor, id, choice);
                    }
                }
            }
        }
        assertTrue(pockets(alex).countItem(Items.BREAD) >= 13, "three a day at most");
        assertTrue(pockets(sam).countItem(Items.BREAD) >= 13, "three a day at most");
        assertEquals(32 - pockets(alex).countItem(Items.BREAD) - pockets(sam).countItem(Items.BREAD), past().size(), "every one eaten counted");
        for (int one = 1; one <= 6; one++) {
            for (int other = one + 1; other <= 6; other++) {
                assertTrue(stage.bonds.rapport(who(one), who(other)) <= 10, one + " and " + other + " twice");
            }
        }
    }

    @Test
    void theBreadGivenAwayMeanwhileIsNoTreat() {
        stage.calendar.set(stage.colony, 2, 11);
        pockets(alex).setItem(0, new ItemStack(Items.BREAD, 1));
        String choice = stage.talk.choices(who(3), alex.getUUID(), BREAD).getFirst();
        hands(alex, sam);
        assertEquals(LATE, say(alex, 3, choice));
        assertEquals(1, pockets(sam).countItem(Items.BREAD));
        assertEquals(List.of(), past());
    }

    // The Night of Remembrance: a candle each.

    private boolean candle(ServerPlayer player, String name) {
        return stage.calendarPages.ask(stage.colony, player, "candle:" + Candles.id(stage.calendar, stage.colony, name));
    }

    private void night() {
        ICitizenData dead = who(6);
        stage.events.post(new ColonistDied(dead));
        stage.citizens.remove(dead);
        stage.calendar.set(stage.colony, 2, 22);
    }

    @Test
    void aCandleEachHoweverTheyClickOrSwap() {
        night();
        assertTrue(candle(alex, "Colonist 6"));
        assertFalse(candle(alex, "Colonist 6"), "a second click");
        assertTrue(candle(sam, "Colonist 6"));
        assertEquals(1, carries(alex).size());
        assertEquals(1, carries(sam).size());
        // Sam takes Alex's too and puts down both.
        hands(alex, sam);
        List<HolidayNote> both = carries(sam);
        assertEquals(2, both.size());
        int x = 10;
        for (HolidayNote note : both) {
            stage.candles.put(stage.remembrance, stage.level(), new BlockPos(x++, 0, 0), note, "Sam");
        }
        pockets(sam).clearContent();
        for (ServerPlayer mayor : List.of(alex, sam)) {
            assertEquals("done", state(mayor));
            assertFalse(candle(mayor, "Colonist 6"), "no third one");
        }
        assertEquals(2, Candles.standing(stage.calendar, stage.colony));
        assertEquals(2, past().size());
        assertEquals(List.of(), carries(alex));
    }

    @Test
    void aCandleCarriedOffByWhoeverLeftIsReplacedAndNoLongerCounts() {
        night();
        candle(alex, "Colonist 6");
        HolidayNote gone = carries(alex).getFirst();
        hands(alex, sam);
        leaves(sam);
        assertEquals("lost", state(alex));
        assertTrue(candle(alex, "Colonist 6"));
        assertTrue(Candles.replaced(stage.remembrance, gone), "it can't be put down");
        assertFalse(Candles.replaced(stage.remembrance, carries(alex).getFirst()));
        HolidayNote mine = carries(alex).getFirst();
        stage.candles.put(stage.remembrance, stage.level(), new BlockPos(10, 0, 0), mine, "Alex");
        assertEquals(1, past().size());
        stage.calendar.next(stage.colony);
        stage.candles.put(stage.remembrance, stage.level(), new BlockPos(11, 0, 0), gone, "Sam");
        assertEquals(1, past().size(), "another day it is only a candle");
    }

    // Founding Day: a newcomer each, helped once.

    @Test
    void ofTwoWhoHelpTheSameNewcomerInOneTickOneDoes() {
        ICitizenData newcomer = stage.newcomer(7, "Colonist 7");
        FestivalYearSimulation.works(stage, newcomer, "farmer", 1);
        stage.calendar.set(stage.colony, 3, 24);
        stage.calendar.next(stage.colony);
        String ask = stage.talk.choices(newcomer, alex.getUUID(), "founding.help").getFirst();
        int helper = Integer.parseInt(ask.split(":")[1]);
        say(alex, 7, ask);
        say(sam, 7, ask);
        String alexs = option(alex, helper, "founding.");
        String sams = option(sam, helper, "founding.");
        assertFalse(say(alex, helper, alexs).isEmpty());
        int[] after = {liking(alex, 7), liking(alex, helper), stage.bonds.rapport(newcomer, who(helper))};
        assertEquals(LATE, say(sam, helper, sams));
        assertEquals(LATE, say(alex, helper, alexs));
        assertEquals(List.of(after[0], after[1], after[2]), List.of(liking(alex, 7), liking(alex, helper), stage.bonds.rapport(newcomer, who(helper))));
        assertEquals(0, liking(sam, 7));
        assertEquals(1, past().stream().filter(one -> one.startsWith("founding")).count(), past().toString());
    }

    // The Gift Exchange: a box each, and only its mayor has to do with it.

    private HolidayNote box(ServerPlayer mayor, int to, BlockPos at) {
        assertTrue(stage.calendarPages.ask(stage.colony, mayor, ExchangeWords.ask(to)));
        HolidayNote note = carries(mayor).getFirst();
        pockets(mayor).clearContent();
        assertEquals("", stage.boxes.place(stage.exchange, stage.level(), at, note, mayor));
        return note;
    }

    private String put(ServerPlayer player, HolidayNote note, BlockPos at, ItemStack stack) {
        return stage.boxes.put(stage.exchange, stage.level(), at, note, player, stack);
    }

    private String take(ServerPlayer player, HolidayNote note, BlockPos at) {
        return stage.boxes.take(stage.exchange, stage.level(), at, note, player);
    }

    private ItemStack liked(int id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(stage.gifts.set(who(id)).of(Taste.LIKE).stream().sorted().findFirst().orElseThrow())));
    }

    private void tomorrow(int days) throws InterruptedException {
        for (int day = 0; day < days; day++) {
            stage.calendar.next(stage.colony);
            for (int i = 0; i < 10; i++) {
                stage.exchange.check(List.of(stage.colony));
                stage.runTicks(20);
            }
        }
    }

    @Test
    void whatIsInABoxGoesInAndComesOutOnce() {
        stage.calendar.set(stage.colony, 3, 6);
        HolidayNote alexs = box(alex, 3, AT);
        HolidayNote sams = box(sam, 3, BESIDE);
        ItemStack mine = new ItemStack(Items.DIAMOND, 5);
        ItemStack theirs = new ItemStack(Items.DIAMOND, 5);
        assertEquals("another", put(sam, alexs, AT, theirs));
        assertEquals("", put(alex, alexs, AT, mine));
        assertEquals("full", put(alex, alexs, AT, mine), "a second click");
        assertEquals("another", put(sam, alexs, AT, theirs));
        assertEquals("another", take(sam, alexs, AT));
        assertEquals("another", take(kim, alexs, AT));
        assertEquals("", put(sam, sams, BESIDE, theirs));
        assertEquals(List.of(4, 4), List.of(mine.getCount(), theirs.getCount()));
        assertEquals("", take(alex, alexs, AT));
        assertEquals("waits", take(alex, alexs, AT), "a second click");
        assertEquals("another", take(alex, sams, BESIDE));
        assertEquals(1, pockets(alex).countItem(Items.DIAMOND));
        assertEquals(0, pockets(sam).countItem(Items.DIAMOND));
        assertFalse(stage.calendarPages.ask(stage.colony, sam, ExchangeWords.ask(4)), "theirs is full, no other");
    }

    @Test
    void aMayorWhoLeftIsStillTheOneWhoGave() throws Exception {
        stage.calendar.set(stage.colony, 3, 6);
        HolidayNote alexs = box(alex, 3, AT);
        HolidayNote sams = box(sam, 4, BESIDE);
        put(alex, alexs, AT, liked(3));
        put(sam, sams, BESIDE, liked(4));
        leaves(sam);
        int[] before = {liking(alex, 3), liking(sam, 4), liking(alex, 4)};
        tomorrow(2);
        assertTrue(liking(alex, 3) != before[0]);
        assertTrue(liking(sam, 4) != before[1]);
        assertEquals(before[2], liking(alex, 4));
        int[] once = {liking(alex, 3), liking(sam, 4)};
        tomorrow(2);
        assertEquals(List.of(once[0], once[1]), List.of(liking(alex, 3), liking(sam, 4)));
        assertEquals(2, past().size(), past().toString());
        assertEquals(Map.of(), stage.boxes.blocks);
    }

    @Test
    void whoeverIsAMayorNoMoreFillsNoBox() {
        stage.calendar.set(stage.colony, 3, 6);
        assertTrue(stage.calendarPages.ask(stage.colony, sam, ExchangeWords.ask(3)));
        HolidayNote carried = carries(sam).getFirst();
        rank(sam, IPermissions.FRIEND_RANK_ID);
        assertEquals("over", stage.boxes.place(stage.exchange, stage.level(), BESIDE, carried, sam));
        assertFalse(Boxes.current(stage.exchange, carried, stage.level(), null), "it goes from their pockets");
        rank(sam, IPermissions.OFFICER_RANK_ID);
        assertEquals("", stage.boxes.place(stage.exchange, stage.level(), BESIDE, carried, sam));
        rank(sam, IPermissions.FRIEND_RANK_ID);
        ItemStack diamond = new ItemStack(Items.DIAMOND);
        assertEquals("over", put(sam, carried, BESIDE, diamond));
        assertEquals(1, diamond.getCount());
        rank(sam, IPermissions.OFFICER_RANK_ID);
        assertEquals("", put(sam, carried, BESIDE, diamond));
        rank(sam, IPermissions.FRIEND_RANK_ID);
        assertTrue(Boxes.current(stage.exchange, carried, stage.level(), BESIDE), "a full one stays");
        assertEquals("", take(sam, carried, BESIDE), "what was theirs they get back");
        assertEquals(1, pockets(sam).countItem(Items.DIAMOND));
    }

    // Rights: a friend looks on, and an officer is as good as the owner.

    /** What a talk offers on the day beyond any other day's. */
    private boolean offered(ServerPlayer player) {
        return stage.citizens.stream().anyMatch(one -> stage.talk.options(one, player.getUUID()).stream()
                .anyMatch(option -> option.matches("(fair|bouquet|ribbon|harvest|founding)[.:]?.*")));
    }

    @Test
    void aFriendIsOfferedNothingOnAnyHolidayAndAnOfficerAllTheOwnerIs() {
        ICitizenData newcomer = stage.newcomer(7, "Colonist 7");
        FestivalYearSimulation.works(stage, newcomer, "farmer", 1);
        for (int[] day : new int[][] {{0, 6}, {1, 1}, {1, 20}, {2, 11}, {3, 24}}) {
            stage.calendar.set(stage.colony, day[0], day[1]);
            if (day[0] == 3) {
                stage.calendar.next(stage.colony);
            }
            for (ServerPlayer player : List.of(alex, sam, kim)) {
                pockets(player).setItem(0, new ItemStack(Items.BREAD, 5));
            }
            String when = "season " + day[0] + ", day " + day[1];
            assertTrue(offered(alex), when);
            assertTrue(offered(sam), when);
            assertFalse(offered(kim), when);
            assertEquals("guest", state(kim), when);
            // As a changed game could send it: every button the owner has.
            for (ICitizenData citizen : List.copyOf(stage.citizens)) {
                for (String option : stage.talk.options(citizen, alex.getUUID())) {
                    if (option.matches("(fair|bouquet|ribbon|harvest|founding)[.:]?.*")) {
                        List<String> sent = new java.util.ArrayList<>(stage.talk.choices(citizen, alex.getUUID(), option));
                        sent.add(option);
                        sent.forEach(one -> assertEquals("", say(kim, citizen.getId(), one), when + ": " + one));
                    }
                }
            }
            assertEquals(List.of(), carries(kim), when);
            assertEquals(5, pockets(kim).countItem(Items.BREAD), when);
        }
        night();
        assertFalse(candle(kim, "Colonist 6"));
        assertEquals("guest", state(kim));
        assertTrue(candle(sam, "Colonist 6"));
        stage.calendar.set(stage.colony, 3, 6);
        assertFalse(stage.calendarPages.ask(stage.colony, kim, ExchangeWords.ask(3)));
        assertEquals("guest", state(kim));
        assertTrue(stage.calendarPages.ask(stage.colony, sam, ExchangeWords.ask(3)));
        assertEquals(List.of(), carries(kim));
        assertEquals(0, stage.citizens.stream().mapToInt(one -> stage.friendship.rapport(one, kim.getUUID())).sum());
    }

    /** The owner takes the officer's rank away while their menu is open. */
    @Test
    void theButtonsOfAFormerOfficerDoNothing() {
        stage.calendar.set(stage.colony, 1, 20);
        String give = option(sam, 1, "ribbon.give");
        rank(sam, IPermissions.FRIEND_RANK_ID);
        assertEquals(LATE, say(sam, 1, give));
        stage.calendar.set(stage.colony, 2, 11);
        rank(sam, IPermissions.OFFICER_RANK_ID);
        pockets(sam).setItem(0, new ItemStack(Items.BREAD, 5));
        String treat = stage.talk.choices(who(3), sam.getUUID(), BREAD).getFirst();
        rank(sam, IPermissions.FRIEND_RANK_ID);
        assertEquals(LATE, say(sam, 3, treat));
        assertEquals(5, pockets(sam).countItem(Items.BREAD));
        assertEquals(List.of(), past());
    }
}
