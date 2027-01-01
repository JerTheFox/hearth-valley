package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.colonyEvents.IColonyEvent;
import com.minecolonies.api.colony.colonyEvents.IColonyRaidEvent;
import com.minecolonies.api.colony.colonyEvents.descriptions.ICitizenEventDescription;
import com.minecolonies.api.colony.colonyEvents.descriptions.IColonyEventDescription;
import com.minecolonies.api.entity.mobs.AbstractEntityMinecoloniesRaider;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenAddedModEvent.CitizenAddedSource;
import com.minecolonies.api.util.Tuple;
import me.bytefox.hearthvalley.api.event.BouquetGiven;
import me.bytefox.hearthvalley.api.event.ColonistBondTurned;
import me.bytefox.hearthvalley.api.event.ColonistCared;
import me.bytefox.hearthvalley.api.event.ColonistGrewUp;
import me.bytefox.hearthvalley.api.event.ColonyDeleted;
import me.bytefox.hearthvalley.api.event.FriendshipLevelReached;
import me.bytefox.hearthvalley.api.event.RequestHandedIn;
import me.bytefox.hearthvalley.api.event.TitleReceived;
import me.bytefox.hearthvalley.chronicle.ChronicleData;
import me.bytefox.hearthvalley.chronicle.Entry;
import me.bytefox.hearthvalley.chronicle.Kind;
import me.bytefox.hearthvalley.chronicle.Person;
import me.bytefox.hearthvalley.chronicle.Raids;
import me.bytefox.hearthvalley.chronicle.VillageChronicle.Numbers;
import me.bytefox.hearthvalley.chronicle.VillageChronicle.Past;
import me.bytefox.hearthvalley.chronicle.VillageChronicle.Season;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.monster.Zombie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** What happens in a village is written down once, by its calendar, and stays with those it happened to. */
class ChronicleScenariosTest {
    private Stage stage;
    private UUID alex;
    /** What the server has in memory, and saves. */
    private ChronicleData data = new ChronicleData();
    private final List<IColonyEventDescription> log = new ArrayList<>();

    @AfterEach
    void tearDown() {
        assertEquals(List.of(), stage.warnings);
        stage.close();
    }

    /** Founded just now: its settlers come one by one. */
    private void founded(int settlers) throws Exception {
        open(0);
        stage.chronicle.founded(stage.colony);
        stage.calendar.next(stage.colony);
        for (int id = 1; id <= settlers; id++) {
            comes(id, "Colonist " + id, CitizenAddedSource.INITIAL);
        }
    }

    /** A village from before the chronicle. */
    private void old(int people) throws Exception {
        open(people);
        stage.calendar.next(stage.colony);
        stage.chronicle.look(stage.colony);
    }

    private void open(int people) throws Exception {
        stage = new Stage(IntStream.rangeClosed(1, people).mapToObj(i -> "Colonist " + i).toArray(String[]::new));
        alex = stage.player.getUUID();
        stage.chronicle.attach(data);
        stage.raid(false);
        when(stage.colony.getOverallHappiness()).thenReturn(7.0);
        when(stage.colony.getEventDescriptionManager().getEventDescriptions()).thenAnswer(invocation -> List.copyOf(log));
        stage.parts.talks.watch.check(stage.colony);
    }

    private ICitizenData who(int id) {
        return stage.citizens.stream().filter(one -> one.getId() == id).findFirst().orElseThrow();
    }

    private ICitizenData comes(int id, String name, CitizenAddedSource source) {
        return stage.arrives(id, name, source);
    }

    /** MineColonies says so in its log and nowhere else. */
    private ICitizenData born(int id, String name, ICitizenData... parents) {
        ICitizenData child = stage.newcomer(id, name);
        when(child.isChild()).thenReturn(true);
        if (parents.length == 2) {
            Tuple<String, String> names = new Tuple<>(parents[0].getName(), parents[1].getName());
            when(child.getParents()).thenReturn(names);
            Arrays.stream(parents).forEach(parent -> when(parent.getChildren()).thenReturn(List.of(id)));
        }
        ICitizenEventDescription entry = mock(ICitizenEventDescription.class);
        when(entry.getEventTypeId()).thenReturn(ResourceLocation.fromNamespaceAndPath("minecolonies", "citizen_born"));
        when(entry.getCitizenName()).thenReturn(name);
        when(entry.getEventPos()).thenReturn(new BlockPos(id, 64, 0));
        log.add(entry);
        stage.parts.talks.watch.check(stage.colony);
        stage.parts.talks.watch.check(stage.colony);
        return child;
    }

    private void dies(int id) {
        falls(id, OptionalInt.empty());
    }

    private void falls(int id, OptionalInt raid) {
        ICitizenData dead = who(id);
        // The game tells of the blow, then the mod of the death; both see them gone from the colony.
        stage.citizens.remove(dead);
        stage.chronicle.struck(dead, raid);
        stage.afterlife.died(dead, stage.now());
        stage.sweep();
        stage.chronicle.look(stage.colony);
    }

    /** The server stops and starts: only what was saved is left. */
    private void restart() {
        stage.chronicle.look(stage.colony);
        data = ChronicleData.factory().deserializer().apply(data.save(new CompoundTag(), RegistryAccess.EMPTY), RegistryAccess.EMPTY);
        stage.chronicle.attach(data);
        stage.parts.talks.watch.clear();
        stage.parts.talks.watch.remember(stage.colony);
        stage.chronicle.look(stage.colony);
    }

    /** The mod is taken out, or an older one put in: what happens then it doesn't see. */
    private void away(Runnable meanwhile) {
        stage.chronicle.look(stage.colony);
        CompoundTag file = data.save(new CompoundTag(), RegistryAccess.EMPTY);
        meanwhile.run();
        data = ChronicleData.factory().deserializer().apply(file, RegistryAccess.EMPTY);
        stage.chronicle.attach(data);
    }

    /** Whoever this is was the first there, and so the chronicler. */
    private void writes(int id) {
        List<ICitizenData> later = stage.citizens.stream().filter(one -> one.getId() < id).toList();
        stage.citizens.removeAll(later);
        data = new ChronicleData();
        stage.chronicle.attach(data);
        stage.chronicle.look(stage.colony);
        stage.citizens.addAll(0, later);
        stage.chronicle.look(stage.colony);
    }

