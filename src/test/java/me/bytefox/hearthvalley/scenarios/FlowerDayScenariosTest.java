package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.mojang.authlib.GameProfile;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.CalendarData;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.talk.TalkMenu;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The Flower Festival: a mayor takes one bouquet from a colonist to a neighbour of their choice. */
class FlowerDayScenariosTest {
    private Stage stage;
    /** The calendar as it was loaded last; null before the first restart. */
    private CalendarData saved;

    /** A colony of so many on the morning of the festival; everyone a stranger to everyone. */
    private void village(int people) throws Exception {
        stage = new Stage(IntStream.rangeClosed(1, people).mapToObj(i -> "Colonist " + i).toArray(String[]::new));
        stage.calendar.set(stage.colony, 0, 6);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private ICitizenData who(int id) {
        return stage.citizens.get(id - 1);
    }

    private List<String> options(int id) {
        return stage.talk.options(who(id), stage.player.getUUID());
    }

    private List<String> choices(int id) {
        return stage.talk.choices(who(id), stage.player.getUUID(), "bouquet");
    }

    private String say(int id, String option) {
        return stage.talk.answer(stage.player, who(id), option).occasion();
    }

    private MayorBook.Calendar page() {
        return stage.calendarPages.page(stage.colony, stage.player.getUUID());
    }

    private void relation(int one, int other, int rapport) {
        stage.bonds.nudge(who(one), who(other), rapport - stage.bonds.rapport(who(one), who(other)));
    }

    /** The world is saved and loaded again. */
    private void restart() {
        saved = CalendarData.factory().deserializer().apply((saved == null ? stage.calendarData : saved).save(new CompoundTag(), null), null);
        stage.calendar.attach(saved);
    }

    private ServerPlayer officer() {
        ServerPlayer second = mock(ServerPlayer.class);
        UUID id = UUID.randomUUID();
        when(second.getUUID()).thenReturn(id);
        when(second.getGameProfile()).thenReturn(new GameProfile(id, "Sam"));
        stage.member(id, IPermissions.OFFICER_RANK_ID);
        return second;
    }

    @Test
    void aColonistNamesOneTheyQuarrelWithOneTheyLikeAndAStranger() throws Exception {
        village(8);
        relation(1, 2, -15);
        relation(1, 3, -40);
        relation(1, 4, 12);
        relation(1, 5, 25);
        relation(1, 6, 60);
        // Seven knows someone already, eight nobody.
        relation(7, 2, 20);
        assertTrue(options(1).contains("bouquet"));
        assertEquals(List.of("bouquet.for:3:quarrel:Colonist 3", "bouquet.for:5:warm:Colonist 5", "bouquet.for:8:stranger:Colonist 8"), choices(1));
        assertEquals("choose", page().festivity().state());
    }

    @Test
    void thereAreStrangersInPlaceOfAQuarrelAndAFriendship() throws Exception {
        village(6);
        assertEquals(List.of("bouquet.for:6:stranger:Colonist 6", "bouquet.for:5:stranger:Colonist 5", "bouquet.for:4:stranger:Colonist 4"), choices(1));
    }

    @Test
    void theBouquetMakesPeaceAndTheYearRemembersIt() throws Exception {
        village(3);
        relation(1, 2, -60);
        assertEquals("holiday.flowers.send.quarrel", say(1, "bouquet.for:2:quarrel:Colonist 2"));
        assertEquals(-60, stage.bonds.rapport(who(1), who(2)), "nothing changes until it is brought");
        assertEquals("carry", page().festivity().state());
        assertEquals(List.of("Colonist 2", "Colonist 1"), page().festivity().people().stream().map(MayorBook.Somebody::name).toList());
        assertFalse(options(3).stream().anyMatch(option -> option.startsWith("bouquet.give")));
        assertTrue(options(2).contains("bouquet.give:Colonist 1"));

        TalkMenu.Answer answer = stage.talk.answer(stage.player, who(2), "bouquet.give:Colonist 1");
        assertEquals("holiday.flowers.receive.quarrel", answer.occasion());
        assertFalse(TalkMenu.said((citizen, player, occasion, args) -> java.util.Optional.empty(), who(2), stage.player.getUUID(), answer).getString().isBlank());
        assertEquals(-20, stage.bonds.rapport(who(1), who(2)));
        assertEquals(2, stage.friendship.rapport(who(1), stage.player.getUUID()));
        assertEquals(2, stage.friendship.rapport(who(2), stage.player.getUUID()));
        assertEquals("done", page().festivity().state());
        String mayor = stage.player.getGameProfile().getName();
        assertEquals(List.of(new MayorBook.Past(1, "flowers", "flowers.peace", List.of("Colonist 1", "Colonist 2", mayor))), page().past());
        assertTrue(stage.feed.recent(Stage.COLONY, 1).stream().anyMatch(entry -> entry.kind().equals("holiday.flowers.peace")
                && entry.names().equals(List.of("Colonist 1", "Colonist 2", mayor))));
        assertEquals("", say(2, "bouquet.give:Colonist 1"), "once");
        assertEquals("", say(1, "bouquet.for:3:stranger:Colonist 3"), "one bouquet a mayor");
        IntStream.rangeClosed(1, 3).forEach(id -> assertFalse(options(id).stream().anyMatch(option -> option.startsWith("bouquet"))));
    }

    @Test
    void howMuchCloserTheTwoGrow() throws Exception {
        village(2);
        for (int[] pair : new int[][] {{-15, -5}, {-10, 0}, {-9, 10}, {0, 10}, {9, 19}, {10, 20}, {19, 29}, {20, 30}, {29, 39}, {-100, -20}}) {
            stage.calendar.set(stage.colony, 0, 6);
            relation(1, 2, pair[0]);
            say(1, choices(1).getFirst());
            say(2, "bouquet.give:Colonist 1");
            assertEquals(pair[1], stage.bonds.rapport(who(1), who(2)), "from " + pair[0]);
        }
    }

    @Test
    void newFriendsAreInTheFeedOnce() throws Exception {
        village(2);
        relation(1, 2, 25);
        say(1, "bouquet.for:2:warm:Colonist 2");
        say(2, "bouquet.give:Colonist 1");
        assertEquals(List.of("bond.friends"), stage.feed.recent(Stage.COLONY, 1).stream().map(entry -> entry.kind())
                .filter(kind -> kind.startsWith("bond.") || kind.startsWith("holiday.flowers.")).toList());
        assertEquals("flowers.friends", page().past().getFirst().event());
    }

    @Test
    void theMayorMayThinkBetterOfItUntilTheBouquetIsBrought() throws Exception {
        village(4);
        say(1, "bouquet.for:4:stranger:Colonist 4");
        say(2, "bouquet.for:3:stranger:Colonist 3");
        assertFalse(options(4).stream().anyMatch(option -> option.startsWith("bouquet.give")));
        assertTrue(options(3).contains("bouquet.give:Colonist 2"));
    }

    @Test
    void theDeadTheIllAndTheGoneLeaveTheBouquetFree() throws Exception {
        village(4);
        say(1, "bouquet.for:4:stranger:Colonist 4");
        when(who(4).getCitizenDiseaseHandler().isSick()).thenReturn(true);
        assertEquals("choose", page().festivity().state());
        assertEquals("", say(4, "bouquet.give:Colonist 1"));
        say(1, "bouquet.for:3:stranger:Colonist 3");
        ICitizenData three = who(3);
        stage.afterlife.died(three, stage.now());
        stage.citizens.remove(three);
        assertEquals("choose", page().festivity().state());
        assertEquals(List.of("bouquet.for:2:stranger:Colonist 2"), choices(1));
    }

    @Test
    void onlyThoseAtHandAndGrownUpTakePart() throws Exception {
        village(4);
        when(who(2).isChild()).thenReturn(true);
        stage.faraway.add(3);
        assertEquals(List.of("bouquet.for:4:stranger:Colonist 4"), choices(1));
        assertFalse(options(2).contains("bouquet"));
        assertEquals("", say(1, "bouquet.for:3:stranger:Colonist 3"), "not offered");
        assertEquals("", say(1, "bouquet.for:x"));
        assertEquals("", say(1, "bouquet.for:"));
        assertEquals("", say(1, "bouquet"));
        assertEquals("choose", page().festivity().state());
    }

    @Test
    void amongFriendsThereIsNobodyToBringItTo() throws Exception {
        village(3);
        relation(1, 2, 30);
        relation(1, 3, 45);
        relation(2, 3, 80);
        IntStream.rangeClosed(1, 3).forEach(id -> assertFalse(options(id).contains("bouquet")));
        assertEquals("nobody", page().festivity().state());
    }

    @Test
    void aColonyOfOneOrOfNobodyHasAPageToo() throws Exception {
        village(1);
        assertEquals("nobody", page().festivity().state());
        stage.citizens.clear();
        assertEquals("nobody", page().festivity().state());
    }

    @Test
    void aHundredColonistsStillNameThree() throws Exception {
        village(100);
        assertEquals(3, choices(50).size());
        assertEquals("choose", page().festivity().state());
    }

    @Test
    void twoMayorsBringABouquetEachButNotToTheSameTwo() throws Exception {
        village(3);
        ServerPlayer second = officer();
        say(1, "bouquet.for:2:stranger:Colonist 2");
        stage.talk.answer(second, who(2), "bouquet.for:1:stranger:Colonist 1");
        say(2, "bouquet.give:Colonist 1");
        assertEquals("", stage.talk.answer(second, who(1), "bouquet.give:Colonist 2").occasion(), "the two were brought together already");
        assertEquals("choose", stage.calendarPages.page(stage.colony, second.getUUID()).festivity().state());
        assertEquals(List.of("bouquet.for:3:stranger:Colonist 3"), stage.talk.choices(who(1), second.getUUID(), "bouquet"));
        stage.talk.answer(second, who(1), "bouquet.for:3:stranger:Colonist 3");
        assertEquals("holiday.flowers.receive.stranger", stage.talk.answer(second, who(3), "bouquet.give:Colonist 1").occasion());
        assertEquals(List.of("Sam"), page().past().stream().map(past -> past.names().get(2)).filter("Sam"::equals).toList());
    }

    @Test
    void aFriendOfTheColonyOnlyLooksOn() throws Exception {
        village(3);
        stage.rank(IPermissions.FRIEND_RANK_ID);
        assertFalse(options(1).contains("bouquet"));
        assertEquals("", say(1, "bouquet.for:2:stranger:Colonist 2"));
        assertEquals("guest", page().festivity().state());
    }

    @Test
    void theBouquetLastsThroughARestartAndEndsWithTheDay() throws Exception {
        village(3);
        say(1, "bouquet.for:2:stranger:Colonist 2");
        restart();
        assertTrue(options(2).contains("bouquet.give:Colonist 1"));
        say(2, "bouquet.give:Colonist 1");
        restart();
        assertEquals("done", page().festivity().state());
        assertEquals(1, page().past().size());
        stage.calendar.next(stage.colony);
        assertNull(page().festivity());
        assertFalse(options(1).contains("bouquet"));
        assertEquals("", say(1, "bouquet.for:3:stranger:Colonist 3"));
    }

    @Test
    void aNewNumberKeepsTheBouquetAndAFreedOneDoesNotGetIt() throws Exception {
        village(4);
        say(1, "bouquet.for:2:stranger:Colonist 2");
        ICitizenData two = who(2);
        String before = Citizens.key(two);
        when(two.getId()).thenReturn(9);
        stage.events.post(new CitizenCameBack(before, Citizens.key(two), two));
        assertTrue(options(2).contains("bouquet.give:Colonist 1"));
        stage.afterlife.died(two, stage.now());
        stage.citizens.remove(two);
        // MineColonies gives the dead one's number to a stranger.
        stage.newcomer(9, "Rowan Ellis");
        stage.afterlife.sweep(stage.colony, stage.now());
        assertEquals("choose", page().festivity().state());
    }

    @Test
    void withHolidaysOffThereAreNoBouquets() throws Exception {
        village(3);
        stage.calendar.festive(() -> false);
        assertFalse(options(1).contains("bouquet"));
        assertNull(page().festivity());
    }

    @Test
    void theYearsAreKeptForTen() throws Exception {
        village(2);
        for (int year = 1; year <= 12; year++) {
            relation(1, 2, 0);
            say(1, "bouquet.for:2:stranger:Colonist 2");
            say(2, "bouquet.give:Colonist 1");
            for (int day = 0; day < 96; day++) {
                stage.calendar.next(stage.colony);
            }
        }
        assertEquals(IntStream.rangeClosed(3, 12).boxed().toList(), page().past().stream().map(MayorBook.Past::year).toList());
    }

    private List<String> givers() {
        return page().festivity().people().stream().map(one -> one.citizenId() + " " + one.note().substring(one.note().lastIndexOf('.') + 1)).toList();
    }

    @Test
    void theBookNamesThreeToGetABouquetFrom() throws Exception {
        village(6);
        assertEquals(List.of("1 stranger", "2 stranger", "3 stranger"), givers());
        assertEquals("choose", page().festivity().state());
        // The list is made for the day: a quarrel now changes nothing in it.
        relation(5, 6, -30);
        assertEquals(List.of("1 stranger", "2 stranger", "3 stranger"), givers());
        assertTrue(options(6).contains("bouquet"), "anyone else will do too");
    }

    @Test
    void oneInAQuarrelOneWhoGetsAlongAndOneWhoKnowsNobodyComeFirst() throws Exception {
        village(6);
        relation(5, 6, -30);
        relation(3, 4, 15);
        stage.calendar.resetFestival(stage.colony);
        assertEquals(List.of("5 quarrel", "3 warm", "1 stranger"), givers());
    }

    @Test
    void whoeverCannotIsLeftOutAndOnceNobodyIsLeftTheListIsMadeAnew() throws Exception {
        village(6);
        assertEquals(List.of("1 stranger", "2 stranger", "3 stranger"), givers());
        stage.faraway.add(1);
        assertEquals(List.of("2 stranger", "3 stranger"), givers());
        stage.faraway.addAll(List.of(2, 3));
        assertEquals(List.of("4 stranger", "5 stranger", "6 stranger"), givers());
        stage.faraway.clear();
        assertEquals(List.of("4 stranger", "5 stranger", "6 stranger"), givers());
        // It is saved with the day.
        restart();
        relation(5, 6, -30);
        assertEquals(List.of("4 stranger", "5 stranger", "6 stranger"), givers());
    }
}
