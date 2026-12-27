package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.core.colony.buildings.modules.WorkerBuildingModule;
import me.bytefox.hearthvalley.api.event.BouquetGiven;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.ColonistComforted;
import me.bytefox.hearthvalley.api.event.ColonyDeleted;
import me.bytefox.hearthvalley.api.event.ColonyMoodChanged;
import me.bytefox.hearthvalley.api.event.FeedEntryAdded;
import me.bytefox.hearthvalley.api.event.LetterWritten;
import me.bytefox.hearthvalley.api.event.TitleReceived;
import me.bytefox.hearthvalley.calendar.Evenings;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.mood.ColonyWatch;
import me.bytefox.hearthvalley.mood.Mood;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;

/** What other mods hear of the people of a colony: each thing once, with what is true of it, and nothing of what didn't happen. */
class ApiEventsScenariosTest {
    private Stage stage;
    private UUID alex;
    private final List<Object> heard = new ArrayList<>();

    private void colony(int people) throws Exception {
        stage = new Stage(IntStream.rangeClosed(1, people).mapToObj(i -> "Colonist " + i).toArray(String[]::new));
        alex = stage.player.getUUID();
        IntStream.rangeClosed(1, people).forEach(id -> stage.job(who(id), "farmer"));
    }

    private void listen(Class<?>... types) {
        for (Class<?> type : types) {
            stage.events.on(type, heard::add);
        }
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private ICitizenData who(int id) {
        return stage.citizens.stream().filter(citizen -> citizen.getId() == id).findFirst().orElseThrow();
    }

    private String say(int id, String option) {
        return stage.talk.answer(stage.player, who(id), option).occasion();
    }

    private String sayFirst(int id, String prefix) {
        return stage.talk.options(who(id), alex).stream().filter(one -> one.startsWith(prefix)).findFirst().map(option -> say(id, option)).orElse("");
    }

    // Titles

    @Test
    void theFairsWinnerReceivesATitleFromTheMayorWhoChose() throws Exception {
        colony(3);
        listen(TitleReceived.class);
        stage.events.on(TitleReceived.class, received -> assertEquals(List.of("fair"), stage.honors.titles(received.citizen()), "they have it by then"));
        stage.calendar.set(stage.colony, 1, 1);
        assertEquals(List.of(), heard, "nobody is chosen yet");
        assertEquals("praise.fair", sayFirst(2, "fair.best:"));
        assertEquals(List.of(new TitleReceived(who(2), "fair", alex)), heard);
        assertEquals("", say(3, "fair.best:15"), "there is one a year");
        stage.calendar.next(stage.colony);
        assertEquals(1, heard.size(), "a refusal and the next morning bring no other");
        assertEquals(List.of(), stage.warnings);
    }

    @Test
    void theVillagesOwnChoiceHasNoMayor() throws Exception {
        colony(3);
        listen(TitleReceived.class);
        stage.calendar.set(stage.colony, 1, 1);
        stage.calendar.next(stage.colony);
        assertEquals(1, heard.size());
        TitleReceived received = (TitleReceived) heard.getFirst();
        assertEquals("fair", received.title());
        assertEquals(null, received.player());
        assertEquals(List.of("fair"), stage.honors.titles(received.citizen()));
        stage.calendar.next(stage.colony);
        assertEquals(1, heard.size());
    }

    @Test
    void theChampionReceivesATitleOnceInTheEvening() throws Exception {
        colony(2);
        long[] time = {1000};
        Evenings evenings = new Evenings(stage.calendar, stage.events, colony -> time[0], colony -> false);
        IBuilding tower = mock(IBuilding.class);
        when(tower.getBuildingLevel()).thenReturn(1);
        stage.job(who(1), "knight");
        when(who(1).getWorkBuilding()).thenReturn(tower);
        listen(TitleReceived.class);
        stage.calendar.set(stage.colony, 1, 20);
        evenings.check(List.of(stage.colony));
        assertEquals("holiday.tournament.ribbon", say(1, "ribbon.give"));
        assertEquals(List.of(), heard, "a ribbon isn't a title");
        time[0] = 12000;
        evenings.check(List.of(stage.colony));
        evenings.check(List.of(stage.colony));
        assertEquals(List.of(new TitleReceived(who(1), "tournament", null)), heard);
    }

    @Test
    void aPupilAndTheirMasterReceiveOneEach() throws Exception {
        colony(4);
        stage.citizens.forEach(stage.loneliness::since);
        stage.calendar.next(stage.colony);
        stage.passDays(1);
        for (int id = 1; id <= 4; id++) {
            stage.job(who(id), "baker");
        }
        ICitizenData pupil = stage.newcomer(5, "Colonist 5");
        for (int id : new int[] {1, 5}) {
            stage.job(who(id), "miner");
            WorkerBuildingModule module = mock(WorkerBuildingModule.class);
            when(module.getPrimarySkill()).thenReturn(Skill.Strength);
            when(who(id).getJob().getWorkModule()).thenReturn(module);
            int level = id == 1 ? 40 : 5;
            when(who(id).getCitizenSkillHandler().getLevel(ArgumentMatchers.any())).thenReturn(level);
        }
        stage.calendar.set(stage.colony, 3, 20);
        listen(TitleReceived.class);
        stage.calendar.set(stage.colony, 3, 24);
        stage.calendar.next(stage.colony);
        String help = stage.talk.options(pupil, alex).stream().filter(one -> one.startsWith("founding.help")).findFirst().orElseThrow();
        String master = stage.talk.choices(pupil, alex, help).stream().filter(one -> one.contains(":craft")).findFirst().orElseThrow();
        assertEquals("holiday.founding.hope.craft", say(5, master));
        assertEquals(List.of(), heard, "the master hasn't agreed");
        assertTrue(sayFirst(1, "founding.").startsWith("holiday.founding.agree"));
        assertEquals(List.of(new TitleReceived(pupil, "founding.pupil", alex), new TitleReceived(who(1), "founding.mentor", alex)), heard);
    }

    @Test
    void whoeverIsBroughtBackKeepsTheirTitleAndReceivesNoOther() throws Exception {
        colony(3);
        stage.calendar.set(stage.colony, 1, 1);
        sayFirst(2, "fair.best:");
        listen(TitleReceived.class);
        ICitizenData back = stage.newcomer(9, "Colonist 2");
        stage.events.post(new CitizenCameBack(Citizens.key(who(2)), Citizens.key(back), back));
        assertEquals(List.of(), heard);
    }

    // The bouquet

    @Test
    void aBouquetIsGivenOnceItIsBrought() throws Exception {
        colony(3);
        stage.bonds.nudge(who(1), who(2), -40);
        listen(BouquetGiven.class);
        stage.calendar.set(stage.colony, 0, 6);
        assertEquals("holiday.flowers.send.quarrel", say(1, "bouquet.for:2:quarrel:Colonist 2"));
        assertEquals(List.of(), heard, "it is only on its way");
        assertEquals("", say(3, "bouquet.give:Colonist 1"), "it isn't for them");
        assertEquals(List.of(), heard);
        assertEquals("holiday.flowers.receive.quarrel", say(2, "bouquet.give:Colonist 1"));
        assertEquals("", say(2, "bouquet.give:Colonist 1"), "once");
        assertEquals(List.of(new BouquetGiven(who(1), who(2), alex, "peace")), heard);
    }

    @Test
    void twoWhoHardlyKnewEachOtherHaveMet() throws Exception {
        colony(3);
        listen(BouquetGiven.class);
        stage.calendar.set(stage.colony, 0, 6);
        say(1, "bouquet.for:2:stranger:Colonist 2");
        say(2, "bouquet.give:Colonist 1");
        assertEquals(List.of(new BouquetGiven(who(1), who(2), alex, "met")), heard);
    }

    // Comfort

    @Test
    void aMournerIsComfortedOnceADay() throws Exception {
        colony(3);
        listen(ColonistComforted.class);
        assertEquals("", say(1, "comfort"), "they mourn nobody");
        stage.grief.mourn(who(1), who(3), 1);
        assertEquals("comfort", say(1, "comfort"));
        assertEquals("", say(1, "comfort"), "the last day of their grief went with it");
        assertEquals(List.of(new ColonistComforted(who(1), alex, "Colonist 3")), heard);
        heard.clear();
        stage.grief.mourn(who(2), who(3), 5);
        assertEquals("comfort", say(2, "comfort"));
        assertEquals("comfort.again", say(2, "comfort"));
        assertEquals(List.of(new ColonistComforted(who(2), alex, "Colonist 3")), heard);
        stage.nextDay();
        assertEquals("comfort", say(2, "comfort"));
        assertEquals(2, heard.size(), "and again the next day");
    }

    // The mood

    private ColonyWatch watch() {
        when(stage.colony.getRaiderManager().isRaided()).thenReturn(false);
        when(stage.colony.getOverallHappiness()).thenReturn(7.0);
        when(stage.colony.getEventDescriptionManager().getEventDescriptions()).thenReturn(List.of());
        ColonyWatch watch = new ColonyWatch(stage.moods, stage::now, stage.grief::mourners, stage.feed);
        watch.check(stage.colony);
        return watch;
    }

    @Test
    void theMoodIsToldWhenAnotherOneLeads() throws Exception {
        colony(3);
        listen(ColonyMoodChanged.class);
        ColonyWatch watch = watch();
        assertEquals(List.of(), heard, "a calm colony is no news");
        when(stage.colony.getRaiderManager().isRaided()).thenReturn(true);
        for (int look = 0; look < 5; look++) {
            watch.check(stage.colony);
            stage.skipTime(ColonyWatch.CHECK_TICKS);
        }
        assertEquals(List.of(new ColonyMoodChanged(stage.colony, Mood.CALM, Mood.PANIC, "raid")), heard, "once, however long the raid");
        when(stage.colony.getRaiderManager().isRaided()).thenReturn(false);
        watch.check(stage.colony);
        assertEquals(new ColonyMoodChanged(stage.colony, Mood.PANIC, Mood.RELIEF, "raid_over"), heard.getLast());
        stage.skipTime(24000 * 20);
        watch.check(stage.colony);
        watch.check(stage.colony);
        assertEquals(new ColonyMoodChanged(stage.colony, Mood.RELIEF, Mood.CALM, ""), heard.getLast(), "and when it has faded");
        assertEquals(3, heard.size());
    }

    @Test
    void anOccasionTooSmallForAMoodIsntToldNorOneOfTheSame() throws Exception {
        colony(3);
        listen(ColonyMoodChanged.class);
        ColonyWatch watch = watch();
        stage.moods.raise(stage.colony, "newcomer", List.of("Colonist 9"), java.util.Set.of());
        watch.check(stage.colony);
        assertEquals(Mood.CALM, stage.moods.leading(stage.colony).mood());
        assertEquals(List.of(), heard);
        stage.moods.raise(stage.colony, "death", List.of("Old Tom"), java.util.Set.of(1, 2, 3));
        watch.check(stage.colony);
        stage.moods.raise(stage.colony, "death", List.of("Old Ann"), java.util.Set.of(1, 2, 3));
        watch.check(stage.colony);
        assertEquals(List.of(new ColonyMoodChanged(stage.colony, Mood.CALM, Mood.GRIEF, "death")), heard);
    }

    @Test
    void eachColonyHasAMoodOfItsOwnAndANewOneStartsCalm() throws Exception {
        colony(3);
        IColony nether = stage.another(Stage.COLONY_ID, Level.NETHER, new ArrayList<>(), "Kim Lee");
        listen(ColonyMoodChanged.class);
        stage.moods.raise(nether, "death", List.of("Old Tom"), java.util.Set.of(1));
        stage.moods.look(stage.colony);
        stage.moods.look(nether);
        assertEquals(List.of(new ColonyMoodChanged(nether, Mood.CALM, Mood.GRIEF, "death")), heard);
        stage.events.post(new ColonyDeleted(ColonyKey.of(nether)));
        stage.moods.look(nether);
        assertEquals(1, heard.size(), "the next colony of that number is another one");
    }

    @Test
    void lookingAtTheMoodForOthersDoesntChangeIt() throws Exception {
        colony(3);
        stage.moods.raise(stage.colony, "raid_over", List.of(), java.util.Set.of());
        var untouched = new me.bytefox.hearthvalley.mood.ColonyMoods(() -> me.bytefox.hearthvalley.mood.MoodTable.parse(
                me.bytefox.hearthvalley.content.ContentLibrary.bundled(me.bytefox.hearthvalley.mood.MoodTable.FILE)), stage::now, stage.events);
        untouched.raise(stage.colony, "raid_over", List.of(), java.util.Set.of());
        for (int hour = 0; hour < 24 * 10; hour++) {
            stage.moods.look(stage.colony);
            stage.skipTime(1000);
            if (hour % 7 == 0) {
                assertEquals(untouched.leading(stage.colony), stage.moods.leading(stage.colony), "hour " + hour);
            }
        }
    }

    // Colonies of one number

    @Test
    void newsAndLettersSayWhichOfTwoColoniesOfOneNumberTheyAreFrom() throws Exception {
        colony(2);
        List<ICitizenData> netherPeople = new ArrayList<>();
        IColony nether = stage.another(Stage.COLONY_ID, Level.NETHER, netherPeople, "Kim Lee");
        // Nobody is born on the calendar's first day: a birthday would be news too.
        stage.dice(0.5);
        stage.calendar.next(stage.colony);
        stage.calendar.next(nether);
        listen(FeedEntryAdded.class, LetterWritten.class);
        stage.friendship.change(netherPeople.getFirst(), alex, 25);
        stage.letters.writeNow(netherPeople.getFirst(), alex, "none");
        stage.friendship.change(who(1), alex, 25);
        stage.letters.writeNow(who(1), alex, "none");
        ColonyKey there = new ColonyKey(Stage.COLONY_ID, Level.NETHER);
        assertEquals(List.of(there, there, Stage.COLONY, Stage.COLONY), heard.stream()
                .map(one -> one instanceof LetterWritten letter ? letter.colony() : ((FeedEntryAdded) one).entry().colony()).toList());
        assertEquals(List.of(there), stage.feed.recent(there, 1).stream().map(entry -> entry.colony()).toList());
        // Milestones of one day become one entry, and the world's file brings each back to its own colony.
        stage.friendship.change(who(2), alex, 25);
        var saved = me.bytefox.hearthvalley.feed.FeedData.factory().deserializer()
                .apply(stage.feedData.save(new net.minecraft.nbt.CompoundTag(), null), null);
        stage.feed.attach(saved);
        assertEquals(List.of(there), stage.feed.recent(there, 1).stream().map(entry -> entry.colony()).toList());
        assertEquals(List.of("milestone.friend.many"), stage.feed.recent(Stage.COLONY, 1).stream().map(entry -> entry.kind()).toList());
        assertEquals(List.of(Stage.COLONY), stage.feed.recent(Stage.COLONY, 1).stream().map(entry -> entry.colony()).toList());
    }
}