    private void days(int days) {
        IntStream.range(0, days).forEach(day -> stage.calendar.next(stage.colony));
    }

    /** Without the introduction, see {@link OldVillageScenariosTest}. */
    private Season season(int season) {
        Season all = stage.chronicle.season(Stage.COLONY, 1, season);
        return new Season(all.year(), all.season(), all.numbers(), all.entries().stream().filter(entry -> entry.kind() != Kind.OLD_VILLAGE).toList(),
                all.left(), all.ends(), all.last(), all.lived(), all.whole());
    }

    private String told(Entry entry) {
        return (entry.day() + " " + entry.kind().id() + (entry.number() == 0 ? "" : " " + entry.number()) + " " + entry.people().stream()
                .map(number -> stage.chronicle.person(Stage.COLONY, number).orElseThrow().name()).collect(Collectors.joining(", "))).strip();
    }

    private List<String> village(int season) {
        return season(season).entries().stream().map(this::told).toList();
    }

    private List<String> past(int number) {
        return stage.chronicle.past(Stage.COLONY, number, alex).stream().map(Past::entry).map(this::told).toList();
    }

    private List<String> past(ICitizenData citizen) {
        return past(stage.chronicle.person(citizen).number());
    }

    @Test
    void aNewVillageBeginsWithItsFirstSettlers() throws Exception {
        founded(4);
        stage.chronicle.founded(stage.colony);
        stage.chronicle.arrived(who(1), CitizenAddedSource.INITIAL);
        assertEquals(List.of("0 founded Colonist 1, Colonist 2, Colonist 3, Colonist 4"), village(0));
        assertEquals(List.of("0 founded Colonist 1, Colonist 2, Colonist 3, Colonist 4", "0 arrived Colonist 1"), past(who(1)));
        assertEquals(new Numbers(4, 0, 0, 0, 0), season(0).numbers());
        assertTrue(season(0).whole());
    }

    /** MineColonies sends a settler in the place of a dead one the same way. */
    @Test
    void whoeverComesInThePlaceOfADeadSettlerDidntFoundIt() throws Exception {
        founded(2);
        dies(2);
        comes(9, "Rowan Hale", CitizenAddedSource.INITIAL);
        assertEquals("0 founded Colonist 1, Colonist 2", village(0).getFirst());
        assertEquals(List.of("0 arrived Rowan Hale"), past(who(9)));
    }

    @Test
    void anOldVillageDoesntClaimWhatNobodySaw() throws Exception {
        open(30);
        days(30);
        data = new ChronicleData();
        stage.chronicle.attach(data);
        stage.chronicle.look(stage.colony);
        assertEquals(List.of(), village(0));
        assertEquals(List.of(), village(1), "it had 25 before");
        born(40, "Little Kim");
        assertEquals(List.of("29 born Little Kim"), past(who(40)), "not the first one there");
        assertFalse(season(0).whole());
        assertFalse(season(1).whole());
        assertTrue(season(2).whole());
    }

    @ParameterizedTest
    @EnumSource(value = CitizenAddedSource.class, names = {"HIRED", "COMMANDS"})
    void aNewcomerIsWrittenDownWithTheDay(CitizenAddedSource source) throws Exception {
        old(3);
        days(5);
        ICitizenData rowan = comes(7, "Rowan Hale", source);
        stage.chronicle.arrived(rowan, source);
        restart();
        assertEquals(List.of("5 arrived Rowan Hale"), past(rowan));
        assertEquals(List.of(), village(0), "only in their own past");
        assertEquals(1, season(0).numbers().arrived());
    }

    @Test
    void theFirstChildOfAVillageIsRememberedByAll() throws Exception {
        founded(2);
        days(3);
        ICitizenData kim = born(5, "Little Kim", who(1), who(2));
        days(1);
        ICitizenData lee = born(6, "Little Lee");
        restart();
        assertEquals("3 born_first Little Kim, Colonist 1, Colonist 2", village(0).get(1));
        assertEquals(2, village(0).size());
        assertEquals(List.of("4 born Little Lee"), past(lee));
        assertTrue(past(who(1)).contains("3 born_first Little Kim, Colonist 1, Colonist 2"), "the parents' past has it too");
        assertEquals(past(kim), past(who(5)));
        assertEquals(2, season(0).numbers().born());
        assertEquals(2, season(0).numbers().arrived(), "the born didn't come from anywhere");
    }

    @Test
    void twoChildrenOfOneNameAreTwo() throws Exception {
        old(2);
        ICitizenData one = born(5, "Little Kim");
        ICitizenData other = born(6, "Little Kim");
        assertEquals(1, past(one).size());
        assertEquals(1, past(other).size());
        assertNotEquals(stage.chronicle.person(one).number(), stage.chronicle.person(other).number());
    }

    @Test
    void growingUpIsWrittenOnceThoughTheServerStoppedInBetween() throws Exception {
        old(2);
        ICitizenData kim = born(5, "Little Kim");
        days(4);
        when(kim.isChild()).thenReturn(false);
        stage.events.post(new ColonistGrewUp(kim));
        restart();
        assertEquals(List.of("0 born Little Kim", "4 grew_up Little Kim"), past(kim));
        ICitizenData lee = born(6, "Little Lee");
        days(4);
        // Nobody told of this one: the server stopped first.
        when(lee.isChild()).thenReturn(false);
        restart();
        assertEquals(List.of("4 born Little Lee", "8 grew_up Little Lee"), past(lee));
        assertEquals(2, season(0).numbers().grownUp());
    }

