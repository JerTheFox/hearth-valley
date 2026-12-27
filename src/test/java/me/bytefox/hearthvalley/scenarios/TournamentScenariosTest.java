package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.mojang.authlib.GameProfile;
import me.bytefox.hearthvalley.bonus.Effect;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.CalendarData;
import me.bytefox.hearthvalley.calendar.Evenings;
import me.bytefox.hearthvalley.calendar.HolidayItem;
import me.bytefox.hearthvalley.calendar.HolidayNote;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The Guards' Tournament: the mayor's ribbon, the evening's champion and the ribbon back with how its guard did. */
class TournamentScenariosTest {
    private static final String GIVE = "ribbon.give";
    private static final String BACK = "ribbon.back";
    private Stage stage;
    private Evenings evenings;
    private long time;
    private boolean raid;

    /** Guards in buildings of these levels, numbered from 1; then two farmers. It is the morning of the tournament. */
    private void tournament(int... levels) throws Exception {
        stage = new Stage(IntStream.rangeClosed(1, levels.length + 2).mapToObj(i -> "Colonist " + i).toArray(String[]::new));
        evenings = new Evenings(stage.calendar, stage.events, colony -> time, colony -> raid);
        for (int i = 0; i < levels.length; i++) {
            guard(i + 1, "knight", levels[i]);
        }
        stage.job(who(levels.length + 1), "farmer");
        stage.job(who(levels.length + 2), "farmer");
        morning();
    }

    /** The day begins, anew if it had: the list of guards is chosen as the bell rings. */
    private void morning() {
        stage.calendar.set(stage.colony, 1, 20);
        at(1000);
        stage.chat.clear();
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private ICitizenData who(int id) {
        return stage.citizens.stream().filter(citizen -> citizen.getId() == id).findFirst().orElseThrow();
    }

    private void guard(int id, String job, int level) {
        stage.job(who(id), job);
        IBuilding tower = mock(IBuilding.class);
        when(tower.getBuildingLevel()).thenReturn(level);
        when(who(id).getWorkBuilding()).thenReturn(tower);
    }

    private void at(long time) {
        this.time = time;
        evenings.check(List.of(stage.colony));
    }

    /** Sunset, and the guard with this share of the chances before them wins. */
    private void evening(double roll) {
        stage.dice(roll);
        at(12000);
    }

    private boolean can(ServerPlayer mayor, int id, String option) {
        return stage.talk.options(who(id), mayor.getUUID()).contains(option);
    }

    private boolean can(int id, String option) {
        return can(stage.player, id, option);
    }

    private String say(ServerPlayer mayor, int id, String option) {
        var answer = stage.talk.answer(mayor, who(id), option);
        return answer == null ? "" : answer.occasion();
    }

    private String say(int id, String option) {
        return say(stage.player, id, option);
    }

    private ServerPlayer officer() {
        ServerPlayer second = mock(ServerPlayer.class);
        UUID id = UUID.randomUUID();
        when(second.getUUID()).thenReturn(id);
        when(second.getGameProfile()).thenReturn(new GameProfile(id, "Sam"));
        stage.member(id, IPermissions.OFFICER_RANK_ID);
        return second;
    }

    private MayorBook.Festivity page() {
        return stage.calendarPages.page(stage.colony, stage.player.getUUID()).festivity();
    }

    private List<HolidayNote> ribbons(ServerPlayer mayor) {
        List<HolidayNote> notes = new ArrayList<>();
        var inventory = stage.inventory(mayor.getUUID());
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            HolidayItem.read(inventory.getItem(slot)).ifPresent(notes::add);
        }
        return notes;
    }

    private double health(int id) {
        return stage.life.colonist(who(id), Effect.NONE).guardHealth();
    }

    private void sick(int id) {
        when(who(id).getCitizenDiseaseHandler().isSick()).thenReturn(true);
    }

    private void restart() {
        stage.calendar.attach(CalendarData.factory().deserializer().apply(me.bytefox.hearthvalley.calendar.HolidayBase.save(stage.calendar), null));
    }

    private void days(int days) {
        IntStream.range(0, days).forEach(day -> stage.calendar.next(stage.colony));
    }

