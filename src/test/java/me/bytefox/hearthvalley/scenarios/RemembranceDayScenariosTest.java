package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.ColonistDied;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.CalendarData;
import me.bytefox.hearthvalley.calendar.CandleWorld;
import me.bytefox.hearthvalley.calendar.Candles;
import me.bytefox.hearthvalley.calendar.HolidayBase;
import me.bytefox.hearthvalley.calendar.HolidayItem;
import me.bytefox.hearthvalley.calendar.HolidayNote;
import me.bytefox.hearthvalley.calendar.RemembranceWords;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.voice.Barks;
import me.bytefox.hearthvalley.voice.Catchphrases;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.sounds.SoundEvents;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The Night of Remembrance: a candle for one of the departed, and those who come to it. */
class RemembranceDayScenariosTest {
    private static final BlockPos AT = new BlockPos(10, 0, 0);
    private static final int VISIT = 700;
    private Stage stage;
    private UUID alex;
    private final Map<Integer, BlockPos> places = new HashMap<>();

    @BeforeEach
    void setUp() throws Exception {
        village(6);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    /** "Colonist 1" and so on, all of them by the player; nobody's birthday comes by chance. */
    private void village(int size) throws Exception {
        if (stage != null) {
            stage.close();
        }
        places.clear();
        stage = new Stage(IntStream.rangeClosed(1, size).mapToObj(i -> "Colonist " + i).toArray(String[]::new));
        alex = stage.player.getUUID();
        IntStream.rangeClosed(1, size).forEach(id -> stand(id, id % 40));
        stage.bornToday();
    }

    private ICitizenData who(int id) {
        return stage.citizens.stream().filter(one -> one.getId() == id).findFirst().orElseThrow();
    }

    private void stand(int id, int x) {
        if (places.put(id, new BlockPos(x, 0, 0)) == null) {
            AbstractEntityCitizen body = mock(AbstractEntityCitizen.class);
            when(body.isAlive()).thenReturn(true);
            when(body.blockPosition()).thenAnswer(invocation -> places.get(id));
            when(who(id).getEntity()).thenReturn(Optional.of(body));
        }
    }

    /** They die and are no longer among the colony's people. */
    private void dies(int id) {
        ICitizenData dead = who(id);
        stage.events.post(new ColonistDied(dead));
        stage.citizens.remove(dead);
    }

    private void night() {
        stage.calendar.set(stage.colony, 2, 22);
    }

    private boolean ask(String name) {
        return stage.calendarPages.ask(stage.colony, stage.player, "candle:" + id(name));
    }

    private UUID id(String name) {
        return Candles.id(stage.calendar, stage.colony, name);
    }

    private MayorBook.Festivity page() {
        return stage.remembrance.page(stage.colony, alex);
    }

    private String state() {
        return page().state();
    }

    private List<RemembranceWords.Standing> standing() {
        return page().people().stream().flatMap(one -> RemembranceWords.standing(one).stream()).toList();
    }

    private List<HolidayNote> pockets() {
        var inventory = stage.inventory(alex);
        return IntStream.range(0, inventory.getContainerSize()).mapToObj(inventory::getItem).flatMap(stack -> HolidayItem.read(stack).stream()).toList();
    }

    /** Puts down the candle the player has. */
    private HolidayNote put(BlockPos at) {
        HolidayNote note = pockets().getLast();
        stage.candles.put(stage.remembrance, stage.level(), at, note, "Alex");
        stage.inventory(alex).clearContent();
        return note;
    }

    private void restart() {
        stage.calendar.attach(CalendarData.factory().deserializer().apply(me.bytefox.hearthvalley.calendar.HolidayBase.save(stage.calendar), null));
    }

    private void run(int ticks) throws InterruptedException {
        for (int i = 0; i < ticks; i += 20) {
            stage.visits.check(List.of(stage.colony), stage.server().getTickCount());
            stage.runTicks(20);
        }
    }

    private List<String> past() {
        return stage.calendarPages.page(stage.colony, alex).past().stream().map(one -> one.year() + " " + one.event() + " " + one.names()).toList();
    }

    private List<String> close(String name) {
        return Candles.close(stage.calendar, stage.colony, name);
    }

    @Test
    void theMorningIsQuietAndTellsWhatToDo() {
        dies(1);
        org.mockito.Mockito.clearInvocations(stage.player);
        night();
        verify(stage.player, never()).playNotifySound(eq(SoundEvents.BELL_BLOCK), any(), anyFloat(), anyFloat());
        assertEquals(List.of("hearthvalley.holiday.remembrance.chat.choose"), stage.chat);
        assertEquals("choose", state());
        assertEquals(List.of("Colonist 1"), page().people().stream().map(MayorBook.Somebody::name).toList());
        assertTrue(stage.talk.options(who(2), alex).stream().noneMatch(option -> option.contains("candle") || option.contains("remembrance")));
    }

    @Test
    void thePageNamesTheLastThirtyTheLastToGoFirst() throws Exception {
        village(40);
        IntStream.rangeClosed(1, 35).forEach(this::dies);
        night();
        var names = page().people().stream().map(MayorBook.Somebody::name).toList();
        assertEquals(30, names.size());
        assertEquals("Colonist 35", names.getFirst());
        assertEquals("Colonist 6", names.getLast());
        assertFalse(stage.calendarPages.ask(stage.colony, stage.player, "candle:" + UUID.randomUUID()));
        assertFalse(stage.calendarPages.ask(stage.colony, stage.player, "candle:"));
        assertFalse(stage.calendarPages.ask(stage.colony, stage.player, "bouquet"));
    }

    @Test
    void theCandleSaysWhoseItIs() {
        stage.job(who(1), "farmer");
        stage.calendar.set(stage.colony, 1, 5);
        dies(1);
        night();
        assertTrue(ask("Colonist 1"));
        assertEquals("carry", state());
        HolidayNote note = pockets().getFirst();
        assertEquals("com.minecolonies.job.farmer", note.name("job"));
        assertEquals("0:1", note.name("born"));
        assertEquals("1:5:1", note.name("died"));
        assertEquals(4, Candles.words(note).size());
        assertEquals(net.minecraft.network.chat.Component.translatable("hearthvalley.candle.date", note.date()).getString(), Candles.day(note).getString());
        assertFalse(ask("Colonist 1"), "it is in their hands");
        assertEquals(1, pockets().size());
    }

    /** MineColonies takes the job from the dying before the game tells of their death. */
    @Test
    void theJobOfTheDyingIsKept() {
        stage.afterlife.lostJob(who(1), "com.minecolonies.job.baker", stage.now() - 1);
        stage.afterlife.lostJob(who(2), "com.minecolonies.job.farmer", stage.now());
        stage.afterlife.died(who(2), stage.now());
        stage.afterlife.died(who(1), stage.now());
        night();
        ask("Colonist 2");
        assertEquals("com.minecolonies.job.farmer", pockets().getFirst().name("job"));
        ask("Colonist 1");
        assertEquals("", pockets().getFirst().name("job"), "without work for a while");
    }

    @Test
    void untilItIsPutDownItCanBeChangedAndALostOneIsReplaced() {
        dies(1);
        dies(2);
        night();
        assertTrue(ask("Colonist 1"));
        HolidayNote first = pockets().getFirst();
        assertTrue(ask("Colonist 2"));
        assertEquals(List.of("Colonist 2"), pockets().stream().map(note -> note.name("name")).toList(), "the first one is gone");
        assertTrue(Candles.replaced(stage.remembrance, first), "from a chest too");
        HolidayNote second = pockets().getFirst();
        assertFalse(Candles.replaced(stage.remembrance, second));
        stage.inventory(alex).clearContent();
        assertEquals("lost", state());
        assertTrue(ask("Colonist 2"));
        assertNotEquals(second.id(), pockets().getFirst().id());
        assertEquals(List.of(), past(), "taken is not put down");
        put(AT);
        assertFalse(ask("Colonist 1"), "one a day");
        assertEquals("done", state());
    }

    /** Put away in a chest for later, one that was changed for another stays worth nothing. */
    @Test
    void aReplacedOneIsWorthNothingOnAnyDay() {
        dies(1);
        dies(2);
        night();
        ask("Colonist 1");
        HolidayNote first = pockets().getFirst();
        ask("Colonist 2");
        HolidayNote second = pockets().getFirst();
        stage.calendar.next(stage.colony);
        assertTrue(Candles.replaced(stage.remembrance, first), "the day after");
        assertFalse(Candles.replaced(stage.remembrance, second));
        stage.calendar.attach(CalendarData.factory().deserializer().apply(HolidayBase.save(stage.calendar), null));
        assertTrue(Candles.replaced(stage.remembrance, first), "after a restart");
        night();
        ask("Colonist 1");
        assertTrue(Candles.replaced(stage.remembrance, first), "after another holiday");
    }

    @Test
    void onceItStandsEverybodyHearsAndTheBookKeepsIt() {
        dies(1);
        night();
        ask("Colonist 1");
        stage.chat.clear();
        int rapport = stage.friendship.rapport(who(2), alex);
        HolidayNote note = put(AT);
        assertEquals(CandleWorld.Candle.LIT, stage.candles.blocks.get(AT));
        assertEquals(List.of("hearthvalley.feed.holiday.remembrance.lit"), stage.chat);
        assertEquals(List.of("candle 10, 0, 0"), stage.sights, "no salute, no bell");
        assertEquals(List.of("1 remembrance.lit [Colonist 1, Alex]"), past());
        assertEquals(List.of("candle Colonist 1"), Chronicles.village(stage));
        assertEquals(1, stage.chronicle.dead(Stage.COLONY).size(), "the same one");
        assertEquals(List.of(new RemembranceWords.Standing("Colonist 1", "Alex", 10, 0, 0, "minecraft:overworld")), standing());
        assertEquals(rapport, stage.friendship.rapport(who(2), alex), "nothing is won");
        // A friend of the colony sees where it stands and takes none.
        stage.rank(IPermissions.FRIEND_RANK_ID);
        assertEquals("guest", state());
        assertEquals(1, standing().size());
        assertFalse(ask("Colonist 1"));
        stage.rank(IPermissions.OWNER_RANK_ID);
        // Broken and put down elsewhere: the same candle, told of once.
        stage.candles.take(stage.remembrance, stage.level(), AT);
        assertEquals(List.of(), standing());
        assertEquals("done", state());
        stage.candles.put(stage.remembrance, stage.level(), new BlockPos(20, 0, 0), note, "Alex");
        assertEquals(20, standing().getFirst().x());
        assertEquals(1, stage.chat.size());
        assertEquals(1, past().size());
    }

    @Test
    void eachMayorHasTheirOwn() {
        UUID sam = UUID.randomUUID();
        stage.member(sam, IPermissions.OFFICER_RANK_ID);
        dies(1);
        night();
        ask("Colonist 1");
        assertEquals("choose", stage.remembrance.page(stage.colony, sam).state());
        put(AT);
        assertEquals("choose", stage.remembrance.page(stage.colony, sam).state());
    }

    @Test
    void aRestartLosesNothing() throws Exception {
        dies(1);
        night();
        ask("Colonist 1");
        restart();
        assertEquals("carry", state());
        put(AT);
        run(400);
        assertEquals(1, stage.candles.walked.size());
        restart();
        stage.visits.clear();
        assertEquals("done", state());
        assertEquals(1, standing().size());
        run(4 * VISIT);
        assertEquals(3, stage.candles.walked.size(), "the first one has been");
    }

    @Test
    void onAnyOtherDayNothingIsOffered() {
        dies(1);
        stage.calendar.set(stage.colony, 2, 21);
        assertNull(page());
        assertFalse(ask("Colonist 1"));
        night();
        ask("Colonist 1");
        HolidayNote note = pockets().getFirst();
        stage.calendar.next(stage.colony);
        stage.chat.clear();
        assertFalse(stage.candles.put(stage.remembrance, stage.level(), AT, note, "Alex"), "it stands, but doesn't light by itself");
        assertEquals(List.of(), past());
        assertEquals(List.of(), stage.chat);
        assertEquals(1, Candles.standing(stage.calendar, stage.colony));
    }

    @Test
    void aCandleOfNoColonyIsJustACandle() {
        dies(1);
        night();
        HolidayNote note = new HolidayNote(UUID.randomUUID(), "?", 5, 0, 6, 1, alex, Map.of("name", "Rowan Ellis"));
        assertFalse(stage.candles.put(stage.remembrance, stage.level(), AT, note, "Alex"));
        assertFalse(Candles.replaced(stage.remembrance, note));
        assertEquals(0, Candles.standing(stage.calendar, stage.colony));
    }

    @Test
    void withTheHolidaysOffThereIsNothing() throws Exception {
        dies(1);
        night();
        ask("Colonist 1");
        put(AT);
        stage.calendar.festive(() -> false);
        assertNull(page());
        run(VISIT);
        assertEquals(0, stage.candles.walked.size());
    }

    @Test
    void familyComesFirstThenTheBestOfFriends() {
        // Colonist 5 is a brother, 3 a friend, 4 an acquaintance, 2 an enemy, 6 a stranger.
        when(who(1).getSiblings()).thenReturn(List.of(5));
        stage.bonds.nudge(who(1), who(3), 60);
        stage.bonds.nudge(who(1), who(4), 15);
        stage.bonds.nudge(who(1), who(2), -40);
        dies(1);
        assertEquals(List.of("5", "3", "4"), close("Colonist 1"), "with three close ones no stranger comes");
    }

    @Test
    void theyAreFiveAtMostAndNeighborsMakeUpForAFew() throws Exception {
        village(10);
        IntStream.rangeClosed(2, 9).forEach(id -> stage.bonds.nudge(who(1), who(id), 20 + id));
        dies(1);
        assertEquals(List.of("9", "8", "7", "6", "5"), close("Colonist 1"));
        dies(10);
        assertEquals(List.of("2?", "3?", "4?"), close("Colonist 10"));
    }

    @Test
    void upToThreeComeInTurnAndSpeak() throws Exception {
        stage.bonds.nudge(who(1), who(3), 60);
        stage.bonds.nudge(who(1), who(4), 40);
        dies(1);
        night();
        ask("Colonist 1");
        put(AT);
        stage.chat.clear();
        run(400);
        assertEquals(List.of(3), List.copyOf(stage.candles.walked), "one at a time");
        run(5 * VISIT);
        assertEquals(List.of(3, 4, 2), List.copyOf(stage.candles.walked));
        assertEquals(List.of("vigil 3", "vigil 4", "vigil 2"), stage.sights.stream().filter(sight -> sight.startsWith("vigil")).toList());
        assertEquals(2, stage.spoken.stream().filter(line -> line.contains("holiday.remembrance.visit")).count(), stage.spoken.toString());
        assertEquals(1, stage.spoken.stream().filter(line -> line.contains("holiday.remembrance.neighbor")).count(), stage.spoken.toString());
    }

    @Test
    void twoCandlesForOneGetNoMoreVisits() throws Exception {
        dies(1);
        night();
        ask("Colonist 1");
        HolidayNote note = put(AT);
        stage.candles.put(stage.remembrance, stage.level(), new BlockPos(12, 0, 0), note, "Sam");
        run(6 * VISIT);
        assertEquals(3, stage.candles.walked.size());
    }

    @Test
    void theyComeByDayWithSomeoneNearAndNotFromFar() throws Exception {
        dies(1);
        night();
        ask("Colonist 1");
        put(AT);
        stage.candles.calm = false;
        run(VISIT);
        assertEquals(0, stage.candles.walked.size(), "at night or in a raid");
        stage.candles.calm = true;
        when(stage.player.blockPosition()).thenReturn(new BlockPos(500, 0, 0));
        run(VISIT);
        assertEquals(0, stage.candles.walked.size(), "nobody to see it");
        when(stage.player.blockPosition()).thenReturn(BlockPos.ZERO);
        stage.candles.blocks.put(AT, CandleWorld.Candle.FAR);
        run(VISIT);
        assertEquals(0, stage.candles.walked.size(), "its place isn't loaded");
        assertEquals(1, Candles.standing(stage.calendar, stage.colony), "and it isn't forgotten");
        stage.candles.blocks.put(AT, CandleWorld.Candle.LIT);
        IntStream.rangeClosed(2, 6).forEach(id -> stand(id, 59));
        run(VISIT);
        assertEquals(0, stage.candles.walked.size(), "forty-nine blocks away");
        stand(3, 58);
        run(VISIT);
        assertEquals(List.of(3), List.copyOf(stage.candles.walked));
    }

    @Test
    void whoeverHasTroublesOfTheirOwnStaysAway() throws Exception {
        dies(1);
        when(who(2).getCitizenDiseaseHandler().isSick()).thenReturn(true);
        when(who(3).getSaturation()).thenReturn(3.0);
        when(who(4).isAsleep()).thenReturn(true);
        night();
        ask("Colonist 1");
        put(AT);
        run(3 * VISIT);
        assertEquals(List.of(), List.copyOf(stage.candles.walked));
        when(who(2).getCitizenDiseaseHandler().isSick()).thenReturn(false);
        stage.candles.busy.add(2);
        run(VISIT);
        assertEquals(List.of(), List.copyOf(stage.candles.walked), "running from an enemy");
        stage.candles.busy.clear();
        stage.candles.eating.add(2);
        run(VISIT);
        assertEquals(List.of(), List.copyOf(stage.candles.walked), "eating");
        stage.candles.eating.clear();
        run(40);
        stage.candles.busy.add(2);
        run(VISIT);
        assertEquals(List.of(), stage.spoken.stream().filter(line -> line.contains("remembrance")).toList(), "an enemy came");
    }

    @Test
    void whoeverCannotGetThereGivesUpInAMinute() throws Exception {
        dies(1);
        stage.candles.lost.addAll(List.of(2, 3, 4));
        night();
        ask("Colonist 1");
        put(AT);
        run(1100);
        assertEquals(List.of(2), List.copyOf(stage.candles.walked));
        run(6000);
        assertEquals(List.of(2, 3, 4), List.copyOf(stage.candles.walked), "each tries once");
        assertEquals(List.of(), stage.sights.stream().filter(sight -> sight.startsWith("vigil")).toList());
    }

    /** Their work would lead them off again; whatever ends the visit gives them back to it. */
    @Test
    void whoeverComesLeavesAllElseUntilTheyGo() throws Exception {
        dies(1);
        stage.candles.lost.add(2);
        night();
        ask("Colonist 1");
        put(AT);
        run(60);
        assertEquals(Set.of(2), stage.candles.held, "on the way");
        run(1200);
        assertEquals(Set.of(3), stage.candles.held, "the first has given up, the next stands there");
        stage.candles.busy.add(3);
        run(20);
        assertFalse(stage.candles.held.contains(3), "an enemy came");
        run(2 * VISIT);
        assertEquals(Set.of(), stage.candles.held);
    }

    @Test
    void oneComesOnTheBirthdayAndOnTheAnniversaryAndLightsIt() throws Exception {
        stage.calendar.set(stage.colony, 1, 5);
        dies(1);
        night();
        ask("Colonist 1");
        put(AT);
        stage.calendar.next(stage.colony);
        stage.candles.blocks.put(AT, CandleWorld.Candle.OUT);
        run(2 * VISIT);
        assertEquals(0, stage.candles.walked.size(), "an ordinary day");
        for (int[] day : new int[][] {{0, 1}, {1, 5}}) {
            // Next year: the calendar only goes forward.
            while (stage.calendar.date(Stage.COLONY).orElseThrow().season() != day[0]
                    || stage.calendar.date(Stage.COLONY).orElseThrow().dayOfSeason() != day[1]) {
                stage.calendar.next(stage.colony);
            }
            stage.candles.walked.clear();
            stage.candles.blocks.put(AT, CandleWorld.Candle.OUT);
            run(3 * VISIT);
            assertEquals(1, stage.candles.walked.size(), "on " + day[0] + " " + day[1]);
            assertEquals(CandleWorld.Candle.LIT, stage.candles.blocks.get(AT));
        }
    }

    @Test
    void aCandleThatIsGoneIsForgotten() throws Exception {
        dies(1);
        night();
        ask("Colonist 1");
        put(AT);
        stage.candles.blocks.remove(AT);
        run(40);
        assertEquals(0, stage.candles.walked.size());
        assertEquals(0, Candles.standing(stage.calendar, stage.colony));
    }

    @Test
    void whoeverIsBroughtBackIsRememberedNoMore() throws Exception {
        ICitizenData dead = who(1);
        dies(1);
        dies(2);
        night();
        ask("Colonist 1");
        put(AT);
        ICitizenData back = stage.newcomer(9, "Colonist 1");
        stage.events.post(new CitizenCameBack(Citizens.key(dead), Citizens.key(back), back));
        assertEquals(List.of("Colonist 2"), stage.calendar.departed(Stage.COLONY));
        run(3 * VISIT);
        assertEquals(0, stage.candles.walked.size());
        assertEquals(CandleWorld.Candle.LIT, stage.candles.blocks.get(AT), "the candle stays");
        assertEquals("done", state());
    }

    @Test
    void twoOfOneNameAreTwo() {
        dies(1);
        stage.newcomer(1, "Colonist 1");
        stage.events.post(new CitizenCameBack("1@minecraft:overworld:77", "1@minecraft:overworld:78", who(1)));
        assertEquals(List.of("Colonist 1"), stage.calendar.departed(Stage.COLONY), "somebody else came back");
    }

    @Test
    void ofOneFromBeforeOnlyTheNameIsKnown() throws Exception {
        CompoundTag old = stage.calendarData.save(new CompoundTag(), null);
        CompoundTag colony = old.getCompound("colonies").getCompound(Stage.COLONY.toString());
        ListTag names = new ListTag();
        names.add(StringTag.valueOf("Old Tom"));
        colony.put("departed", names);
        colony.putBoolean("died", true);
        old.putInt("formatVersion", 2);
        stage.calendar.attach(CalendarData.factory().deserializer().apply(old, null));
        night();
        assertTrue(ask("Old Tom"));
        assertEquals(1, Candles.words(pockets().getFirst()).size());
        put(AT);
        run(3 * VISIT);
        assertEquals(0, stage.candles.walked.size(), "nobody comes");
        assertEquals(List.of("1 remembrance.lit [Old Tom, Alex]"), past());
        assertEquals(List.of("candle Old Tom"), Chronicles.village(stage), "though they died before there was a chronicle");
        assertFalse(stage.chronicle.dead(Stage.COLONY).getFirst().dayKnown(), "nobody knows the day");
        stage.events.post(new CitizenCameBack("1@minecraft:overworld:40", "1@minecraft:overworld:41", stage.newcomer(41, "Old Tom")));
        assertEquals(List.of(), stage.calendar.departed(Stage.COLONY));
        assertEquals("done", state());
    }

    /** Founding Day kept since when colonists live here before the departed were more than names. */
    @Test
    void aWorldOfTheFormatBeforeKeepsWhoCameWhen() {
        CompoundTag old = stage.calendarData.save(new CompoundTag(), null);
        ListTag names = new ListTag();
        names.add(StringTag.valueOf("Old Tom"));
        old.getCompound("colonies").getCompound(Stage.COLONY.toString()).put("departed", names);
        CompoundTag since = new CompoundTag();
        since.putInt("day", 5);
        since.putBoolean("grown", true);
        since.putBoolean("guessed", false);
        CompoundTag settled = new CompoundTag();
        settled.put(Citizens.key(who(2)), since);
        old.put("settled", settled);
        old.putInt("formatVersion", 2);
        CalendarData data = CalendarData.factory().deserializer().apply(old, null);
        stage.calendar.attach(data);
        assertEquals(List.of("Old Tom"), stage.calendar.departed(Stage.COLONY));
        assertEquals(settled, data.save(new CompoundTag(), null).getCompound("settled"));
    }

    @Test
    void withNobodyLeftToRememberThereIsNothingToDo() {
        ICitizenData dead = who(1);
        dies(1);
        stage.events.post(new CitizenCameBack(Citizens.key(dead), "1@minecraft:overworld:9", stage.newcomer(9, "Colonist 1")));
        night();
        assertEquals("nobody", state());
    }

    /** Around a burning candle there is less talk; the sick and the hungry speak as ever. */
    @Test
    void byTheCandleVoicesAreLow() throws Exception {
        dies(1);
        IntStream.rangeClosed(3, 6).forEach(id -> stand(id, 300));
        stand(2, 3);
        night();
        int before = said();
        ask("Colonist 1");
        put(AT);
        assertTrue(stage.remembrance.hushed(who(2)));
        int by = said();
        assertTrue(by < before * 0.55 && by > 0, by + " of " + before);
        when(who(2).getSaturation()).thenReturn(3.0);
        int hungry = said();
        assertTrue(hungry > before * 0.75, hungry + " of " + before);
        stage.candles.blocks.put(AT, CandleWorld.Candle.OUT);
        assertFalse(stage.remembrance.hushed(who(2)));
        stage.candles.blocks.put(AT, CandleWorld.Candle.LIT);
        stand(2, -3);
        assertFalse(stage.remembrance.hushed(who(2)), "thirteen blocks away");
        stand(2, 3);
        stage.calendar.next(stage.colony);
        assertFalse(stage.remembrance.hushed(who(2)), "the day is over");
    }

    /** Words in passing in a long while, with no quiet between them. */
    private int said() throws Exception {
        Dice.use(new java.util.Random(5));
        int[] said = {0};
        for (int i = 0; i < 4000; i++) {
            Barks barks = new Barks(stage.speech, stage.friendship, () -> Barks.Frequency.OFTEN, () -> Catchphrases.NONE, stage.calendarBarks::occasion);
            barks.hush(stage.remembrance::hushed);
            stage.speech.clear();
            stage.typing.clear();
            when(stage.server().getTickCount()).thenReturn(40);
            barks.tick(stage.server());
            said[0] += stage.typing.size();
        }
        return said[0];
    }

    /** A day kept or let pass is the same to everybody, in a hamlet and in a town. */
    @ParameterizedTest
    @ValueSource(ints = {5, 25, 100, 150})
    void itIsFairInAColonyOfAnySize(int size) throws Exception {
        village(size);
        dies(1);
        dies(2);
        night();
        double score = stage.cohesion.score(stage.colony).value();
        int[] rapport = stage.citizens.stream().mapToInt(one -> stage.friendship.rapport(one, alex)).toArray();
        ask("Colonist 2");
        put(AT);
        run(5 * VISIT);
        assertEquals(3, stage.candles.walked.size(), "three come in any colony");
        assertEquals(score, stage.cohesion.score(stage.colony).value(), 1e-9);
        assertEquals(List.of(), IntStream.range(0, rapport.length).filter(i -> stage.friendship.rapport(stage.citizens.get(i), alex) != rapport[i]).boxed().toList());
        assertEquals(List.of(), stage.warnings);
    }

    /** Many candles over the years, a big colony: they are gone through once a second, not once for each of the departed. */
    @Test
    void manyCandlesAreNoBurden() throws Exception {
        village(150);
        IntStream.rangeClosed(1, 30).forEach(this::dies);
        night();
        when(stage.player.blockPosition()).thenReturn(new BlockPos(0, 900, 0));
        assertEquals(1, Candles.readings(stage.calendar, stage.colony, () -> stage.visits.check(List.of(stage.colony), stage.server().getTickCount())),
                "for thirty of the departed");
    }

    @Test
    void theDebugCommandsBringItAbout() throws Exception {
        dies(1);
        night();
        assertTrue(stage.remembrance.take(stage.colony, stage.player, ""));
        assertTrue(stage.remembrance.state(stage.colony, alex).startsWith("candle for Colonist 1 taken"));
        put(AT);
        stage.calendar.next(stage.colony);
        stage.candles.calm = false;
        assertEquals(Optional.of("Colonist 2 to the candle for Colonist 1"), stage.visits.now(stage.colony, BlockPos.ZERO, stage.server().getTickCount()));
        assertEquals("visits for Colonist 1: came [], on the way Colonist 2, close [Colonist 2, Colonist 3, Colonist 4]", stage.visits.state(stage.colony));
        run(20);
        assertEquals(Optional.empty(), stage.visits.now(stage.colony, BlockPos.ZERO, stage.server().getTickCount()), "one at a time");
        assertEquals("visits for Colonist 1: came [Colonist 2], by it Colonist 2, close [Colonist 2, Colonist 3, Colonist 4]", stage.visits.state(stage.colony));
        run(VISIT);
        assertTrue(stage.sights.contains("vigil 2"));
        assertEquals("visits for Colonist 1: came [Colonist 2], nobody there, close [Colonist 2, Colonist 3, Colonist 4]", stage.visits.state(stage.colony));
        assertEquals(Optional.of("Colonist 2 to the candle for Colonist 1"), stage.visits.now(stage.colony, BlockPos.ZERO, stage.server().getTickCount()), "again");
    }

    @Test
    void takingPartIsToldOnce() throws Exception {
        dies(1);
        night();
        assertTrue(ask("Colonist 1"));
        assertEquals(List.of(), stage.deeds, "the candle is still in their hands");
        put(AT);
        assertEquals(List.of("remembrance 2 " + alex), stage.deeds);
    }
}
