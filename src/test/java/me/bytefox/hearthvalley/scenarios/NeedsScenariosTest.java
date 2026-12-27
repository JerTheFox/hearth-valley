package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.api.event.ColonyDeleted;
import me.bytefox.hearthvalley.grief.Grief;
import me.bytefox.hearthvalley.needs.NeedKind;
import me.bytefox.hearthvalley.needs.Needs;
import me.bytefox.hearthvalley.needs.NeedsData;
import me.bytefox.hearthvalley.needs.NeedsTable;
import me.bytefox.hearthvalley.needs.facts.ColonyFacts;
import me.bytefox.hearthvalley.needs.facts.ColonyFacts.Citizen;
import me.bytefox.hearthvalley.needs.facts.ColonyFacts.Hut;
import me.bytefox.hearthvalley.needs.facts.ColonyFacts.Pos;
import me.bytefox.hearthvalley.voice.LineBook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Who needs the mayor, kind by kind: when each speaks up and who says it, what the player
 * puts aside, the words that stay put while a need lasts, and that requests are noted once a day, not by opening the book.
 */
class NeedsScenariosTest {
    private static final long DAY = 24000;
    private static final Pos WAREHOUSE = new Pos(1, 0, 0);
    private static final Pos BUILDER = new Pos(2, 0, 0);
    private static final Pos BAKERY = new Pos(3, 0, 0);
    private static final Pos HOSPITAL = new Pos(4, 0, 0);

    private Stage stage;
    private Needs needs;
    private NeedsData memory;
    private UUID alex;
    /** Game time in ticks, and the mod's day. */
    private long now = 1000;
    private long day = 10;
    private final List<Citizen> citizens = new ArrayList<>();
    private final List<Hut> huts = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey", "Ann Lowe", "Rylee Gray");
        alex = stage.player.getUUID();
        needs = needs();
        memory = new NeedsData();
        needs.attach(memory);
        // Darcy cooks, Hunter builds, Ann carries; Rylee has no job.
        citizens.add(cook(false));
        citizens.add(new Citizen(2, "Hunter Casey", false, "com.minecolonies.job.builder", true, false, BUILDER, List.of()));
        citizens.add(new Citizen(3, "Ann Lowe", false, "com.minecolonies.job.deliveryman", true, false, WAREHOUSE, List.of()));
        citizens.add(new Citizen(4, "Rylee Gray", false, "", true, false, null, List.of()));
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private Needs needs() {
        return new Needs(() -> NeedsTable.DEFAULT, LineBook.bundled(), stage.personalities, stage.friendship, stage.loneliness, stage.cohesion, stage.bonds,
                stage.grief, stage.calendar, stage.birthdays,
                colony -> new ColonyFacts(List.copyOf(citizens), List.copyOf(huts)), () -> now, () -> day, stage.events);
    }

    private static Citizen cook(boolean sick, String... requests) {
        return new Citizen(1, "Darcy Abbott", false, "com.minecolonies.job.cook", true, sick, BAKERY, List.of(requests));
    }

    private void set(int id, Citizen citizen) {
        citizens.set(id - 1, citizen);
    }

    private List<Needs.Card> cards() {
        return needs.cards(stage.colony, alex);
    }

    private List<Needs.Card> cards(NeedKind kind) {
        return cards().stream().filter(card -> card.need().kind() == kind).toList();
    }

    /** A new day of the mod's, and of the world's clock. */
    private void newDay() {
        day++;
        now += DAY;
        needs.newDay();
    }

    private void homeless(int id) {
        Citizen was = citizens.get(id - 1);
        set(id, new Citizen(id, was.name(), was.child(), was.job(), false, was.sick(), was.work(), was.requests()));
    }

    private static List<Integer> who(List<Needs.Card> cards) {
        return cards.stream().map(card -> card.need().citizen()).toList();
    }

    @Test
    void aWellRunColonyNeedsNobody() {
        assertEquals(List.of(), cards());
    }

    @Test
    void everyOneWithoutAHomeSpeaksForThemselves() {
        homeless(4);
        homeless(3);
        List<Needs.Card> homeless = cards(NeedKind.HOMELESS);
        assertEquals(List.of(3, 4), who(homeless));
        assertEquals("Ann Lowe", homeless.get(0).speaker());
        assertTrue(homeless.get(0).line().startsWith("hearthvalley.line.alert.homeless."), homeless.get(0).line());
    }