    private static String words(String key, Object... args) {
        return Component.translatable("hearthvalley." + key, args).getString();
    }

    private static String note(String kind, int chances, int of) {
        return "hearthvalley.holiday.tournament.guard." + kind + "|" + chances + "|" + of;
    }

    @Test
    void theBookNamesTheStrongestAFriendAndADarkHorseWithTheirChances() throws Exception {
        tournament(3, 5, 2, 1, 1);
        stage.friendship.change(who(3), stage.player.getUUID(), 25);
        morning();
        MayorBook.Festivity today = page();
        assertEquals("choose", today.state());
        assertEquals(List.of(new MayorBook.Somebody(2, "Colonist 2", note("strongest", 5, 12)), new MayorBook.Somebody(3, "Colonist 3", note("friend", 2, 12)),
                new MayorBook.Somebody(5, "Colonist 5", note("dark_horse", 1, 12))), today.people());
    }

    @Test
    void withoutAFriendThereAreTwoAndTheListStaysForTheDay() throws Exception {
        tournament(3, 5, 1);
        stage.friendship.change(who(1), stage.player.getUUID(), 19);
        assertEquals(List.of(2, 3), page().people().stream().map(MayorBook.Somebody::citizenId).toList());
        stage.friendship.change(who(1), stage.player.getUUID(), 30);
        restart();
        assertEquals(List.of(2, 3), page().people().stream().map(MayorBook.Somebody::citizenId).toList());
        sick(2);
        assertEquals(List.of(new MayorBook.Somebody(3, "Colonist 3", note("dark_horse", 1, 4))), page().people(), "nobody takes their place");
        stage.job(who(3), "farmer");
        assertEquals(List.of(1), page().people().stream().map(MayorBook.Somebody::citizenId).toList(), "chosen anew once nobody is left");
    }

    @ParameterizedTest
    @ValueSource(strings = {"knight", "ranger", "druid", "marksman", "huscarl", "cavalry"})
    void everyKindOfGuardCompetesAndNobodyInTraining(String job) throws Exception {
        tournament(1);
        guard(1, job, 1);
        stage.job(who(2), "combattraining");
        assertTrue(can(1, GIVE));
        assertFalse(can(2, GIVE));
        evening(0.99);
        assertEquals(List.of("tournament"), stage.honors.titles(who(1)));
    }

    @Test
    void anyGuardTakesTheRibbonAndThereIsOne() throws Exception {
        tournament(3, 5, 2, 1);
        int before = stage.friendship.rapport(who(4), stage.player.getUUID());
        assertTrue(can(1, GIVE) && can(2, GIVE) && can(3, GIVE) && can(4, GIVE));
        assertFalse(can(5, GIVE), "a farmer doesn't compete");
        assertEquals("holiday.tournament.ribbon", say(4, GIVE));
        assertEquals(before + 2, stage.friendship.rapport(who(4), stage.player.getUUID()));
        restart();
        for (int id = 1; id <= 4; id++) {
            assertFalse(can(id, GIVE));
            assertFalse(can(id, BACK), "not before the evening");
        }
        say(1, GIVE);
        say(4, BACK);
        assertEquals(before + 2, stage.friendship.rapport(who(4), stage.player.getUUID()));
        assertEquals(0, stage.friendship.rapport(who(1), stage.player.getUUID()));
        assertEquals(List.of(), ribbons(stage.player));
        assertEquals(new MayorBook.Festivity("given", List.of(new MayorBook.Somebody(4, "Colonist 4", "hearthvalley.holiday.tournament.guard.yours"))), page());
    }

    /** Dawn has come, the calendar's day hasn't yet: the guards still have their evening before them. */
    @Test
    void beforeAnEveningPutOffTheRibbonStaysWithTheGuard() throws Exception {
        tournament(1, 1);
        say(1, GIVE);
        raid = true;
        at(13000);
        stage.nextDay();
        assertFalse(can(1, BACK));
        raid = false;
        days(1);
        assertTrue(can(1, BACK));
        assertFalse(say(1, BACK).endsWith("out"), "how they did wasn't told");
    }

