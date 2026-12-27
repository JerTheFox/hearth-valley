package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.mojang.authlib.GameProfile;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.CalendarData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/** The Summer Fair: the village nominates three colonists and a mayor names one of them. */
class FairDayScenariosTest {
    private Stage stage;

    private void village(int people) throws Exception {
        stage = new Stage(IntStream.rangeClosed(1, people).mapToObj(i -> "Colonist " + i).toArray(String[]::new));
    }

    private void fair() {
        stage.calendar.set(stage.colony, 1, 1);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private ICitizenData who(int id) {
        return stage.citizens.stream().filter(citizen -> citizen.getId() == id).findFirst().orElseThrow();
    }

    private MayorBook.Calendar page() {
        return stage.calendarPages.page(stage.colony, stage.player.getUUID());
    }

    /** Who is on the page and what for, as {@code 3 master}. */
    private List<String> shown() {
        return page().festivity().people().stream()
                .map(one -> one.citizenId() + " " + one.note().substring(one.note().lastIndexOf('.') + 1)).toList();
    }

    private String choose(ServerPlayer player, int id) {
        String option = stage.talk.options(who(id), player.getUUID()).stream().filter(one -> one.startsWith("fair.best:")).findFirst().orElse("fair.best:15");
        return stage.talk.answer(player, who(id), option).occasion();
    }

    private String choose(int id) {
        return choose(stage.player, id);
    }

    /** The colonist works at this in a hut whose main skill is this one, at this level, with this much toward the next. */
    private void master(ICitizenData citizen, String job, com.minecolonies.api.entity.citizen.Skill skill, int level, double experience) {
        stage.job(citizen, job);
        var module = Mockito.mock(com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule.class);
        Mockito.when(module.getPrimarySkill()).thenReturn(skill);
        var work = citizen.getJob();
        Mockito.doReturn(module).when(work).getWorkModule();
        Mockito.when(citizen.getCitizenSkillHandler().getLevel(any())).thenAnswer(call -> call.getArgument(0) == skill ? level : 90);
        Mockito.when(citizen.getCitizenSkillHandler().getTotalXP()).thenReturn(experience);
    }

    /** Someone at work with their main skill at this level. */
    private void works(int id, String job, int level) {
        master(who(id), job, com.minecolonies.api.entity.citizen.Skill.Strength, level, 0);
    }

    @Test
    void aMasterOneLongWithoutPraiseAndANewcomer() throws Exception {
        village(5);
        works(1, "farmer", 40);
        works(2, "blacksmith", 20);
        works(3, "baker", 10);
        works(4, "farmer", 39);
        for (int day = 0; day < 16; day++) {
            stage.nextDay();
        }
        for (int praised : new int[] {1, 3, 4}) {
            stage.occasions.thanked(who(praised), stage.player.getUUID());
        }
        stage.newcomer(6, "Rowan Ellis");
        works(6, "fisherman", 1);
        stage.nextDay();
        fair();
        assertEquals(List.of("1 master", "2 overlooked", "6 newcomer"), shown());
        assertEquals("choose", page().festivity().state());
    }

    @Test
    void theOthersStandInWhereThereIsNobodyOfAKind() throws Exception {
        village(5);
        works(1, "farmer", 40);
        works(2, "farmer", 30);
        works(3, "baker", 10);
        fair();
        assertEquals(List.of("1 master", "3 craft", "5 helper"), shown(), "another trade, then one without any, before a second farmer");
    }

    @Test
    void aVillageOfFarmersNominatesThree() throws Exception {
        village(4);
        IntStream.rangeClosed(1, 4).forEach(id -> works(id, "farmer", id));
        fair();
        assertEquals(3, shown().size());
        assertTrue(shown().contains("4 master"));
    }

    @Test
    void theOneNamedIsPraisedAndTheOthersCongratulate() throws Exception {
        village(3);
        works(1, "farmer", 40);
        works(2, "blacksmith", 30);
        works(3, "baker", 10);
        fair();
        UUID mayor = stage.player.getUUID();
        // Praised yesterday already: the fair doesn't wait.
        stage.friendship.thanked(who(2), mayor);
        int before = stage.friendship.rapport(who(2), mayor);
        assertEquals("work", stage.talk.answer(stage.player, who(2), "work").occasion(), "as on any day");
        before += 2;
        assertEquals("praise.fair", choose(2));
        assertEquals(before + 2, stage.friendship.rapport(who(2), mayor));
        assertEquals(7, stage.friendship.thanksIn(who(2), mayor));
        assertEquals(10, stage.bonds.rapport(who(1), who(2)));
        assertEquals(10, stage.bonds.rapport(who(3), who(2)));
        assertEquals(0, stage.bonds.rapport(who(1), who(3)));
        assertEquals("done", page().festivity().state());
        assertEquals("Colonist 2", page().festivity().people().getFirst().name());
        MayorBook.Past past = page().past().getFirst();
        assertEquals("fair.won", past.event());
        assertEquals(List.of("Colonist 2", "com.minecolonies.job.blacksmith", "hearthvalley.holiday.fair.kind.craft",
                stage.player.getGameProfile().getName()), past.names().subList(0, 4));
        assertEquals("", choose(1), "one for the colony");
        assertEquals(10, stage.bonds.rapport(who(1), who(2)));
        stage.calendar.next(stage.colony);
        assertFalse(kinds().contains("holiday.fair.master"), "the village has its winner");
    }

    private List<String> kinds() {
        return stage.feed.recent(Stage.COLONY, 3).stream().map(entry -> entry.kind()).toList();
    }

    @Test
    void ifNobodyChoosesTheVillageNamesItsMaster() throws Exception {
        village(3);
        works(1, "farmer", 5);
        works(2, "blacksmith", 40);
        fair();
        assertFalse(kinds().contains("holiday.fair.master"), "not before the day is over");
        stage.calendar.next(stage.colony);
        assertTrue(stage.feed.recent(Stage.COLONY, 1).stream().anyMatch(entry -> entry.kind().equals("holiday.fair.master")
                && entry.citizens().contains(2)));
        assertTrue(stage.talk.options(who(2), stage.player.getUUID()).contains("praise:fair"));
        assertEquals("fair.master", page().past().getFirst().event());
        stage.calendar.next(stage.colony);
        assertEquals(1, page().past().size(), "once");
    }

    @Test
    void lastYearsWinnerSitsAYearOut() throws Exception {
        village(5);
        IntStream.rangeClosed(1, 4).forEach(id -> works(id, List.of("farmer", "baker", "blacksmith", "fisherman").get(id - 1), 50 - id));
        fair();
        choose(1);
        IntStream.range(0, 96).forEach(day -> stage.calendar.next(stage.colony));
        assertTrue(shown().contains("2 master"), shown().toString());
        assertTrue(shown().stream().noneMatch(one -> one.startsWith("1 ")), shown().toString());
    }

    @Test
    void lastYearsWinnerIsBackWhereThereAreOnlyThree() throws Exception {
        village(3);
        IntStream.rangeClosed(1, 3).forEach(id -> works(id, "farmer", id));
        fair();
        choose(3);
        IntStream.range(0, 96).forEach(day -> stage.calendar.next(stage.colony));
        assertEquals(3, shown().size());
    }

    @Test
    void theThreeStayTheSameAllDayAndTwoAreLeftWhenOneDies() throws Exception {
        village(6);
        IntStream.rangeClosed(1, 6).forEach(id -> works(id, "farmer", id));
        fair();
        List<String> morning = shown();
        works(1, "farmer", 90);
        CalendarData saved = CalendarData.factory().deserializer().apply(stage.calendarData.save(new CompoundTag(), null), null);
        stage.calendar.attach(saved);
        assertEquals(morning, shown());
        ICitizenData master = who(6);
        stage.afterlife.died(master, stage.now());
        stage.citizens.remove(master);
        assertEquals(morning.stream().filter(one -> !one.startsWith("6 ")).toList(), shown());
        choose(Integer.parseInt(shown().getFirst().split(" ")[0]));
        stage.calendar.attach(CalendarData.factory().deserializer().apply(saved.save(new CompoundTag(), null), null));
        assertEquals("done", page().festivity().state());
    }

    @Test
    void anyNumberOfPeople() throws Exception {
        village(0);
        fair();
        assertEquals("nobody", page().festivity().state());
        tearDown();
        village(1);
        fair();
        assertEquals(List.of("1 helper"), shown());
        assertEquals("praise.fair", choose(1));
        assertEquals("fair.alone", page().past().getFirst().event());
        tearDown();
        village(2);
        fair();
        assertEquals(2, shown().size());
        tearDown();
        village(100);
        IntStream.rangeClosed(1, 90).forEach(id -> works(id, "farmer", id));
        IntStream.rangeClosed(1, 97).forEach(stage.faraway::add);
        fair();
        assertEquals(List.of("100 helper", "99 helper", "98 helper"), shown(), "those at hand");
    }

    @Test
    void childrenTheIllAndStrangersToTheColonyHaveNoPart() throws Exception {
        village(4);
        IntStream.rangeClosed(1, 4).forEach(id -> works(id, "farmer", id));
        when(who(4).isChild()).thenReturn(true);
        when(who(3).getCitizenDiseaseHandler().isSick()).thenReturn(true);
        fair();
        assertEquals(List.of("2 master", "1 craft"), shown());
        assertEquals("", choose(4));
        stage.rank(IPermissions.FRIEND_RANK_ID);
        assertEquals("guest", page().festivity().state());
        assertEquals("", choose(2));
    }

    @Test
    void switchedOffOnTheDayTheVillageNamesNobody() throws Exception {
        village(3);
        works(1, "farmer", 5);
        fair();
        stage.calendar.festive(() -> false);
        stage.calendar.next(stage.colony);
        assertFalse(kinds().contains("holiday.fair.master"));
    }

    @Test
    void withHolidaysOffThereIsNoFair() throws Exception {
        village(3);
        works(1, "farmer", 5);
        stage.calendar.festive(() -> false);
        fair();
        assertNull(page().festivity());
        assertEquals("", choose(1));
        stage.calendar.next(stage.colony);
        assertFalse(kinds().contains("holiday.fair.master"));
    }

    @Test
    void takingPartIsToldOnce() throws Exception {
        village(3);
        works(1, "farmer", 40);
        fair();
        assertEquals(List.of(), stage.deeds);
        choose(1);
        choose(1);
        assertEquals(List.of("fair 1 " + stage.player.getUUID()), stage.deeds);
    }
}