    @Test
    void theSickSpeakOnlyWhenNobodyCanTreatThem() {
        set(1, cook(true));
        assertEquals(1, cards(NeedKind.SICK_NO_HEALER).size(), "no hospital");
        huts.add(new Hut(HOSPITAL, "minecolonies:hospital", "com.minecolonies.building.hospital", 1, List.of()));
        assertEquals(HOSPITAL, cards(NeedKind.SICK_NO_HEALER).get(0).need().hut(), "a hospital without a healer");
        huts.set(0, new Hut(HOSPITAL, "minecolonies:hospital", "com.minecolonies.building.hospital", 1, List.of(4)));
        assertTrue(cards(NeedKind.SICK_NO_HEALER).isEmpty(), "a healer at work");
    }

    @Test
    void requestsAreNotedOnceADayWhetherTheBookIsOpenedOrNot() {
        set(1, cook(false, "r1"));
        cards();
        day++;
        assertTrue(cards(NeedKind.REQUEST_WAITING).isEmpty(), "opening the book notes nothing");
        needs.newDay();
        assertTrue(cards(NeedKind.REQUEST_WAITING).isEmpty(), "noted this morning");
        newDay();
        newDay();
        newDay();
        List<Needs.Card> waiting = cards(NeedKind.REQUEST_WAITING);
        assertEquals(1, waiting.size());
        assertEquals(3, waiting.get(0).need().days(), "nobody opened the book for three days");
        assertEquals(BAKERY, waiting.get(0).need().hut());
    }

    @Test
    void whoHoldsAGrudgeAgainstTheReaderIsThereTheStrongestFirst() {
        UUID officer = new UUID(7, 7);
        stage.friendship.change(stage.citizens.get(0), alex, -19);
        assertTrue(cards(NeedKind.GRUDGE).isEmpty(), "not a grudge yet");
        stage.friendship.change(stage.citizens.get(0), alex, -1);
        stage.friendship.change(stage.citizens.get(3), alex, -50);
        stage.friendship.change(stage.citizens.get(1), officer, -60);
        List<Needs.Card> grudges = cards(NeedKind.GRUDGE);
        assertEquals(List.of(4, 1), who(grudges));
        assertEquals("Rylee Gray", grudges.get(0).speaker());
        assertTrue(grudges.get(0).line().startsWith("hearthvalley.line.alert.grudge."), grudges.get(0).line());
        assertEquals(List.of(2), who(needs.cards(stage.colony, officer).stream().filter(card -> card.need().kind() == NeedKind.GRUDGE).toList()),
                "another mayor has their own");
    }

    @Test
    void theStarvingAreThereWhenTheyAreAQuarterOfTheGrownUps() {
        when(stage.citizens.get(1).getSaturation()).thenReturn(1.0);
        assertTrue(cards(NeedKind.HUNGRY).isEmpty(), "ready for a meal, not starving");
        when(stage.citizens.get(1).getSaturation()).thenReturn(0.9);
        List<Needs.Card> hungry = cards(NeedKind.HUNGRY);
        assertEquals(List.of(2), who(hungry), "one in four");
        assertTrue(hungry.get(0).line().startsWith("hearthvalley.line.bark.hungry."), hungry.get(0).line());
        when(stage.citizens.get(3).getSaturation()).thenReturn(0.0);
        assertEquals(List.of(4, 2), who(cards(NeedKind.HUNGRY)), "the hungriest first");
        when(stage.citizens.get(1).isChild()).thenReturn(true);
        when(stage.citizens.get(3).getSaturation()).thenReturn(5.0);
        assertTrue(cards(NeedKind.HUNGRY).isEmpty(), "grown-ups only");
    }

    @Test
    void fewerThanAQuarterStarvingIsTheOddCase() throws Exception {
        stage.close();
        stage = new Stage("A A", "B B", "C C", "D D", "E E");
        alex = stage.player.getUUID();
        needs = needs();
        needs.attach(memory);
        when(stage.citizens.get(0).getSaturation()).thenReturn(0.0);
        assertTrue(cards(NeedKind.HUNGRY).isEmpty(), "one in five");
    }