    @Test
    void theRibbonFlashesOnceTheMenuIsClosed() throws Exception {
        tournament(1, 1);
        boolean[] open = {true};
        stage.celebrations.busy(player -> open[0]);
        say(1, GIVE);
        stage.runTicks(40);
        assertEquals(List.of(), stage.sights);
        open[0] = false;
        stage.runTicks(20);
        assertEquals(List.of("ribbon 1"), stage.sights);
    }

    @Test
    void nobodyIsNamedInTheMorningAndTheDiceDecideInTheEvening() throws Exception {
        tournament(3, 5, 4);
        assertEquals(List.of(), stage.honors.titles(stage.colony));
        assertTrue(stage.feed.recent(Stage.COLONY, 1).stream().noneMatch(entry -> entry.kind().startsWith("holiday.tournament.")));
        // Chances 0 to 2 are the first guard's, 3 to 7 the second's, 8 to 11 the third's.
        evening(8.0 / 12);
        assertEquals(List.of("tournament"), stage.honors.titles(who(3)));
        assertEquals(1, stage.feed.recent(Stage.COLONY, 1).stream().filter(entry -> entry.kind().equals("holiday.tournament.winner")
                && entry.citizens().contains(3)).count());
        assertTrue(can(3, "praise:tournament"));
        assertEquals(new MayorBook.Festivity("done", List.of(new MayorBook.Somebody(3, "Colonist 3", ""))), page());
        assertEquals(List.of("Colonist 3"), stage.calendarPages.page(stage.colony, stage.player.getUUID()).past().getLast().names());
        assertEquals(List.of(words("holiday.tournament.announce", "Colonist 3")), stage.chat);
        assertFalse(can(1, GIVE), "too late for a ribbon");
        restart();
        at(12020);
        days(1);
        assertEquals(1, stage.chat.stream().filter(words("holiday.tournament.announce", "Colonist 3")::equals).count(), "once");
    }

    @Test
    void theRibbonDoesNotChangeTheOdds() throws Exception {
        for (int ribbon = 0; ribbon <= 3; ribbon++) {
            tournament(3, 5, 4);
            if (ribbon > 0) {
                say(ribbon, GIVE);
            }
            evening(2.0 / 12);
            assertEquals(List.of("tournament"), stage.honors.titles(who(1)), "ribbon " + ribbon);
            if (ribbon < 3) {
                tearDown();
            }
        }
    }

    @Test
    void theHornThenTheSaluteThenTheChampionAndTwoNeighbors() throws Exception {
        tournament(1, 1, 1);
        for (int id = 1; id <= 5; id++) {
            AbstractEntityCitizen body = mock(AbstractEntityCitizen.class);
            when(body.isAlive()).thenReturn(true);
            when(body.blockPosition()).thenReturn(new BlockPos(id, 0, 0));
            when(who(id).getEntity()).thenReturn(Optional.of(body));
        }
        evening(0);
        assertEquals(List.of("horn 1"), stage.sights);
        stage.chat.clear();
        stage.runTicks(1500);
        assertEquals(List.of("horn 1", "salute 1", "triumph 1"), stage.sights);
        assertEquals(3, stage.chat.size(), stage.chat.toString());
        assertTrue(stage.chat.get(0).matches("<Colonist 1> hearthvalley\\.line\\.holiday\\.tournament\\.champion\\.\\d(\\.f)?"), stage.chat.toString());
        assertTrue(stage.chat.subList(1, 3).stream().allMatch(line -> line.matches("<Colonist [2-5]> hearthvalley\\.line\\.holiday\\.tournament\\.cheer\\..+")),
                stage.chat.toString());
    }

    @Test
    void theOnlyGuardIsTheChampionInOtherWords() throws Exception {
        tournament(2);
        assertEquals(List.of(new MayorBook.Somebody(1, "Colonist 1", note("only", 2, 2))), page().people());
        say(1, GIVE);
        evening(0.5);
        assertEquals(List.of("tournament"), stage.honors.titles(who(1)));
        assertEquals(List.of(words("holiday.tournament.announce.alone", "Colonist 1"), words("holiday.tournament.favorite.won", "Colonist 1")), stage.chat);
    }