    @Test
    void whoeverGetsTheNumberOfTheDeadHasAPastOfTheirOwn() throws Exception {
        founded(3);
        int two = stage.chronicle.person(who(2)).number();
        days(10);
        stage.job(who(2), "farmer");
        stage.afterlife.lostJob(who(2), "com.minecolonies.job.farmer", stage.now());
        dies(2);
        ICitizenData rowan = stage.newcomer(2, "Rowan Hale");
        assertNotEquals(two, stage.chronicle.person(rowan).number(), "before the mod has moved the data of the dead");
        stage.sweep();
        stage.chronicle.look(stage.colony);
        assertEquals(List.of(), past(rowan));
        assertNotEquals(two, stage.chronicle.person(rowan).number());
        restart();
        for (int i = 0; i < 7; i++) {
            stage.nextDay();
            stage.sweep();
        }
        List<String> kept = List.of("0 founded Colonist 1, Colonist 2, Colonist 3", "0 arrived Colonist 2", "10 died Colonist 2");
        assertEquals(kept, past(two), "the grave is gone, their past isn't");
        Person dead = stage.chronicle.dead(Stage.COLONY).getFirst();
        assertEquals("Colonist 2 10 com.minecolonies.job.farmer", dead.name() + " " + dead.died() + " " + dead.job());
        assertEquals(List.of(), past(rowan));
        // The newcomer dies too, of the same number.
        dies(2);
        assertEquals(kept, past(two));
        assertEquals(List.of("10 died Rowan Hale"), past(stage.chronicle.dead(Stage.COLONY).getFirst().number()));
    }

    @Test
    void whoeverIsBroughtBackAfterAStrangerTookTheirNumberIsStillThemselves() throws Exception {
        founded(3);
        int two = stage.chronicle.person(who(2)).number();
        days(2);
        dies(2);
        ICitizenData rowan = comes(2, "Rowan Hale", CitizenAddedSource.HIRED);
        stage.sweep();
        restart();
        ICitizenData back = stage.newcomer(12, "Colonist 2");
        stage.chronicle.arrived(back, CitizenAddedSource.RESURRECTED);
        stage.afterlife.resurrected(back);
        restart();
        assertEquals(two, stage.chronicle.person(back).number());
        assertEquals("2 returned Colonist 2", past(back).getLast());
        assertEquals(List.of("2 arrived Rowan Hale"), past(rowan));
    }

    /** Even one of the same name. */
    @Test
    void anArrivalUnderTheNumberOfOneWhoVanishedIsSomebodyElse() throws Exception {
        old(3);
        comes(7, "Rowan Hale", CitizenAddedSource.HIRED);
        int rowan = stage.chronicle.person(who(7)).number();
        stage.friendship.change(who(7), alex, 40);
        stage.citizens.removeIf(one -> one.getId() == 7);
        ICitizenData ash = comes(7, "Ash Reed", CitizenAddedSource.HIRED);
        assertEquals(List.of("0 arrived Ash Reed"), past(ash));
        assertEquals(0, stage.friendship.rapport(ash, alex));
        assertEquals(List.of("0 arrived Rowan Hale"), past(rowan));
    }

    @Test
    void thoseWhoFellInOneRaidAreToldOfTogether() throws Exception {
        old(7);
        writes(7);
        days(3);
        falls(1, OptionalInt.of(12));
        falls(2, OptionalInt.of(12));
        restart();
        days(1);
        falls(3, OptionalInt.of(12));
        dies(4);
        falls(5, OptionalInt.of(13));
        assertEquals(List.of("3 died_raid 12 Colonist 1, Colonist 2, Colonist 3", "4 died Colonist 4", "4 died_raid 13 Colonist 5"), village(0));
        assertEquals(5, season(0).numbers().died());
        // MineColonies counts raids anew after a backup.
        days(10);
        falls(6, OptionalInt.of(12));
        assertEquals("14 died_raid 12 Colonist 6", village(0).getLast());
    }

    /** What a closed season came to stays as it was told: who falls in the new one is the new one's, though the raid is the same. */
    @Test
    void aRaidOverTheEndOfASeasonIsToldOfInBoth() throws Exception {
        old(4);
        days(23);
        falls(4, OptionalInt.of(7));
        days(1);
        Entry end = season(0).end();
        falls(3, OptionalInt.of(7));
        restart();
        assertEquals(List.of("23 died_raid 7 Colonist 4"), village(0));
        assertEquals(List.of("24 died_raid 7 Colonist 3"), village(1));
        assertEquals(1, season(0).numbers().died());
        assertEquals(1, season(1).numbers().died());
        assertEquals(end, season(0).end());
        days(24);
        assertEquals("season.hard", season(1).end().words().occasion());
    }

    /** It begins in the evening and may last the night: by the third day it is another one by the same number. */
    @ParameterizedTest
    @CsvSource({"1, true", "2, true", "3, false", "9, false"})
    void aRaidIsOverInTwoDays(int later, boolean together) throws Exception {
        old(4);
        falls(4, OptionalInt.of(7));
        days(later);
        falls(3, OptionalInt.of(7));
        assertEquals(together ? List.of("0 died_raid 7 Colonist 4, Colonist 3")
                : List.of("0 died_raid 7 Colonist 4", later + " died_raid 7 Colonist 3"), village(0));
    }

    /** @param others whether somebody else of the raid has an entry of it already */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void whoeverFallsTwiceInOneRaidDiesTwice(boolean others) throws Exception {
        old(4);
        if (others) {
            falls(4, OptionalInt.of(7));
        }
        int two = stage.chronicle.person(who(2)).number();
        falls(2, OptionalInt.of(7));
        ICitizenData back = stage.newcomer(12, "Colonist 2");
        stage.chronicle.arrived(back, CitizenAddedSource.RESURRECTED);
        stage.afterlife.resurrected(back);
        falls(12, OptionalInt.of(7));
        restart();
        assertEquals(List.of("0 died_raid 7 " + (others ? "Colonist 4, " : "") + "Colonist 2", "0 returned Colonist 2", "0 died_raid 7 Colonist 2"), past(two));
        assertEquals(others ? 3 : 2, season(0).numbers().died());
        assertEquals(1, season(0).numbers().returned());
    }

