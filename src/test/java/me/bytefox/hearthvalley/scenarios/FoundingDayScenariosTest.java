package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.buildings.workerbuildings.ITownHall;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import com.mojang.authlib.GameProfile;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.ColonistGrewUp;
import me.bytefox.hearthvalley.bonus.ColonyLife;
import me.bytefox.hearthvalley.bonus.Effect;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.CalendarData;
import me.bytefox.hearthvalley.calendar.Evenings;
import me.bytefox.hearthvalley.calendar.HolidayBase;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.village.CohesionTable.Outcomes;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Founding Day: a mayor finds a newcomer somebody to teach them or show them around, and the evening sums up the year. */
class FoundingDayScenariosTest {
    private static final String HELP = "founding.help";
    private static final String FRIENDS = "founding.friends";
    private static final String WHO = "hearthvalley.holiday.founding.who.";
    private Stage stage;
    private Evenings evenings;
    private long time;

    /** So many founders, numbered from 1; the calendar has begun. */
    private void colony(int founders) throws Exception {
        stage = new Stage(IntStream.rangeClosed(1, founders).mapToObj(i -> "Colonist " + i).toArray(String[]::new));
        evenings = new Evenings(stage.calendar, stage.events, colony -> time, colony -> false);
        ITownHall hall = mock(ITownHall.class);
        when(hall.getPosition()).thenReturn(new BlockPos(5, 70, 5));
        when(stage.colony.getServerBuildingManager().getTownHall()).thenReturn(hall);
        when(stage.colony.getCenter()).thenReturn(new BlockPos(1, 64, 1));
        stage.citizens.forEach(stage.loneliness::since);
        stage.calendar.next(stage.colony);
        stage.passDays(1);
    }

    /** They come on this day of the season, 0 spring to 3 winter. */
    private ICitizenData comes(int id, int season, int day) {
        ICitizenData citizen = stage.newcomer(id, "Colonist " + id);
        stage.calendar.set(stage.colony, season, day);
        return citizen;
    }