    @Test
    void withoutGuardsThereIsNoTournament() throws Exception {
        tournament();
        assertEquals(new MayorBook.Festivity("nobody", List.of()), page());
        evening(0);
        stage.runTicks(200);
        assertEquals(new MayorBook.Festivity("nobody", List.of()), page());
        assertEquals(List.of(), stage.chat);
        assertEquals(List.of(), stage.sights);
        assertEquals(List.of(), stage.honors.titles(stage.colony));
    }

    @Test
    void theFavoriteGivesTheRibbonBackWithHowTheyDid() throws Exception {
        tournament(1, 1);
        ServerPlayer second = officer();
        say(1, GIVE);
        say(second, 2, GIVE);
        evening(0);
        assertTrue(stage.chat.contains(words("holiday.tournament.favorite.won", "Colonist 1")), stage.chat.toString());
        assertEquals(new MayorBook.Festivity("back", List.of(new MayorBook.Somebody(1, "Colonist 1", ""),
                new MayorBook.Somebody(1, "Colonist 1", "hearthvalley.holiday.tournament.guard.yours"))), page());
        restart();
        assertFalse(can(2, BACK));
        assertEquals("holiday.tournament.back.won", say(1, BACK));
        assertEquals("holiday.tournament.back.lost", say(second, 2, BACK));
        HolidayNote mine = ribbons(stage.player).getFirst();
        assertEquals("Colonist 1", mine.name("worn"));
        assertEquals("Alex", mine.name("giver"));
        assertEquals("won", mine.name("outcome"));
        assertEquals(1, mine.year());
        assertEquals("lost", ribbons(second).getFirst().name("outcome"));
        assertFalse(can(1, BACK));
        say(1, BACK);
        assertEquals(1, ribbons(stage.player).size());
        assertEquals("done", page().state());
    }