    /** They died of something else, came back and fell in a raid somebody had fallen in before: that is a death after the return. */
    @Test
    void whoeverCameBackIntoARaidIsMournedForIt() throws Exception {
        old(4);
        int two = stage.chronicle.person(who(2)).number();
        dies(2);
        falls(4, OptionalInt.of(7));
        cameBack(stage.chronicle.dead(Stage.COLONY).stream().filter(one -> one.number() != two).findFirst().orElseThrow().number());
        ICitizenData back = stage.newcomer(12, "Colonist 2");
        stage.chronicle.arrived(back, CitizenAddedSource.RESURRECTED);
        stage.afterlife.resurrected(back);
        falls(12, OptionalInt.of(7));
        assertEquals(List.of("0 died Colonist 2", "0 returned Colonist 2", "0 died_raid 7 Colonist 2"), past(two));
        days(24);
        assertEquals("season.hard", season(0).end().words().occasion());
    }

    @Test
    void aBlowSomebodySurvivedIsNotTheNextOnesRaid() throws Exception {
        old(3);
        stage.chronicle.struck(who(1), OptionalInt.of(12));
        stage.citizens.remove(1);
        ICitizenData two = stage.citizens.get(1);
        stage.afterlife.died(two, stage.now());
        assertTrue(village(0).getFirst().startsWith("0 died "), village(0).toString());
    }

    /** Only a raider of a raid on this very colony proves it. */
    @Test
    void aRaidIsProvedByWhoStruckTheBlow() throws Exception {
        old(2);
        IColonyRaidEvent raid = mock(IColonyRaidEvent.class);
        when(stage.colony.getEventManager().getEventByID(12)).thenReturn(raid);
        when(stage.colony.getEventManager().getEventByID(13)).thenReturn(mock(IColonyEvent.class));
        when(stage.colony.getEventManager().getEventByID(14)).thenReturn(null);
        assertEquals(OptionalInt.of(12), Raids.of(who(1), by(stage.colony, 12)));
        assertEquals(OptionalInt.empty(), Raids.of(who(1), by(stage.colony, 13)), "no raid");
        assertEquals(OptionalInt.empty(), Raids.of(who(1), by(stage.colony, 14)), "over and forgotten");
        assertEquals(OptionalInt.empty(), Raids.of(who(1), by(null, 12)));
        IColony other = mock(IColony.class);
        when(other.getID()).thenReturn(77);
        when(other.getDimension()).thenReturn(net.minecraft.world.level.Level.OVERWORLD);
        assertEquals(OptionalInt.empty(), Raids.of(who(1), by(other, 12)), "on their way to the neighbors");
        DamageSource zombie = mock(DamageSource.class);
        when(zombie.getEntity()).thenReturn(mock(Zombie.class));
        assertEquals(OptionalInt.empty(), Raids.of(who(1), zombie));
        assertEquals(OptionalInt.empty(), Raids.of(who(1), mock(DamageSource.class)), "a fall");
    }

    private static DamageSource by(IColony colony, int raid) {
        AbstractEntityMinecoloniesRaider raider = mock(AbstractEntityMinecoloniesRaider.class);
        when(raider.getColony()).thenReturn(colony);
        when(raider.getEventID()).thenReturn(raid);
        DamageSource source = mock(DamageSource.class);
        when(source.getEntity()).thenReturn(raider);
        return source;
    }

    /** With a look in between, before anybody knew who they were, or without one. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void whoeverIsBroughtBackHasTheirPastAgain(boolean met) throws Exception {
        founded(3);
        int two = stage.chronicle.person(who(2)).number();
        days(2);
        dies(2);
        restart();
        days(1);
        ICitizenData back = stage.newcomer(12, "Colonist 2");
        stage.chronicle.arrived(back, CitizenAddedSource.RESURRECTED);
        if (met) {
            stage.chronicle.look(stage.colony);
            stage.chronicle.write(stage.colony, Kind.HELPED, List.of(stage.chronicle.person(back).number(), stage.chronicle.person(who(1)).number()), null, 0);
        }
        stage.afterlife.resurrected(back);
        stage.sweep();
        restart();
        assertEquals(two, stage.chronicle.person(back).number());
        List<String> theirs = new ArrayList<>(List.of("0 founded Colonist 1, Colonist 2, Colonist 3", "0 arrived Colonist 2", "2 died Colonist 2", "3 returned Colonist 2"));
        if (met) {
            theirs.add(3, "3 helped Colonist 2, Colonist 1");
        }
        assertEquals(theirs, past(back));
        assertEquals(List.of(), stage.chronicle.dead(Stage.COLONY));
        assertEquals(new Numbers(3, 0, 0, 1, 1), season(0).numbers());
        // And again.
        dies(12);
        assertEquals("3 died Colonist 2", past(two).getLast());
        assertEquals(1, stage.chronicle.dead(Stage.COLONY).size());
    }

    @Test
    void aNewNameIsStillTheSamePerson() throws Exception {
        old(2);
        days(1);
        ICitizenData rowan = comes(7, "Rowan Hale", CitizenAddedSource.HIRED);
        int number = stage.chronicle.person(rowan).number();
        when(rowan.getName()).thenReturn("Rowan the Great");
        restart();
        assertEquals(number, stage.chronicle.person(rowan).number());
        assertEquals(List.of("1 arrived Rowan the Great"), past(rowan));
        dies(7);
        assertEquals("1 died Rowan the Great", past(number).getLast());
    }

    /** A grown-up can't become a child: MineColonies gave the number of one who is gone without a death to a newborn. */
    @Test
    void aChildUnderAGrownUpsNumberIsNotThem() throws Exception {
        old(2);
        comes(7, "Rowan Hale", CitizenAddedSource.HIRED);
        stage.citizens.removeIf(one -> one.getId() == 7);
        ICitizenData kim = born(7, "Little Kim");
        assertEquals(List.of("0 born Little Kim"), past(kim));
    }

    /** Nor one of the same name: the newborn doesn't write the village's chronicle, and isn't who the mayor knew. */
    @Test
    void aChildOfAGrownUpsNameAndNumberIsNotThem() throws Exception {
        founded(3);
        ICitizenData one = who(1);
        int number = stage.chronicle.person(one).number();
        assertEquals(number, stage.chronicle.chronicler(Stage.COLONY).orElseThrow().number());
        stage.friendship.change(one, alex, 40);
        stage.citizens.remove(one);
        ICitizenData child = born(1, "Colonist 1");
        stage.chronicle.look(stage.colony);
        stage.sweep();
        assertNotEquals(number, stage.chronicle.person(child).number());
        assertEquals(List.of("0 born_first Colonist 1"), past(child));
        assertEquals("Colonist 2", stage.chronicle.chronicler(Stage.COLONY).orElseThrow().name());
        assertEquals(0, stage.friendship.rapport(child, alex));
        restart();
        assertEquals(List.of("0 born_first Colonist 1"), past(child));
        assertTrue(past(number).contains("0 arrived Colonist 1"));
    }