    @Test
    void illnessComesBeforeHungerThenAGrudgeThenAnOrder() {
        set(1, cook(true, "r1"));
        when(stage.citizens.get(1).getSaturation()).thenReturn(0.0);
        stage.friendship.change(stage.citizens.get(2), alex, -30);
        homeless(4);
        newDay();
        newDay();
        assertEquals(List.of(NeedKind.SICK_NO_HEALER, NeedKind.HUNGRY, NeedKind.GRUDGE, NeedKind.REQUEST_WAITING, NeedKind.HOMELESS),
                cards().stream().map(card -> card.need().kind()).distinct().toList());
    }

    private long hidden() {
        return needs.page(stage.colony, alex).stream().filter(me.bytefox.hearthvalley.book.MayorBook.Needed::hidden).count();
    }

    @Test
    void thePageCountsWhatIsHiddenWhileTheTroubleLasts() {
        homeless(3);
        homeless(4);
        assertEquals(0, hidden());
        needs.aside(stage.player, stage.colony, cards().stream().map(card -> card.need().id()).toList());
        assertEquals(2, hidden());
        set(4, new Citizen(4, "Rylee Gray", false, "", true, false, null, List.of()));
        assertEquals(1, hidden(), "Rylee has a home now");
        now += DAY;
        assertEquals(0, hidden(), "back by itself");
        assertEquals(List.of(3), who(cards()));
    }

    @Test
    void whatWasHiddenComesBackWhenAskedAndCanBeHiddenAgain() {
        homeless(3);
        homeless(4);
        List<String> ids = cards().stream().map(card -> card.need().id()).toList();
        needs.aside(stage.player, stage.colony, ids);
        assertEquals(2, needs.back(stage.player, stage.colony));
        assertEquals(0, hidden());
        assertEquals(1, needs.aside(stage.player, stage.colony, ids.subList(0, 1)), "from the same open book");
        assertEquals(List.of(4), who(cards()));
    }

    @Test
    void onlyOnesOwnComeBackAndOnlyInAColonyOneHasAPlaceIn() {
        homeless(4);
        UUID officer = new UUID(7, 7);
        needs.cards(stage.colony, officer);
        needs.snooze(stage.colony, officer, "homeless|citizen:4");
        needs.aside(stage.player, stage.colony, cards().stream().map(card -> card.need().id()).toList());
        stage.rank(99);
        assertEquals(0, needs.back(stage.player, stage.colony), "a stranger here");
        assertEquals(0, needs.back(stage.player, null), "no such colony");
        assertEquals(1, hidden());
        stage.rank(com.minecolonies.api.colony.permissions.IPermissions.FRIEND_RANK_ID);
        assertEquals(1, needs.back(stage.player, stage.colony));
        assertTrue(needs.cards(stage.colony, officer).isEmpty(), "the officer's stays hidden");
    }

    @Test
    void sleepingThroughTheNightDoesNotStretchAWait() {
        set(1, cook(false, "r1"));
        needs.newDay();
        for (int i = 0; i < 2; i++) {
            day++;
            now += DAY / 2;
            needs.newDay();
        }
        assertEquals(2, cards(NeedKind.REQUEST_WAITING).get(0).need().days());
    }

    @Test
    void aRequestAnsweredAndAskedAnewWaitsFromTheStart() {
        set(1, cook(false, "r1"));
        newDay();
        newDay();
        set(1, cook(false));
        newDay();
        set(1, cook(false, "r1"));
        newDay();
        assertTrue(cards(NeedKind.REQUEST_WAITING).isEmpty());
    }

    @Test
    void aWaitOutlivesARestart() {
        set(1, cook(false, "r1"));
        newDay();
        needs = needs();
        needs.attach(memory);
        newDay();
        assertEquals(1, cards(NeedKind.REQUEST_WAITING).get(0).need().days());
    }

    @Test
    void aBuilderShortOfMaterialsWaitsLikeAnyone() {
        set(2, new Citizen(2, "Hunter Casey", false, "com.minecolonies.job.builder", true, false, BUILDER, List.of("b1")));
        newDay();
        newDay();
        assertEquals("Hunter Casey", cards(NeedKind.REQUEST_WAITING).get(0).speaker());
    }