    @Test
    void theRibbonWaitsUntilTheNextHolidayWithTheDayItIsFrom() throws Exception {
        tournament(1, 1);
        say(1, GIVE);
        evening(0.9);
        days(14);
        restart();
        assertTrue(can(1, BACK), "the day before the harvest");
        assertNull(page());
        stage.rank(IPermissions.FRIEND_RANK_ID);
        say(1, BACK);
        HolidayNote note = ribbons(stage.player).getFirst();
        assertEquals(List.of(1, 20, 1), List.of(note.season(), note.dayOfSeason(), note.year()), "still theirs, though no mayor any more");
        tearDown();
        tournament(1, 1);
        say(1, GIVE);
        evening(0.9);
        days(15);
        at(1000);
        assertFalse(can(1, BACK), "the harvest");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aFavoriteWhoFellIllOrLeftTheGuardDidNotCompete(boolean ill) throws Exception {
        tournament(5, 1);
        say(1, GIVE);
        if (ill) {
            sick(1);
        } else {
            stage.job(who(1), "farmer");
        }
        assertEquals("given", page().state());
        evening(0);
        assertEquals(List.of("tournament"), stage.honors.titles(who(2)));
        assertTrue(stage.chat.contains(words("holiday.tournament.favorite.out", "Colonist 1")), stage.chat.toString());
        assertEquals("holiday.tournament.back.out", say(1, BACK));
        assertEquals("out", ribbons(stage.player).getFirst().name("outcome"));
    }

    @Test
    void withNobodyLeftToCompeteTheRibbonStillComesBack() throws Exception {
        tournament(1);
        say(1, GIVE);
        sick(1);
        evening(0);
        assertEquals("back.none", page().state());
        assertEquals("holiday.tournament.back.out", say(1, BACK));
        assertEquals("nobody", page().state());
    }

    @Test
    void theRibbonIsLostWithAFavoriteWhoDied() throws Exception {
        tournament(1, 1);
        say(1, GIVE);
        ICitizenData dead = who(1);
        stage.citizens.remove(dead);
        stage.sweep();
        assertEquals("gone", page().state());
        assertFalse(can(2, GIVE), "no second one");
        ICitizenData newcomer = stage.newcomer(1, "Newcomer");
        stage.job(newcomer, "knight");
        evening(0.9);
        assertFalse(can(1, BACK), "whoever has their number now has no ribbon");
        assertEquals("done", page().state());
    }

    @Test
    void theChampionsTitleGoesWithThemAndComesBackWithThem() throws Exception {
        tournament(1, 1);
        evening(0);
        ICitizenData dead = who(1);
        stage.citizens.remove(dead);
        assertEquals(List.of(), stage.honors.titles(stage.colony));
        stage.calendarMove(1, 9);
        ICitizenData back = stage.newcomer(9, "Colonist 1");
        stage.job(back, "knight");
        assertEquals(List.of("tournament"), stage.honors.titles(back));
        assertEquals(0.10, health(9), 1e-9);
    }

    @Test
    void theChampionIsHealthierForAYearWhileTheyServe() throws Exception {
        tournament(1, 1);
        assertEquals(0, health(1), 1e-9);
        evening(0);
        assertEquals(0.10, health(1), 1e-9);
        assertEquals(0, health(2), 1e-9);
        assertEquals(List.of(new MayorBook.Title(1, "tournament", 10)), stage.calendarPages.page(stage.colony, stage.player.getUUID()).titles());
        stage.job(who(1), "farmer");
        assertEquals(0, health(1), 1e-9);
        assertEquals(List.of("tournament"), stage.honors.titles(who(1)), "the title stays");
        stage.job(who(1), "ranger");
        restart();
        assertEquals(0.10, health(1), 1e-9);
        assertEquals(0.20, stage.life.colonist(who(1), new Effect(0.08, 0.20, 0.10)).guardHealth(), 1e-9, "with the colony's own");
        days(95);
        assertEquals(0.10, health(1), 1e-9);
        days(1);
        assertEquals(0, health(1), 1e-9);
        // The village may have named them its craftsperson at the fair meanwhile.
        assertFalse(stage.honors.titles(who(1)).contains("tournament"));
    }

    @Test
    void theCraftspersonOfTheYearMayBeTheChampionToo() throws Exception {
        tournament(1);
        stage.calendar.set(stage.colony, 1, 1);
        assertEquals("praise.fair", say(1, "fair.best:15"));
        morning();
        evening(0);
        assertEquals(List.of("fair", "tournament"), stage.honors.titles(who(1)));
        Effect own = stage.life.colonist(who(1), Effect.NONE);
        assertEquals(0.15, own.xp(), 1e-9);
        assertEquals(0.10, own.guardHealth(), 1e-9);
    }

    @Test
    void theEveningCalledByHandIsTheSameOneAndComesOnce() throws Exception {
        tournament(1, 1);
        say(1, GIVE);
        stage.dice(0);
        assertTrue(evenings.now(stage.colony));
        assertEquals(List.of("tournament"), stage.honors.titles(who(1)));
        int rapport = stage.friendship.rapport(who(1), stage.player.getUUID());
        List<String> said = List.copyOf(stage.chat);
        // The other one would win now.
        stage.dice(0.9);
        assertFalse(evenings.now(stage.colony));
        at(12000);
        assertFalse(evenings.now(stage.colony));
        assertEquals(1, stage.honors.titles(stage.colony).size());
        assertEquals(List.of("tournament"), stage.honors.titles(who(1)));
        assertEquals(rapport, stage.friendship.rapport(who(1), stage.player.getUUID()));
        assertEquals(said, stage.chat);
        assertEquals("holiday.tournament.back.won", say(1, BACK));
        assertEquals(1, ribbons(stage.player).size());
    }

    @Test
    void lastYearsChampionMayWinAgain() throws Exception {
        tournament(1, 1);
        evening(0);
        days(96);
        at(1000);
        assertEquals("choose", page().state());
        evening(0);
        assertEquals(List.of(who(1)), stage.honors.titles(stage.colony).stream().filter(one -> one.title().equals("tournament"))
                .map(me.bytefox.hearthvalley.calendar.Honors.Title::citizen).toList());
    }

    @Test
    void aRaidPutsTheTournamentOff() throws Exception {
        tournament(1, 1);
        raid = true;
        evening(0);
        assertEquals(List.of(), stage.honors.titles(stage.colony));
        assertTrue(can(1, GIVE), "it hasn't begun yet");
        raid = false;
        at(14000);
        assertEquals(1, stage.honors.titles(stage.colony).size());
        assertEquals(List.of("horn 1"), stage.sights);
    }

    @Test
    void aDayThatWasOverFirstHasItsChampionTheNextMorningWithoutASalute() throws Exception {
        tournament(1, 1);
        say(1, GIVE);
        stage.sights.clear();
        stage.dice(0);
        restart();
        days(1);
        assertEquals(List.of("tournament"), stage.honors.titles(who(1)));
        assertTrue(stage.chat.contains(words("holiday.tournament.announce", "Colonist 1")));
        assertTrue(stage.chat.contains(words("holiday.tournament.favorite.won", "Colonist 1")));
        stage.runTicks(200);
        assertEquals(List.of(), stage.sights);
        assertEquals("holiday.tournament.back.won", say(1, BACK));
        assertEquals(20, ribbons(stage.player).getFirst().dayOfSeason());
        IntStream.range(0, 94).forEach(day -> stage.calendar.next(stage.colony));
        assertEquals(0.10, health(1), 1e-9, "a year from the tournament itself");
        days(1);
        assertEquals(0, health(1), 1e-9);
    }

    @Test
    void whoeverIsNoMayorOnlyLooksOn() throws Exception {
        tournament(1, 1);
        stage.rank(IPermissions.FRIEND_RANK_ID);
        assertEquals(new MayorBook.Festivity("guest", List.of()), page());
        assertFalse(can(1, GIVE));
        assertTrue(!say(1, GIVE).startsWith("holiday"));
        evening(0);
        assertEquals("done", page().state());
        assertEquals(List.of(words("holiday.tournament.announce", "Colonist 1")), stage.chat);
    }

    @Test
    void aGuardOutOfReachCannotTakeTheRibbonButStillCompetes() throws Exception {
        tournament(1, 1);
        stage.faraway.add(1);
        assertEquals(List.of(2), page().people().stream().map(MayorBook.Somebody::citizenId).toList());
        assertFalse(can(1, GIVE));
        evening(0);
        assertEquals(List.of("tournament"), stage.honors.titles(who(1)));
    }

    @Test
    void withHolidaysOffThereIsNothing() throws Exception {
        tournament(1, 1);
        say(1, GIVE);
        stage.calendar.festive(() -> false);
        evening(0);
        assertNull(page());
        assertFalse(can(1, GIVE) || can(1, BACK) || can(2, GIVE));
        assertEquals(List.of(), stage.honors.titles(stage.colony));
    }

    @Test
    void withAFullInventoryTheRibbonIsOnTheGround() throws Exception {
        tournament(1, 1);
        say(1, GIVE);
        evening(0);
        var inventory = stage.inventory(stage.player.getUUID());
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            inventory.setItem(slot, new ItemStack(net.minecraft.world.item.Items.SADDLE));
        }
        var answer = stage.talk.answer(stage.player, who(1), BACK);
        assertEquals(Component.translatable("hearthvalley.menu.ribbon.dropped"), answer.note());
        assertFalse(can(1, BACK));
    }

    @Test
    void theBellSaysWhereTheMayorIsWithIt() throws Exception {
        tournament(5, 2, 1);
        stage.friendship.change(who(2), stage.player.getUUID(), 25);
        morning();
        assertEquals(words("holiday.tournament.chat.choose.3", "Colonist 1", "Colonist 2", "Colonist 3"), rung());
        say(3, GIVE);
        assertEquals(words("holiday.tournament.chat.given", "Colonist 3"), rung());
        evening(0);
        assertEquals(words("holiday.tournament.chat.back", "Colonist 1", "Colonist 3"), rung());
        say(3, BACK);
        assertEquals(words("holiday.tournament.chat.done", "Colonist 1"), rung());
    }

    private String rung() {
        stage.chat.clear();
        stage.morning.bell(stage.colony);
        return stage.chat.getLast();
    }

    @Test
    void takingPartIsToldOnce() throws Exception {
        tournament(3, 5);
        assertEquals(List.of(), stage.deeds);
        say(1, GIVE);
        evening(0);
        say(1, BACK);
        assertEquals(List.of("tournament 1 " + stage.player.getUUID()), stage.deeds);
    }
}