    /** MineColonies read a backup of the colony from before they grew up. */
    @Test
    void whoeverIsAChildAgainAfterABackupIsTheSame() throws Exception {
        old(2);
        ICitizenData kim = born(5, "Little Kim");
        int number = stage.chronicle.person(kim).number();
        days(4);
        when(kim.isChild()).thenReturn(false);
        stage.chronicle.look(stage.colony);
        stage.friendship.change(kim, alex, 40);
        when(kim.isChild()).thenReturn(true);
        restart();
        assertEquals(number, stage.chronicle.person(kim).number());
        assertEquals(40, stage.friendship.rapport(kim, alex));
        assertEquals(List.of("0 born Little Kim", "4 grew_up Little Kim"), past(kim));
    }

    /** The calendar didn't say that it was a child. */
    @Test
    void aChildWhoDiedBeforeTheChronicleComesBackAsThemselves() throws Exception {
        open(3);
        when(who(3).isChild()).thenReturn(true);
        days(2);
        ICitizenData dead = who(3);
        stage.citizens.remove(dead);
        stage.afterlife.died(dead, stage.now());
        data = new ChronicleData();
        stage.chronicle.attach(data);
        stage.chronicle.look(stage.colony);
        int number = stage.chronicle.dead(Stage.COLONY).getFirst().number();
        ICitizenData back = stage.newcomer(3, "Colonist 3");
        when(back.isChild()).thenReturn(true);
        stage.afterlife.resurrected(back);
        restart();
        assertEquals(number, stage.chronicle.person(back).number());
        assertEquals(List.of("1 died Colonist 3", "1 returned Colonist 3"), past(back));
    }

    /** MineColonies says who was hired and who was sent: whatever their name, they aren't the dead one brought back. */
    @ParameterizedTest
    @CsvSource({"HIRED, 3, false", "HIRED, 3, true", "HIRED, 12, false", "HIRED, 12, true", "INITIAL, 3, true", "COMMANDS, 3, true"})
    void aNewcomerOfADeadOnesNameBeginsTheirOwnPast(CitizenAddedSource source, int id, boolean restarted) throws Exception {
        founded(3);
        int dead = stage.chronicle.person(who(3)).number();
        days(1);
        dies(3);
        ICitizenData namesake = comes(id, "Colonist 3", source);
        if (restarted) {
            restart();
        }
        stage.sweep();
        restart();
        stage.sweep();
        assertNotEquals(dead, stage.chronicle.person(namesake).number());
        assertEquals(List.of("1 arrived Colonist 3"), past(namesake));
        assertEquals("1 died Colonist 3", past(dead).getLast());
        ICitizenData back = stage.newcomer(4, "Colonist 3");
        stage.afterlife.resurrected(back);
        restart();
        assertEquals(dead, stage.chronicle.person(back).number());
        assertEquals("1 returned Colonist 3", past(back).getLast());
        assertEquals(List.of("1 arrived Colonist 3"), past(namesake));
    }

    @Test
    void aNewbornOfADeadOnesNameBeginsTheirOwnPast() throws Exception {
        old(3);
        int dead = stage.chronicle.person(who(3)).number();
        dies(3);
        ICitizenData child = born(3, "Colonist 3");
        stage.sweep();
        restart();
        stage.sweep();
        assertNotEquals(dead, stage.chronicle.person(child).number());
        assertEquals(List.of("0 born Colonist 3"), past(child));
        assertEquals(List.of("0 died Colonist 3"), past(dead));
    }

    @Test
    void whoeverTookANumberWhileTheModWasAwayHasNoPastOfTheOneBefore() throws Exception {
        old(3);
        int one = stage.chronicle.person(who(1)).number();
        stage.chronicle.write(stage.colony, Kind.FAIR, List.of(one), null, 0);
        stage.friendship.change(who(1), alex, 40);
        stage.friendship.change(who(2), alex, 30);
        assertEquals(one, stage.chronicle.chronicler(Stage.COLONY).orElseThrow().number());
        away(() -> {
            stage.citizens.removeIf(citizen -> citizen.getId() == 1);
            stage.newcomer(1, "Rowan Hale");
        });
        ICitizenData rowan = who(1);
        stage.chronicle.look(stage.colony);
        restart();
        assertEquals(List.of(), past(rowan));
        assertEquals(List.of("0 fair Colonist 1"), past(one));
        assertEquals("Colonist 2", stage.chronicle.chronicler(Stage.COLONY).orElseThrow().name());
        assertEquals(0, stage.friendship.rapport(rowan, alex));
        assertEquals(30, stage.friendship.rapport(who(2), alex));
        // The undertaker has the one before in a grave, whoever saw them die.
        ICitizenData back = stage.resurrected(13, "Colonist 1");
        assertEquals(one, stage.chronicle.person(back).number());
        assertEquals(40, stage.friendship.rapport(back, alex));
        // From then on a new name is a new name.
        int number = stage.chronicle.person(rowan).number();
        when(rowan.getName()).thenReturn("Rowan the Great");
        stage.chronicle.look(stage.colony);
        assertEquals(number, stage.chronicle.person(rowan).number());
    }