    @Test
    void aWaitShowsTheThingAskedFor() {
        set(1, new Citizen(1, "Darcy Abbott", false, "com.minecolonies.job.cook", true, false, BAKERY, List.of("r1"),
                List.of("minecraft:iron_pickaxe")));
        newDay();
        newDay();
        assertEquals("minecraft:iron_pickaxe", cards(NeedKind.REQUEST_WAITING).get(0).need().item());
    }

    @Test
    void theNeighbourWhoLikesTheLonelyOneBestAsksTheMayorToLookIn() {
        ICitizenData darcy = stage.citizens.get(0);
        stage.loneliness.isLonely(darcy);
        stage.passDays(me.bytefox.hearthvalley.village.Loneliness.SETTLING_IN);
        stage.bonds.nudge(darcy, stage.citizens.get(2), 5);
        List<Needs.Card> lonely = cards(NeedKind.NEIGHBOR_LONELY).stream().filter(card -> card.need().citizen() == 1).toList();
        assertEquals(1, lonely.size());
        assertEquals(3, lonely.get(0).need().speaker(), "Ann likes Darcy a little");
        assertEquals("Darcy Abbott", lonely.get(0).need().args().get(0));
    }

    @Test
    void aThirdSpeaksOfAQuarrel() {
        stage.bonds.nudge(stage.citizens.get(0), stage.citizens.get(1), -45);
        List<Needs.Card> quarrel = cards(NeedKind.NEIGHBOR_QUARREL);
        assertEquals(1, quarrel.size());
        assertFalse(Set.of(1, 2).contains(quarrel.get(0).need().speaker()), "not one of the two");
        assertEquals(List.of(1, 2), quarrel.get(0).need().who());
    }

    @Test
    void someoneCloseAsksTheMayorToComfortAMourner() {
        stage.grief.mourn(stage.citizens.get(0), stage.citizens.get(3), Grief.FAMILY_DAYS);
        stage.bonds.nudge(stage.citizens.get(0), stage.citizens.get(1), 20);
        List<Needs.Card> grief = cards(NeedKind.NEIGHBOR_GRIEF);
        assertEquals(2, grief.get(0).need().speaker(), "Hunter is Darcy's friend");
        assertEquals(1, grief.get(0).need().citizen(), "it is about Darcy");
    }

    @Test
    void aFriendRemindsOfABirthdayTomorrowThePlayerKnows() {
        stage.calendar.next(stage.colony);
        stage.calendar.next(stage.colony);
        ICitizenData darcy = stage.citizens.get(0);
        // Darcy's birthday is spring 2; the calendar goes back to spring 1, the day before.
        stage.birthdays.setToday(darcy);
        stage.calendar.set(stage.colony, 0, 1);
        assertTrue(cards(NeedKind.BIRTHDAY_TOMORROW).isEmpty(), "the mayor doesn't know it");
        stage.birthdays.learn(darcy, alex);
        assertEquals(1, cards(NeedKind.BIRTHDAY_TOMORROW).size());
    }

    @Test
    void everyoneOfAKindIsThere() {
        for (Citizen citizen : List.copyOf(citizens)) {
            homeless(citizen.id());
        }
        assertEquals(List.of(1, 2, 3, 4), who(cards(NeedKind.HOMELESS)));
    }

    @Test
    void aLonelyOneWithNoNeighbourToAskForThemIsShownWithoutWords() {
        ICitizenData darcy = stage.citizens.get(0);
        stage.loneliness.isLonely(darcy);
        stage.passDays(me.bytefox.hearthvalley.village.Loneliness.SETTLING_IN);
        stage.citizens.retainAll(List.of(darcy));
        citizens.retainAll(List.of(citizens.get(0)));
        List<Needs.Card> lonely = cards(NeedKind.NEIGHBOR_LONELY);
        assertEquals(List.of(1), who(lonely));
        assertEquals("", lonely.get(0).line());
        assertEquals("", lonely.get(0).speaker());
    }

    @Test
    void theWordsStayWhileTheNeedLasts() {
        set(1, cook(true));
        String first = cards(NeedKind.SICK_NO_HEALER).get(0).line();
        for (int i = 0; i < 5; i++) {
            assertEquals(first, cards(NeedKind.SICK_NO_HEALER).get(0).line());
        }
    }