    /** The morning of Founding Day. */
    private void founding() {
        stage.calendar.set(stage.colony, 3, 24);
        stage.calendar.next(stage.colony);
        at(1000);
        stage.chat.clear();
        stage.sights.clear();
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private ICitizenData who(int id) {
        return stage.citizens.stream().filter(citizen -> citizen.getId() == id).findFirst().orElseThrow();
    }

    private void works(int id, String job, int level) {
        stage.job(who(id), job);
        WorkerBuildingModule module = mock(WorkerBuildingModule.class);
        when(module.getPrimarySkill()).thenReturn(Skill.Strength);
        when(who(id).getJob().getWorkModule()).thenReturn(module);
        when(who(id).getCitizenSkillHandler().getLevel(any())).thenAnswer(call -> call.getArgument(0) == Skill.Strength ? level : 90);
    }

    private void stands(int id, int x) {
        AbstractEntityCitizen body = mock(AbstractEntityCitizen.class);
        when(body.isAlive()).thenReturn(true);
        when(body.blockPosition()).thenReturn(new BlockPos(x, 0, 0));
        when(who(id).getEntity()).thenReturn(Optional.of(body));
    }

    private void at(long time) {
        this.time = time;
        evenings.check(List.of(stage.colony));
    }

    private void restart() {
        stage.calendar.attach(CalendarData.factory().deserializer().apply(HolidayBase.save(stage.calendar), null));
    }

    private ServerPlayer officer() {
        ServerPlayer second = mock(ServerPlayer.class);
        UUID id = UUID.randomUUID();
        when(second.getUUID()).thenReturn(id);
        when(second.getGameProfile()).thenReturn(new GameProfile(id, "Sam"));
        stage.member(id, IPermissions.OFFICER_RANK_ID);
        return second;
    }

    private List<String> options(ServerPlayer mayor, int id) {
        return stage.talk.options(who(id), mayor.getUUID()).stream().filter(option -> option.startsWith("founding.")).toList();
    }

    private List<String> options(int id) {
        return options(stage.player, id);
    }

    private List<String> helpers(ServerPlayer mayor, int id) {
        return options(mayor, id).isEmpty() ? List.of() : stage.talk.choices(who(id), mayor.getUUID(), options(mayor, id).getFirst());
    }

    private List<String> helpers(int id) {
        return helpers(stage.player, id);
    }

    private String say(ServerPlayer mayor, int id, String option) {
        var answer = stage.talk.answer(mayor, who(id), option);
        return answer == null ? "" : answer.occasion();
    }

    private String say(int id, String option) {
        return say(stage.player, id, option);
    }

    /** The mayor asks the newcomer and then the helper. */
    private void helped(ServerPlayer mayor, int newcomer, int helper) {
        say(mayor, newcomer, helpers(mayor, newcomer).stream().filter(option -> option.startsWith("founding.ask:" + helper + ":")).findFirst().orElseThrow());
        say(mayor, helper, options(mayor, helper).stream().filter(option -> option.startsWith("founding.agree:") || option.startsWith("founding.introduce:")).findFirst().orElseThrow());
    }

    private MayorBook.Festivity page(ServerPlayer mayor) {
        return stage.calendarPages.page(stage.colony, mayor.getUUID()).festivity();
    }

    private MayorBook.Festivity page() {
        return page(stage.player);
    }

    private List<Integer> named() {
        return page().people().stream().map(MayorBook.Somebody::citizenId).toList();
    }

    private int liking(ServerPlayer mayor, int id) {
        return stage.friendship.rapport(who(id), mayor.getUUID());
    }

    private double learning(int id) {
        return stage.life.colonist(who(id), Effect.NONE).xp();
    }

    private List<MayorBook.Past> past() {
        return stage.calendarPages.page(stage.colony, stage.player.getUUID()).past().stream().filter(one -> one.holiday().equals("founding")).toList();
    }

    private static String words(String key, Object... args) {
        return Component.translatable("hearthvalley." + key, args).getString();
    }

    @Test
    void theBookNamesTheThreeNewestAndWhatTheyLack() throws Exception {
        colony(3);
        comes(4, 0, 20);
        comes(5, 1, 5);
        comes(6, 2, 7);
        comes(7, 3, 3);
        stage.bonds.nudge(who(6), who(1), 40);
        founding();
        assertEquals(new MayorBook.Festivity("choose", List.of(new MayorBook.Somebody(7, "Colonist 7", WHO + "came.winter|0"),
                new MayorBook.Somebody(6, "Colonist 6", WHO + "came.autumn|1"), new MayorBook.Somebody(5, "Colonist 5", WHO + "came.summer|0"))), page());
        restart();
        assertEquals(List.of(7, 6, 5), named(), "the list stays for the day");
        for (int id : List.of(5, 6, 7)) {
            assertEquals(List.of(HELP), options(id));
        }
        for (int id : List.of(1, 2, 3, 4)) {
            assertEquals(List.of(), options(id), "only they have the button");
        }
    }

    @Test
    void whoeverGrewUpInTheYearIsANewcomerAndAChildIsNot() throws Exception {
        colony(3);
        ICitizenData child = stage.newcomer(4, "Colonist 4");
        when(child.isChild()).thenReturn(true);
        ICitizenData younger = stage.newcomer(5, "Colonist 5");
        when(younger.isChild()).thenReturn(true);
        stage.calendar.set(stage.colony, 0, 12);
        stage.calendar.set(stage.colony, 2, 2);
        when(child.isChild()).thenReturn(false);
        stage.events.post(new ColonistGrewUp(child));
        founding();
        assertEquals(List.of(new MayorBook.Somebody(4, "Colonist 4", WHO + "grown.autumn|0")), page().people());
    }

    @Test
    void aNewcomerIsOneForAYear() throws Exception {
        colony(3);
        comes(4, 0, 2);
        founding();
        assertEquals(List.of(4), named());
        founding();
        assertEquals("lonely", page().state(), "that was the year before");
    }

    /** The calendar stands still while nobody plays there: what counts is its days, not the game's. */
    @Test
    void theYearIsTheCalendars() throws Exception {
        colony(3);
        comes(4, 2, 7);
        stage.passDays(300);
        founding();
        assertEquals(List.of(new MayorBook.Somebody(4, "Colonist 4", WHO + "came.autumn|0")), page().people());
    }

    /** A world from before the day somebody came was kept: the mod's own days tell about when. */
    @Test
    void inAnOlderWorldTheSeasonIsLeftOut() throws Exception {
        colony(3);
        stage.passDays(20);
        ICitizenData citizen = comes(4, 2, 7);
        stage.loneliness.since(citizen);
        stage.passDays(40);
        stage.calendar.set(stage.colony, 3, 24);
        var saved = HolidayBase.save(stage.calendar);
        assertTrue(saved.contains("settled"));
        saved.remove("settled");
        stage.calendar.attach(CalendarData.factory().deserializer().apply(saved, null));
        stage.calendar.next(stage.colony);
        assertEquals(List.of(new MayorBook.Somebody(4, "Colonist 4", WHO + "new|0")), page().people());
    }

    private net.minecraft.nbt.CompoundTag settled() {
        return HolidayBase.save(stage.calendar).getCompound("settled");
    }

    /** The guess at an older world's days is made on its first new day and stays, whatever the game's days do after. */
    @Test
    void inAnOlderWorldTheDayIsGuessedOnce() throws Exception {
        colony(3);
        stage.passDays(20);
        stage.loneliness.since(comes(4, 0, 11));
        stage.passDays(300);
        stage.loneliness.since(comes(5, 2, 7));
        stage.passDays(4);
        var saved = HolidayBase.save(stage.calendar);
        saved.remove("settled");
        stage.calendar.attach(CalendarData.factory().deserializer().apply(saved, null));
        stage.calendar.set(stage.colony, 2, 12);
        assertEquals(java.util.Set.of(Citizens.key(who(4)), Citizens.key(who(5))), settled().getAllKeys(), "nothing for the founders");
        assertEquals(0, settled().getCompound(Citizens.key(who(4))).getInt("day"), "not before the calendar began");
        int guessed = settled().getCompound(Citizens.key(who(5))).getInt("day");
        assertTrue(guessed > 0 && guessed <= 59, "not after today: " + guessed);
        var before = settled();
        restart();
        stage.passDays(500);
        founding();
        assertEquals(before, settled());
        assertEquals(List.of(new MayorBook.Somebody(5, "Colonist 5", WHO + "new|0")), page().people());
    }

    /** MineColonies gives whoever is brought back a new id, and a day may begin before the mod knows them again. */
    @Test
    void whoeverIsBroughtBackIsNoNewerThanBefore() throws Exception {
        colony(3);
        comes(4, 1, 7);
        var since = settled().get(Citizens.key(who(4)));
        for (int id : List.of(2, 4)) {
            ICitizenData before = who(id);
            stage.afterlife.died(before, stage.now());
            stage.citizens.remove(before);
            ICitizenData back = stage.newcomer(id + 10, before.getName());
            stage.calendar.set(stage.colony, 2, id);
            stage.afterlife.sweep(stage.colony, stage.now());
            assertFalse(settled().contains(Citizens.key(before)));
            assertEquals(id == 4 ? since : null, settled().get(Citizens.key(back)));
        }
        founding();
        assertEquals(List.of(new MayorBook.Somebody(14, "Colonist 4", WHO + "came.summer|0")), page().people());
    }

    @Test
    void whoeverIsGoneForGoodIsForgotten() throws Exception {
        colony(3);
        comes(4, 1, 7);
        ICitizenData left = comes(5, 1, 8);
        ICitizenData dead = who(4);
        stage.afterlife.died(dead, stage.now());
        stage.citizens.removeAll(List.of(dead, left));
        stage.afterlife.forgetGone(stage.now());
        assertEquals(java.util.Set.of(Citizens.key(dead)), settled().getAllKeys(), "the undertaker may still bring them back");
        stage.passDays(100);
        stage.afterlife.sweep(stage.colony, stage.now());
        stage.afterlife.forgetGone(stage.now());
        assertTrue(settled().isEmpty());
    }

    @Test
    void aMasterTheOldestAndWhoeverTheyGetAlongWithCanHelp() throws Exception {
        colony(5);
        comes(6, 2, 7);
        works(6, "farmer", 8);
        works(2, "farmer", 20);
        works(3, "farmer", 30);
        works(4, "baker", 60);
        stage.bonds.nudge(who(6), who(5), 10);
        stage.bonds.nudge(who(6), who(4), 9);
        founding();
        assertEquals(List.of("founding.ask:3:craft:Colonist 3", "founding.ask:1:elder:Colonist 1", "founding.ask:5:close:Colonist 5"), helpers(6));
        works(3, "farmer", 8);
        works(2, "farmer", 7);
        assertEquals(List.of("founding.ask:1:elder:Colonist 1", "founding.ask:5:close:Colonist 5"), helpers(6), "nobody knows more than they do");
        stage.bonds.nudge(who(6), who(5), -1);
        assertEquals(List.of("founding.ask:1:elder:Colonist 1"), helpers(6), "nobody they get along with");
    }

    @Test
    void theMasterTeachesAndBothHaveTitles() throws Exception {
        colony(5);
        comes(6, 2, 7);
        works(6, "farmer", 8);
        works(3, "farmer", 30);
        founding();
        assertEquals("holiday.founding.hope.craft", say(6, "founding.ask:3:craft:Colonist 3"));
        assertEquals(0, stage.bonds.rapport(who(6), who(3)), "nothing before the helper is asked");
        assertEquals(List.of("founding.agree:Colonist 6"), options(3));
        restart();
        assertEquals("holiday.founding.agree.craft", say(3, options(3).getFirst()));
        assertEquals(10, stage.bonds.rapport(who(6), who(3)));
        assertEquals(2, liking(stage.player, 6));
        assertEquals(2, liking(stage.player, 3));
        assertEquals(List.of("founding.pupil"), stage.honors.titles(who(6)));
        assertEquals(List.of("founding.mentor"), stage.honors.titles(who(3)));
        assertEquals(0.15, learning(6), 1e-9);
        assertEquals(0, learning(3), 1e-9);
        assertEquals("done", page().state());
        assertEquals(List.of(new MayorBook.Past(2, "founding", "founding.craft", List.of("Colonist 6", "Colonist 3", "Alex"))), past());
        assertEquals(List.of(), options(6));
        assertEquals(List.of(), options(3));
        assertEquals("", say(3, "founding.agree:Colonist 6"), "once");
        assertEquals(10, stage.bonds.rapport(who(6), who(3)));
        assertEquals(List.of("helped Colonist 3 Colonist 6"), Chronicles.village(stage), "who helps first, once");
        IntStream.range(0, 23).forEach(day -> stage.calendar.next(stage.colony));
        assertEquals(List.of("founding.pupil"), stage.honors.titles(who(6)), "the 24th day of the year");
        stage.calendar.next(stage.colony);
        assertEquals(List.of(), stage.honors.titles(stage.colony));
        assertEquals(0, learning(6), 1e-9);
    }

    @Test
    void thePupilsShareDoesNotAddUpWithTheCraftspersons() throws Exception {
        colony(4);
        comes(5, 0, 10);
        works(5, "farmer", 8);
        works(2, "farmer", 30);
        stage.calendar.set(stage.colony, 1, 2);
        HolidayBase.award(stage.honors, stage.colony, "fair", who(5), 24);
        founding();
        helped(stage.player, 5, 2);
        assertEquals(List.of("fair", "founding.pupil"), stage.honors.titles(who(5)));
        assertEquals(0.15, learning(5), 1e-9);
    }

    /** Below 40 a pupil learns their share less what the whole colony loses. */
    @Test
    void aPupilOfAColonyBelow40LearnsTheirShareLessWhatTheColonyLoses() throws Exception {
        colony(4);
        comes(5, 0, 10);
        works(5, "farmer", 8);
        works(2, "farmer", 30);
        founding();
        helped(stage.player, 5, 2);
        assertEquals(List.of("founding.pupil"), stage.honors.titles(who(5)));
        stage.cohesion.requests(colony -> new Outcomes(0, 0, 10, 10));
        for (int id : List.of(1, 3)) {
            stage.friendship.change(who(id), stage.player.getUUID(), -30 - liking(stage.player, id));
        }
        assertTrue(stage.cohesion.score(stage.colony).value() < 40);
        Effect low = stage.life.effect(stage.colony);
        assertEquals(-0.05, low.xp(), 1e-9);
        assertEquals(0.10, stage.life.colonist(who(5), low).xp(), 1e-9);
        assertEquals(-0.05, stage.life.colonist(who(2), low).xp(), 1e-9, "their mentor learns as slowly as the rest");
        stage.bonuses = new ColonyLife.Settings(true, 2);
        assertEquals(0.20, stage.life.colonist(who(5), stage.life.effect(stage.colony)).xp(), 1e-9);
    }

    @Test
    void theNeighborBringsTheirTwoBestFriendsAlong() throws Exception {
        colony(6);
        comes(7, 2, 7);
        stage.bonds.nudge(who(1), who(2), 90);
        stage.bonds.nudge(who(1), who(3), 30);
        stage.bonds.nudge(who(1), who(4), 60);
        stage.bonds.nudge(who(1), who(5), 29);
        founding();
        assertEquals("holiday.founding.hope.neighbors", say(7, helpers(7).getFirst()));
        assertEquals("holiday.founding.agree.neighbors", say(1, options(1).getFirst()));
        assertEquals(List.of(10, 10, 0, 10, 0, 0), IntStream.rangeClosed(1, 6).mapToObj(id -> stage.bonds.rapport(who(7), who(id))).toList());
        assertEquals(List.of(), stage.honors.titles(stage.colony));
        assertEquals("founding.neighbors", past().getLast().event());
        assertEquals(2, liking(stage.player, 7));
        assertEquals(2, liking(stage.player, 1));
        assertEquals(0, liking(stage.player, 2));
    }

    @Test
    void aNeighborWithoutFriendsComesAlone() throws Exception {
        colony(3);
        comes(4, 2, 7);
        stage.bonds.nudge(who(1), who(2), 29);
        founding();
        helped(stage.player, 4, 1);
        assertEquals(10, stage.bonds.rapport(who(4), who(1)));
        assertEquals(0, stage.bonds.rapport(who(4), who(2)));
    }

    @Test
    void anotherHelperCanBeChosenUntilTheOneIsAsked() throws Exception {
        colony(3);
        comes(4, 2, 7);
        works(4, "farmer", 8);
        works(3, "farmer", 30);
        founding();
        say(4, "founding.ask:3:craft:Colonist 3");
        assertEquals(new MayorBook.Festivity("ask", List.of(new MayorBook.Somebody(3, "Colonist 3", WHO + "craft"),
                new MayorBook.Somebody(4, "Colonist 4", WHO + "again"))), page());
        assertEquals(List.of(HELP), options(4));
        assertEquals("holiday.founding.hope.neighbors", say(4, "founding.ask:1:elder:Colonist 1"));
        assertEquals(List.of(), options(3));
        assertEquals(List.of("founding.agree:Colonist 4"), options(1));
        assertEquals(new MayorBook.Somebody(1, "Colonist 1", WHO + "neighbors"), page().people().getFirst());
        assertEquals("", say(3, "founding.agree:Colonist 4"));
    }

    @Test
    void withNoNewcomersThoseWithTheFewestFriendsAreNamed() throws Exception {
        colony(5);
        stage.bonds.nudge(who(1), who(2), 50);
        stage.bonds.nudge(who(1), who(3), 50);
        works(4, "farmer", 5);
        works(5, "farmer", 50);
        founding();
        assertEquals(new MayorBook.Festivity("lonely", List.of(new MayorBook.Somebody(4, "Colonist 4", WHO + "lonely|0"),
                new MayorBook.Somebody(5, "Colonist 5", WHO + "lonely|0"), new MayorBook.Somebody(2, "Colonist 2", WHO + "lonely|1"))), page());
        assertEquals(List.of(FRIENDS), options(4));
        assertEquals(List.of("founding.ask:1:elder:Colonist 1"), helpers(4), "a master isn't who they need");
        assertEquals("holiday.founding.hope.lonely", say(4, helpers(4).getFirst()));
        assertEquals(List.of("founding.introduce:Colonist 4"), options(1));
        assertEquals("holiday.founding.agree.neighbors", say(1, options(1).getFirst()));
        assertEquals(10, stage.bonds.rapport(who(4), who(2)));
    }

    @Test
    void anotherMayorDoesNotSeeWhoeverHasBeenHelped() throws Exception {
        colony(3);
        comes(4, 1, 7);
        comes(5, 2, 7);
        founding();
        ServerPlayer sam = officer();
        assertEquals(List.of(5, 4), page(sam).people().stream().map(MayorBook.Somebody::citizenId).toList());
        // Sam had the same one in mind and was late.
        say(sam, 5, helpers(sam, 5).getFirst());
        helped(stage.player, 5, 1);
        assertEquals("choose", page(sam).state());
        assertEquals(List.of(4), page(sam).people().stream().map(MayorBook.Somebody::citizenId).toList());
        assertEquals(List.of(), options(sam, 5));
        assertEquals(List.of(), options(sam, 1));
        assertEquals("", say(sam, 1, "founding.agree:Colonist 5"));
        helped(sam, 4, 1);
        assertEquals(2, liking(sam, 4));
        assertEquals("done", page(sam).state());
    }

    @Test
    void aHelperHasTimeForTwo() throws Exception {
        colony(2);
        comes(3, 0, 7);
        comes(4, 1, 7);
        comes(5, 2, 7);
        founding();
        ServerPlayer sam = officer();
        ServerPlayer kim = officer();
        helped(stage.player, 5, 1);
        helped(sam, 4, 1);
        assertEquals(List.of("founding.ask:2:elder:Colonist 2"), helpers(kim, 3));
        assertEquals("", say(kim, 3, "founding.ask:1:elder:Colonist 1"));
    }

    @Test
    void aFriendOfTheColonyOnlySees() throws Exception {
        colony(3);
        comes(4, 2, 7);
        founding();
        stage.rank(IPermissions.FRIEND_RANK_ID);
        assertEquals(new MayorBook.Festivity("guest", List.of()), page());
        assertEquals(List.of(), options(4));
        assertEquals("", say(4, "founding.ask:1:elder:Colonist 1"));
    }

    @Test
    void aSickOrFarawayColonistIsLeftOut() throws Exception {
        colony(3);
        comes(4, 1, 7);
        comes(5, 2, 7);
        when(who(1).getCitizenDiseaseHandler().isSick()).thenReturn(true);
        stage.faraway.add(2);
        founding();
        assertEquals(List.of("founding.ask:3:elder:Colonist 3"), helpers(5).stream().limit(1).toList());
        when(who(5).getCitizenDiseaseHandler().isSick()).thenReturn(true);
        assertEquals(List.of(4), named(), "nobody takes their place");
        assertEquals(List.of(), options(5));
    }

    @Test
    void withFewerThanTwoGrownUpsThereAreTheSaluteAndTheYear() throws Exception {
        colony(1);
        ICitizenData child = stage.newcomer(2, "Colonist 2");
        when(child.isChild()).thenReturn(true);
        founding();
        assertEquals(new MayorBook.Festivity("nobody", List.of()), page());
        assertEquals(List.of(), options(1));
        at(12000);
        assertEquals(List.of("salute 5, 70, 5 for 1200"), stage.sights);
        assertEquals("founding.year", past().getLast().event());
    }

    @Test
    void theMentorsDeathLeavesThePupilTheirShareAndANewJobKeepsIt() throws Exception {
        colony(3);
        comes(4, 2, 7);
        works(4, "farmer", 8);
        works(3, "farmer", 30);
        founding();
        helped(stage.player, 4, 3);
        stage.citizens.remove(who(3));
        works(4, "baker", 2);
        assertEquals(List.of("founding.pupil"), stage.honors.titles(who(4)));
        assertEquals(0.15, learning(4), 1e-9);
        assertEquals("done", page().state());
    }

    @Test
    void aHelperWhoIsGoneOrLearnsNoMoreThanThePupilIsChosenAnew() throws Exception {
        colony(3);
        comes(4, 2, 7);
        works(4, "farmer", 8);
        works(3, "farmer", 30);
        founding();
        say(4, "founding.ask:3:craft:Colonist 3");
        works(4, "baker", 8);
        assertEquals("choose", page().state(), "another trade");
        assertEquals("", say(3, "founding.agree:Colonist 4"));
        say(4, "founding.ask:1:elder:Colonist 1");
        assertEquals("ask", page().state());
        stage.citizens.remove(who(1));
        assertEquals("choose", page().state());
        assertEquals(List.of("founding.ask:2:elder:Colonist 2"), helpers(4));
    }

    @Test
    void whoeverIsBroughtBackIsStillTheNewcomerAskedFor() throws Exception {
        colony(3);
        comes(4, 2, 7);
        founding();
        say(4, "founding.ask:1:elder:Colonist 1");
        ICitizenData before = who(4);
        stage.citizens.remove(before);
        ICitizenData back = stage.newcomer(9, "Colonist 4");
        stage.events.post(new CitizenCameBack(Citizens.key(before), Citizens.key(back), back));
        assertEquals(List.of("founding.agree:Colonist 4"), options(1));
        say(1, options(1).getFirst());
        assertEquals(10, stage.bonds.rapport(back, who(1)));
    }

    @Test
    void theEveningSumsUpTheYearUnderFireworks() throws Exception {
        colony(4);
        comes(5, 0, 10);
        works(5, "farmer", 8);
        works(3, "farmer", 30);
        stage.calendar.set(stage.colony, 1, 1);
        say(3, stage.talk.options(who(3), stage.player.getUUID()).stream().filter(option -> option.startsWith("fair.best:")).findFirst().orElseThrow());
        stage.calendar.set(stage.colony, 1, 20);
        stage.job(who(4), "knight");
        at(1000);
        at(12000);
        founding();
        helped(stage.player, 5, 3);
        assertEquals(List.of(), stage.chat.stream().filter(line -> !line.startsWith("<")).toList());
        stage.runTicks(400);
        stage.chat.clear();
        stage.sights.clear();
        at(12000);
        assertEquals(List.of(words("holiday.past.founding.year.both", "1", "0", "0", "Colonist 3", "Colonist 4"),
                words("holiday.founding.announce.craft", "Colonist 5", "Colonist 3")), stage.chat);
        assertEquals(List.of("salute 5, 70, 5 for 1200"), stage.sights);
        assertEquals(new MayorBook.Past(2, "founding", "founding.year.both", List.of("1", "0", "0", "Colonist 3", "Colonist 4")), past().getLast());
        assertEquals("done", page().state());
        restart();
        at(12020);
        stage.calendar.next(stage.colony);
        assertEquals(1, stage.sights.size(), "once");
        assertEquals(2, past().size());
    }

    @Test
    void theSaluteWaitsForTheMenuAndWithoutATownHallIsOverTheCenter() throws Exception {
        colony(3);
        when(stage.colony.getServerBuildingManager().getTownHall()).thenReturn(null);
        founding();
        boolean[] open = {true};
        stage.celebrations.busy(player -> open[0]);
        at(12000);
        stage.runTicks(40);
        assertEquals(List.of(), stage.sights);
        open[0] = false;
        stage.runTicks(20);
        assertEquals(List.of("salute 1, 64, 1 for 1200"), stage.sights);
    }

    @Test
    void aDayOverBeforeItsEveningIsSummedUpInTheBookOnly() throws Exception {
        colony(3);
        founding();
        stage.calendar.next(stage.colony);
        assertEquals(List.of(), stage.sights);
        assertEquals(List.of(), stage.chat);
        assertEquals(new MayorBook.Past(2, "founding", "founding.year", List.of("0", "0", "0")), past().getLast());
    }

    @Test
    void withoutAMayorsWordNobodyIsBroughtTogether() throws Exception {
        colony(3);
        comes(4, 2, 7);
        founding();
        say(4, helpers(4).getFirst());
        at(12000);
        stage.calendar.next(stage.colony);
        assertEquals(0, stage.bonds.rapport(who(4), who(1)));
        assertEquals(List.of(), options(1));
        assertEquals(List.of("founding.year"), past().stream().map(MayorBook.Past::event).toList());
    }

    /** Whoever comes to the colony after sunset can still bring two together. */
    @Test
    void afterTheEveningThereIsStillTimeToAsk() throws Exception {
        colony(3);
        comes(4, 2, 7);
        founding();
        at(12000);
        assertEquals("choose", page().state());
        works(4, "farmer", 8);
        works(1, "farmer", 30);
        helped(stage.player, 4, 1);
        assertEquals("done", page().state());
        assertEquals(10, stage.bonds.rapport(who(4), who(1)));
        assertEquals(List.of(2, 2), List.of(liking(stage.player, 4), liking(stage.player, 1)));
        assertEquals(List.of("founding.pupil"), stage.honors.titles(who(4)));
        assertEquals(List.of("founding.mentor"), stage.honors.titles(who(1)));
        assertEquals(0.15, learning(4), 1e-9);
        assertEquals(java.util.Set.of("founding.year", "founding.craft"),
                past().stream().map(MayorBook.Past::event).collect(java.util.stream.Collectors.toSet()), "the book has both");
    }

    @Test
    void theTwoWaveToEachOtherWhenTheMenuIsClosed() throws Exception {
        colony(3);
        comes(4, 2, 7);
        founding();
        stands(1, 0);
        stands(4, 5);
        boolean[] open = {true};
        stage.celebrations.busy(player -> open[0]);
        helped(stage.player, 4, 1);
        stage.runTicks(40);
        assertEquals(List.of("waits 4 by 1"), stage.sights, "they don't walk off meanwhile");
        open[0] = false;
        stage.runTicks(400);
        assertEquals(List.of("waits 4 by 1", "waits 1 by 4", "greets 4", "greets 1"), stage.sights);
        assertTrue(stage.spoken.stream().anyMatch(key -> key.startsWith("hearthvalley.line.holiday.founding.thanks.")), stage.spoken.toString());
    }

    @Test
    void apartOnlySparksShow() throws Exception {
        colony(3);
        comes(4, 2, 7);
        founding();
        stands(1, 0);
        stands(4, 60);
        helped(stage.player, 4, 1);
        stage.runTicks(400);
        assertEquals(List.of("sparks 4", "sparks 1"), stage.sights);
        assertFalse(stage.spoken.stream().anyMatch(key -> key.contains("founding.thanks")), "nobody hears them");
    }

    @Test
    void theBellNamesWhomToHelp() throws Exception {
        colony(3);
        comes(4, 2, 7);
        stage.calendar.set(stage.colony, 3, 24);
        stage.chat.clear();
        stage.calendar.next(stage.colony);
        assertEquals(List.of(words("holiday.founding.chat.choose.1", "Colonist 4")), stage.chat);
    }

    @Test
    void takingPartIsToldOnce() throws Exception {
        colony(3);
        comes(4, 0, 20);
        founding();
        page();
        int helper = Integer.parseInt(helpers(4).getFirst().split(":")[1]);
        say(4, helpers(4).getFirst());
        assertEquals(List.of(), stage.deeds, "the newcomer has only been asked");
        say(helper, options(helper).stream().filter(option -> !option.startsWith("founding.help")).findFirst().orElseThrow());
        assertEquals(List.of("founding 0 " + stage.player.getUUID()), stage.deeds);
    }
}