    /** They died with the mod there, and the mod was taken out before it could put their things aside. */
    @Test
    void theDeadKeepWhatIsTheirsThoughAStrangerChangedWhileTheModWasAway() throws Exception {
        old(3);
        int two = stage.chronicle.person(who(2)).number();
        stage.friendship.change(who(2), alex, 40);
        ICitizenData dead = who(2);
        stage.citizens.remove(dead);
        stage.afterlife.died(dead, stage.now());
        ICitizenData rowan = stage.newcomer(2, "Rowan Hale");
        stage.chronicle.look(stage.colony);
        away(() -> {
            stage.citizens.remove(rowan);
            stage.newcomer(2, "Ash Reed");
        });
        stage.chronicle.look(stage.colony);
        stage.sweep();
        assertEquals(0, stage.friendship.rapport(who(2), alex));
        ICitizenData back = stage.resurrected(12, "Colonist 2");
        assertEquals(two, stage.chronicle.person(back).number());
        assertEquals(40, stage.friendship.rapport(back, alex));
    }

    @Test
    void soManyForTheFirstTimeIsToldOnce() throws Exception {
        founded(4);
        IntStream.rangeClosed(5, 24).forEach(id -> comes(id, "Colonist " + id, CitizenAddedSource.HIRED));
        assertEquals(1, village(0).size());
        days(1);
        comes(25, "Colonist 25", CitizenAddedSource.HIRED);
        assertEquals("1 people 25 Colonist 1, Colonist 2, Colonist 3, Colonist 4", village(0).getLast());
        dies(25);
        comes(26, "Colonist 26", CitizenAddedSource.HIRED);
        restart();
        assertEquals(1, village(0).stream().filter(one -> one.contains("people")).count());
        assertEquals(1, season(0).entries().stream().filter(one -> one.kind() == Kind.PEOPLE).count());
    }

    @Test
    void whatTheModMakesHappenIsWrittenOnceADay() throws Exception {
        old(6);
        ICitizenData one = who(1);
        ICitizenData two = who(2);
        for (int i = 0; i < 2; i++) {
            stage.events.post(new TitleReceived(one, "fair", alex));
            stage.events.post(new TitleReceived(two, "tournament", null));
            stage.events.post(new TitleReceived(two, "founding.pupil", alex));
            stage.events.post(new ColonistBondTurned(two, one, false));
            stage.events.post(new ColonistBondTurned(one, who(3), true));
            stage.events.post(new BouquetGiven(two, one, alex, "peace"));
            stage.events.post(new BouquetGiven(one, two, alex, "closer"));
            restart();
        }
        assertEquals(List.of("0 fair Colonist 1", "0 tournament Colonist 2", "0 reconciled Colonist 1, Colonist 2"), village(0));
        assertEquals(List.of("0 fair Colonist 1", "0 quarrel Colonist 1, Colonist 2", "0 reconciled Colonist 1, Colonist 2"), past(one));
        // They can fall out and make up again.
        days(1);
        stage.events.post(new ColonistBondTurned(one, two, false));
        stage.events.post(new BouquetGiven(one, two, alex, "peace"));
        assertEquals(5, past(one).size());
    }

    @Test
    void whatIsBetweenAMayorAndAColonistNobodyElseReads() throws Exception {
        old(3);
        ICitizenData one = who(1);
        UUID sam = new UUID(0, 9);
        for (int i = 0; i < 2; i++) {
            stage.events.post(new FriendshipLevelReached(one, alex, "friend"));
            stage.events.post(new FriendshipLevelReached(one, alex, "best"));
            stage.events.post(new ColonistCared(one, alex, "heal"));
            stage.events.post(new ColonistCared(one, alex, ColonistCared.DEFEND));
            stage.events.post(new RequestHandedIn(one, UUID.randomUUID(), "hunt", "easy", alex));
            stage.events.post(new RequestHandedIn(one, UUID.randomUUID(), "reconcile", "hard", alex));
            stage.events.post(new RequestHandedIn(one, UUID.randomUUID(), "hunt", "hard", alex));
            days(1);
        }
        stage.events.post(new ColonistCared(one, sam, ColonistCared.DEFEND));
        restart();
        int number = stage.chronicle.person(one).number();
        assertEquals(List.of("0 best_friend Colonist 1", "0 defended Colonist 1", "0 hard_request Colonist 1", "1 hard_request Colonist 1"), past(one),
                "the first defense and best friends once, each hard request");
        assertEquals(List.of("2 defended Colonist 1"), stage.chronicle.past(Stage.COLONY, number, sam).stream().map(Past::entry).map(this::told).toList());
        assertEquals(List.of(), stage.chronicle.past(Stage.COLONY, number, new UUID(0, 10)));
        assertEquals(List.of(), stage.chronicle.past(Stage.COLONY, number, null));
        assertEquals(List.of(), village(0));
    }

    /** Six of the most important, with all the deaths and returns there were. */
    @ParameterizedTest
    @ValueSource(ints = {5, 25, 100, 150})
    void aSeasonHasRoomForSixWhateverTheSize(int people) throws Exception {
        old(people);
        for (int day = 0; day < 23; day++) {
            for (int i = 0; i < Math.max(1, people / 25); i++) {
                ICitizenData one = who(1 + (day + i) % (people - 2));
                ICitizenData other = who(2 + (day + i) % (people - 2));
                stage.events.post(new TitleReceived(one, "fair", alex));
                stage.events.post(new BouquetGiven(one, other, alex, "peace"));
            }
            days(1);
        }
        dies(people);
        dies(people - 1);
        List<Integer> two = List.of(stage.chronicle.person(who(1)).number(), stage.chronicle.person(who(2)).number());
        stage.chronicle.write(stage.colony, Kind.RETURNED, two.subList(0, 1), null, 0);
        stage.chronicle.write(stage.colony, Kind.HANDED, two, null, 0);
        stage.chronicle.write(stage.colony, Kind.SUCCESSOR, two, null, 0);
        Season season = season(0);
        assertEquals(11, season.entries().size(), "six, two deaths, a return and two new chroniclers");
        assertEquals(2, season.entries().stream().filter(one -> one.kind() == Kind.DIED).count());
        assertEquals(6, season.entries().stream().filter(one -> one.kind() == Kind.RECONCILED).count(), "peace before honors");
        assertEquals(23 * Math.max(1, people / 25) * 2 - 6, season.left());
        assertEquals(season.entries().stream().map(Entry::day).sorted().toList(), season.entries().stream().map(Entry::day).toList(), "in order");
        assertEquals(0, season.entries().getFirst().day(), "of those alike the first ones");
        // Nothing is lost to those it happened to.
        List<Past> theirs = stage.chronicle.past(Stage.COLONY, stage.chronicle.person(who(1)).number(), alex);
        assertTrue(theirs.stream().anyMatch(Past::village) && theirs.stream().anyMatch(one -> !one.village()), theirs.toString());
    }