    @Test
    void theMostUrgentKindsComeFirstAndALongerWaitBeforeAShorter() {
        set(1, cook(true));
        set(3, new Citizen(3, "Ann Lowe", false, "com.minecolonies.job.deliveryman", true, false, WAREHOUSE, List.of("old")));
        set(4, new Citizen(4, "Rylee Gray", false, "", false, false, null, List.of()));
        newDay();
        set(1, cook(true, "new"));
        newDay();
        newDay();
        newDay();
        assertEquals(List.of(NeedKind.SICK_NO_HEALER, NeedKind.REQUEST_WAITING, NeedKind.HOMELESS),
                cards().stream().map(card -> card.need().kind()).distinct().toList());
        List<Needs.Card> waiting = cards(NeedKind.REQUEST_WAITING);
        assertEquals(3, waiting.get(0).need().speaker(), "Ann asked a day before Darcy");
        assertEquals(3, waiting.get(0).need().days());
        assertEquals(2, waiting.get(1).need().days());
    }

    @Test
    void whatIsPutAsideComesBackADayLaterIfTheTroubleLasts() {
        set(1, cook(true));
        String id = cards().get(0).need().id();
        assertTrue(needs.snooze(stage.colony, alex, id));
        assertTrue(cards().isEmpty(), "put aside");
        needs = needs();
        needs.attach(memory);
        assertTrue(cards().isEmpty(), "still aside after a restart");
        now += DAY;
        assertEquals(1, cards().size(), "back: Darcy is still sick");
    }

    @Test
    void aGroupPutAsideComesBackOnlyWithSomeoneNew() {
        homeless(3);
        homeless(4);
        assertEquals(2, needs.aside(stage.player, stage.colony, cards().stream().map(card -> card.need().id()).toList()));
        assertTrue(cards().isEmpty());
        homeless(2);
        assertEquals(List.of(2), who(cards()), "the new one alone");
        needs = needs();
        needs.attach(memory);
        assertEquals(List.of(2), who(cards()), "after a restart too");
        now += DAY;
        assertEquals(List.of(2, 3, 4), who(cards()), "a day later everyone still without a home");
    }

    @Test
    void whoHasNoPlaceInTheColonyPutsNothingAside() {
        homeless(4);
        List<String> ids = cards().stream().map(card -> card.need().id()).toList();
        stage.rank(99);
        assertEquals(0, needs.aside(stage.player, stage.colony, ids));
        assertEquals(1, cards().size());
        stage.rank(com.minecolonies.api.colony.permissions.IPermissions.FRIEND_RANK_ID);
        assertEquals(1, needs.aside(stage.player, stage.colony, ids), "who may read the page may tidy it: it is their own");
        assertEquals(0, needs.aside(stage.player, null, ids), "no such colony");
    }

    @Test
    void whatIsPutAsideOnceIsNotPutOffFurtherBySayingItAgain() {
        homeless(4);
        String id = cards().get(0).need().id();
        assertTrue(needs.snooze(stage.colony, alex, id));
        now += DAY - 1;
        assertFalse(needs.snooze(stage.colony, alex, id));
        now++;
        assertEquals(1, cards().size());
    }

    @Test
    void aNewcomerWithADeadColonistsNumberIsNotPutAsideForThem() {
        homeless(4);
        needs.snooze(stage.colony, alex, cards().get(0).need().id());
        stage.events.post(new me.bytefox.hearthvalley.api.event.ColonistDied(stage.citizens.get(3)));
        assertEquals(List.of(4), who(cards()));
    }

    @Test
    void onlyWhatThePlayerWasShownCanBePutAside() {
        set(1, cook(true));
        assertFalse(needs.snooze(stage.colony, alex, "sick_no_healer|citizen:1"), "not shown yet");
        cards();
        assertFalse(needs.snooze(stage.colony, alex, "made up"));
        assertFalse(needs.snooze(stage.colony, new UUID(7, 7), "sick_no_healer|citizen:1"), "shown to Alex, not to them");
    }

    @Test
    void aDeletedColonysNeedsAreForgotten() {
        set(1, cook(true));
        needs.snooze(stage.colony, alex, cards().get(0).need().id());
        stage.events.post(new ColonyDeleted(Stage.COLONY));
        assertEquals(1, cards().size(), "a new colony with the same id starts clean");
    }
}