    @Test
    void aSeasonEndsWithItsNumbers() throws Exception {
        founded(4);
        days(2);
        ICitizenData kim = born(5, "Little Kim");
        comes(6, "Rowan Hale", CitizenAddedSource.HIRED);
        when(kim.isChild()).thenReturn(false);
        stage.chronicle.look(stage.colony);
        dies(1);
        dies(6);
        ICitizenData back = stage.newcomer(12, "Rowan Hale");
        stage.afterlife.resurrected(back);
        stage.sweep();
        assertNull(season(0).end());
        days(22);
        restart();
        days(1);
        Season spring = season(0);
        assertEquals(23, spring.end().day());
        assertEquals(new Numbers(5, 1, 1, 2, 1), spring.numbers());
        assertEquals(new Numbers(0, 0, 0, 0, 0), season(1).numbers());
        assertNull(season(1).end());
        assertFalse(spring.entries().contains(spring.end()), "it has a place of its own");
    }

    @Test
    void aSeasonIsHardQuietOrUsual() throws Exception {
        old(5);
        stage.calendar.set(stage.colony, 1, 1);
        assertEquals("season.quiet", season(0).end().words().occasion());
        stage.events.post(new TitleReceived(who(1), "fair", alex));
        stage.calendar.set(stage.colony, 2, 1);
        assertEquals("season.usual", season(1).end().words().occasion());
        stage.events.post(new TitleReceived(who(1), "fair", alex));
        dies(5);
        stage.calendar.set(stage.colony, 3, 1);
        assertEquals("season.hard", season(2).end().words().occasion());
    }

    /** An administrator turns the calendar on: each season passed over ends, and ends once. */
    @Test
    void everySeasonPassedOverEnds() throws Exception {
        old(3);
        stage.calendar.set(stage.colony, 3, 1);
        List<Entry> ends = IntStream.range(0, 3).mapToObj(season -> season(season).end()).toList();
        assertEquals(List.of(23, 47, 71), ends.stream().map(Entry::day).toList());
        assertNull(season(3).end());
        stage.calendar.set(stage.colony, 1, 1);
        restart();
        stage.calendar.set(stage.colony, 3, 24);
        days(1);
        assertEquals(ends, IntStream.range(0, 3).mapToObj(season -> season(season).end()).toList());
        assertEquals(95, season(3).end().day());
        assertEquals(4, data.save(new CompoundTag(), RegistryAccess.EMPTY).getCompound("colonies").getCompound(Stage.COLONY.toString())
                .getList("entries", 10).stream().filter(one -> ((CompoundTag) one).getString("kind").equals("season")).count());
    }

    /** What was before the chronicle nobody saw end. */
    @Test
    void theSeasonsBeforeTheChronicleHaveNoEnd() throws Exception {
        open(3);
        stage.chronicle.attach(new ChronicleData());
        stage.calendar.next(stage.colony);
        stage.calendar.set(stage.colony, 2, 5);
        data = new ChronicleData();
        stage.chronicle.attach(data);
        stage.chronicle.look(stage.colony);
        stage.calendar.set(stage.colony, 3, 1);
        assertNull(season(0).end());
        assertNull(season(1).end());
        assertEquals(71, season(2).end().day());
    }

    private void cameBack(int dead) {
        stage.chronicle.write(stage.colony, Kind.RETURNED, List.of(dead), null, 0);
    }

    /** A season is mourned for those it took for good: not for somebody who was alive again when it ended. */
    @ParameterizedTest
    @CsvSource({"one came back, season.usual", "one of two came back, season.hard", "both of a raid came back, season.usual",
            "one of a raid came back, season.hard", "came back and died again, season.hard", "came back a season later, season.hard"})
    void aSeasonIsHardOnlyForThoseWhoStayedDead(String what, String occasion) throws Exception {
        old(6);
        boolean raid = what.contains("raid");
        int five = stage.chronicle.person(who(5)).number();
        int six = stage.chronicle.person(who(6)).number();
        if (raid) {
            falls(5, OptionalInt.of(4));
            falls(6, OptionalInt.of(4));
        } else {
            dies(5);
            if (what.contains("two")) {
                dies(6);
            }
        }
        if (!what.contains("later")) {
            cameBack(five);
        }
        if (what.contains("both")) {
            cameBack(six);
        }
        if (what.contains("again")) {
            stage.chronicle.write(stage.colony, Kind.DIED, List.of(five), null, 0);
        }
        Numbers before = season(0).numbers();
        restart();
        stage.calendar.set(stage.colony, 1, 1);
        if (what.contains("later")) {
            cameBack(five);
        }
        assertEquals(occasion, season(0).end().words().occasion());
        assertEquals(before, season(0).numbers(), "the numbers tell of everyone who died and came back");
        assertTrue(before.died() > 0);
    }

    private String ago(int year) {
        Entry end = stage.chronicle.season(Stage.COLONY, year, 0).end();
        return end.ago() == null ? "" : end.ago().occasion() + " " + end.people().stream()
                .map(number -> stage.chronicle.person(Stage.COLONY, number).orElseThrow().name()).collect(Collectors.joining(", "));
    }

    /** Until the second spring is over. */
    private void aYearOn() {
        days(5 * 24);
    }

    @ParameterizedTest
    @ValueSource(strings = {"died", "raid", "born", "reconciled", "nothing", "nobody writes"})
    void theEndOfASeasonRemembersWhatWasAYearAgo(String what) throws Exception {
        old(6);
        stage.dice(0);
        if (what.equals("nobody writes")) {
            stage.citizens.forEach(one -> when(one.isChild()).thenReturn(true));
            data = new ChronicleData();
            stage.chronicle.attach(data);
        } else {
            writes(3);
        }
        switch (what) {
            case "raid" -> {
                falls(5, OptionalInt.of(4));
                falls(6, OptionalInt.of(4));
                stage.chronicle.write(stage.colony, Kind.RETURNED, List.of(stage.chronicle.dead(Stage.COLONY).getFirst().number()), null, 0);
            }
            case "born" -> born(7, "Little Kim");
            case "reconciled" -> stage.events.post(new BouquetGiven(who(1), who(2), alex, "peace"));
            case "nothing" -> stage.events.post(new TitleReceived(who(1), "fair", alex));
            default -> dies(5);
        }
        aYearOn();
        restart();
        assertEquals("", ago(1), "there was no year before");
        assertEquals(switch (what) {
            case "died" -> "year_ago.died Colonist 5";
            case "raid" -> "year_ago.died Colonist 5";
            case "born" -> "year_ago.born Little Kim";
            case "reconciled" -> "year_ago.reconciled Colonist 1, Colonist 2";
            default -> "";
        }, ago(2));
        assertTrue(stage.chronicle.past(Stage.COLONY, stage.chronicle.person(who(1)).number(), alex).stream().noneMatch(one -> one.entry().kind() == Kind.SEASON),
                "the season's end is nobody's past");
    }

    /** Who came back isn't mourned, who died isn't told of as a newborn, and of themselves the chronicler has no words. */
    @Test
    void whatIsNoLongerSoIsNotRemembered() throws Exception {
        old(6);
        stage.dice(0);
        writes(3);
        dies(5);
        stage.chronicle.arrived(stage.newcomer(5, "Colonist 5"), CitizenAddedSource.RESURRECTED);
        stage.afterlife.resurrected(who(5));
        born(7, "Little Kim");
        dies(7);
        stage.chronicle.write(stage.colony, Kind.RETURNED, List.of(stage.chronicle.dead(Stage.COLONY).getFirst().number()), null, 0);
        stage.events.post(new BouquetGiven(who(1), who(3), alex, "peace"));
        aYearOn();
        assertEquals("", ago(2));
    }

    @Test
    void theChroniclerWhoFallsLaterDoesntTellOfTheirOwnDeath() throws Exception {
        old(6);
        writes(3);
        falls(5, OptionalInt.of(4));
        assertEquals("died_raid", season(0).entries().getFirst().words().occasion());
        falls(3, OptionalInt.of(4));
        assertEquals(List.of("0 died_raid 4 Colonist 5, Colonist 3", "0 successor Colonist 3, Colonist 4"), village(0));
        assertEquals("", season(0).entries().getFirst().words().occasion());
    }

    @Test
    void theChroniclerWritesInTheirOwnVoiceAndGoesThroughAllTheirWords() throws Exception {
        old(5);
        stage.personalities.setArchetype(who(3), "grumbler");
        writes(3);
        stage.dice(0);
        for (int i = 0; i < 4; i++) {
            days(1);
            stage.events.post(new TitleReceived(who(1), "fair", alex));
        }
        int author = stage.chronicle.person(who(3)).number();
        restart();
        List<Entry> fairs = season(0).entries().subList(0, 4);
        assertEquals(List.of(1, 2, 3, 1), fairs.stream().map(one -> one.words().variant()).toList());
        fairs.forEach(one -> assertEquals(author + " grumbler fair", one.words().author() + " " + one.words().voice() + " " + one.words().occasion()));
    }

    /** Of three ways to put it, the one unheard the longest: nothing comes again until the other two have. */
    @Test
    void theWordsUnheardTheLongestComeNext() throws Exception {
        old(5);
        writes(3);
        for (int i = 0; i < 12; i++) {
            days(1);
            stage.events.post(new TitleReceived(who(1), "fair", alex));
            if (i % 3 == 0) {
                stage.events.post(new TitleReceived(who(1), "tournament", alex));
                restart();
            }
        }
        List<Integer> heard = stage.chronicle.past(Stage.COLONY, stage.chronicle.person(who(1)).number(), alex).stream()
                .map(one -> one.entry()).filter(one -> one.kind() == Kind.FAIR).map(one -> one.words().variant()).toList();
        assertEquals(12, heard.size());
        for (int i = 0; i + 3 <= heard.size(); i++) {
            assertEquals(3, heard.subList(i, i + 3).stream().distinct().count(), heard.toString());
        }
    }

    @Test
    void ofThemselvesTheChroniclerWritesOtherwise() throws Exception {
        old(5);
        writes(3);
        stage.events.post(new TitleReceived(who(3), "tournament", alex));
        stage.events.post(new BouquetGiven(who(1), who(3), alex, "peace"));
        int three = stage.chronicle.person(who(3)).number();
        int one = stage.chronicle.person(who(1)).number();
        stage.chronicle.write(stage.colony, Kind.HELPED, List.of(three, one), null, 0);
        stage.chronicle.write(stage.colony, Kind.HELPED, List.of(one, three), null, 0);
        stage.chronicle.write(stage.colony, Kind.CANDLE, List.of(three), null, 0);
        assertEquals(List.of("tournament.self", "reconciled.self", "helped.self", "", ""),
                season(0).entries().stream().map(entry -> entry.words().occasion()).toList(), "of what doesn't suit them only the fact");
    }

    @Test
    void aDeletedColonyTakesItsChronicleAlong() throws Exception {
        founded(3);
        stage.events.post(new ColonyDeleted(Stage.COLONY));
        assertEquals(List.of(), village(0));
        assertTrue(stage.chronicle.begins(Stage.COLONY).isEmpty());
    }

    /** MineColonies read a backup of the colony without them, and then one with them. */
    @Test
    void whoeverWasGoneWithoutADeathAndIsBackIsTheSame() throws Exception {
        old(2);
        ICitizenData rowan = comes(7, "Rowan Hale", CitizenAddedSource.HIRED);
        int number = stage.chronicle.person(rowan).number();
        stage.citizens.remove(rowan);
        for (int i = 0; i < 8; i++) {
            stage.nextDay();
            stage.sweep();
            stage.chronicle.look(stage.colony);
        }
        stage.citizens.add(rowan);
        stage.chronicle.look(stage.colony);
        assertEquals(number, stage.chronicle.person(rowan).number());
        assertEquals(1, past(rowan).size());
    }
}
