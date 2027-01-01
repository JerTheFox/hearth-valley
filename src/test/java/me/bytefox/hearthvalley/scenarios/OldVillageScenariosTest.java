package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenAddedModEvent.CitizenAddedSource;
import me.bytefox.hearthvalley.api.event.ColonyDeleted;
import me.bytefox.hearthvalley.api.event.TitleReceived;
import me.bytefox.hearthvalley.calendar.CalendarData;
import me.bytefox.hearthvalley.calendar.Candles;
import me.bytefox.hearthvalley.chronicle.ChronicleData;
import me.bytefox.hearthvalley.chronicle.Entry;
import me.bytefox.hearthvalley.chronicle.Person;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.data.Reopened;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** A village from before there was a chronicle: what the calendar knew of its past goes into it once, and nothing nobody knew. */
class OldVillageScenariosTest {
    private static final int YEAR = 96;
    private static final int FLOWERS = 5;
    private static final int FAIR = 24;
    private static final int TOURNAMENT = 43;
    private static final int REMEMBRANCE = 69;

    private Stage stage;
    private ChronicleData data = new ChronicleData();
    /** The calendar as 0.6 saved it. */
    private CompoundTag calendar;
    /** The same as the server has it now. */
    private CalendarData opened;
    /** What the log may say in this test. */
    private List<String> expected = List.of();

    @AfterEach
    void tearDown() {
        List<String> warnings = List.copyOf(stage.warnings);
        stage.close();
        assertEquals(expected, warnings);
    }

    /** The village of so many on this day of its calendar, which knows nothing of its past yet. */
    private void village(int day, int people) throws Exception {
        stage = new Stage(IntStream.rangeClosed(1, people).mapToObj(i -> "Colonist " + i).toArray(String[]::new));
        stage.raid(false);
        when(stage.colony.getOverallHappiness()).thenReturn(7.0);
        calendar = new CompoundTag();
        calendar.putInt("formatVersion", 3);
        calendar.put("colonies", new CompoundTag());
        calendar.put("births", new CompoundTag());
        calendar.put("settled", new CompoundTag());
        calendar.put("known", new ListTag());
        calendar.put("greeted", new CompoundTag());
        colony(Stage.COLONY, day);
    }

    private void colony(ColonyKey key, int day) {
        CompoundTag colony = new CompoundTag();
        colony.putInt("day", day);
        colony.putInt("yearOf", day / YEAR + 1);
        colony.put("departed", new ListTag());
        colony.put("chronicle", new ListTag());
        calendar.getCompound("colonies").put(key.toString(), colony);
    }

    private CompoundTag colony() {
        return calendar.getCompound("colonies").getCompound(Stage.COLONY.toString());
    }

    private static String key(int citizen) {
        return Stage.COLONY + ":" + citizen;
    }

    private void settled(String citizen, int day, boolean grown, boolean guessed) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("day", day);
        tag.putBoolean("grown", grown);
        tag.putBoolean("guessed", guessed);
        calendar.getCompound("settled").put(citizen, tag);
        calendar.getCompound("births").putInt(citizen, 7);
    }

    /** @param day -1 for one the calendar knows only the name of */
    private UUID departed(String name, String citizen, int day) {
        UUID id = UUID.randomUUID();
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", id);
        tag.putString("name", name);
        tag.putString("citizen", citizen);
        tag.putString("job", day < 0 ? "" : "com.minecolonies.job.farmer");
        tag.putInt("born", day < 0 ? -1 : 30);
        tag.putInt("day", day);
        colony().getList("departed", Tag.TAG_COMPOUND).add(tag);
        return id;
    }

    private void held(int year, String holiday, String event, String... names) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("year", year);
        tag.putString("holiday", holiday);
        tag.putString("event", event);
        ListTag all = new ListTag();
        Arrays.stream(names).forEach(name -> all.add(StringTag.valueOf(name)));
        tag.put("names", all);
        colony().getList("chronicle", Tag.TAG_COMPOUND).add(tag);
    }

    /** The server starts with the new version of the mod, and looks at its colonies. */
    private void opens() {
        attach();
        stage.chronicle.look();
    }

    private void attach() {
        opened = CalendarData.factory().deserializer().apply(calendar.copy(), RegistryAccess.EMPTY);
        stage.calendar.attach(opened);
        stage.chronicle.attach(data);
    }

    private CompoundTag saved() {
        return data.save(new CompoundTag(), RegistryAccess.EMPTY);
    }

    private void restart() {
        data = ChronicleData.factory().deserializer().apply(saved(), RegistryAccess.EMPTY);
        opens();
    }

    private ICitizenData who(int id) {
        return stage.citizens.stream().filter(one -> one.getId() == id).findFirst().orElseThrow();
    }

    private String told(Entry entry) {
        return (entry.day() + " " + entry.kind().id() + " " + entry.people().stream().map(number -> person(number).name())
                .collect(Collectors.joining(", "))).strip();
    }

    private Person person(int number) {
        return stage.chronicle.person(Stage.COLONY, number).orElseThrow();
    }

    private List<Entry> entries(int day) {
        return stage.chronicle.season(Stage.COLONY, day / YEAR + 1, day % YEAR / 24).entries();
    }

    /** The village's chronicle in the season of this day. */
    private List<String> village(int day) {
        return entries(day).stream().map(this::told).toList();
    }

    private List<String> past(int number) {
        return stage.chronicle.past(Stage.COLONY, number, stage.player.getUUID()).stream().map(one -> told(one.entry())).toList();
    }

    private List<String> past(ICitizenData citizen) {
        return past(stage.chronicle.person(citizen).number());
    }

    private List<Person> dead(String name) {
        return stage.chronicle.dead(Stage.COLONY).stream().filter(one -> one.name().equals(name)).toList();
    }

    private void falls(int id) {
        ICitizenData dead = who(id);
        stage.citizens.remove(dead);
        stage.afterlife.died(dead, stage.now());
        stage.sweep();
        stage.chronicle.look(stage.colony);
    }

    // The introduction

    @Test
    void whereTheModNeverWasOnlyTheIntroductionIsWritten() throws Exception {
        stage = new Stage("Colonist 1", "Colonist 2", "Colonist 3");
        stage.chronicle.attach(data);
        stage.chronicle.look();
        assertEquals(List.of("0 old_village"), village(0));
        assertEquals("old_village", entries(0).getFirst().words().occasion());
        for (int id = 1; id <= 3; id++) {
            assertEquals(List.of(), past(who(id)));
        }
        assertEquals(0, stage.chronicle.season(Stage.COLONY, 1, 0).numbers().arrived());
        data = ChronicleData.factory().deserializer().apply(saved(), RegistryAccess.EMPTY);
        stage.chronicle.attach(data);
        stage.calendar.next(stage.colony);
        stage.chronicle.look();
        assertEquals(List.of("0 old_village"), village(0));
    }

    @Test
    void aVillageFoundedUnderTheChronicleHasNoIntroduction() throws Exception {
        stage = new Stage();
        stage.chronicle.attach(data);
        stage.chronicle.founded(stage.colony);
        stage.chronicle.arrived(stage.newcomer(1, "Rowan Hale"), CitizenAddedSource.INITIAL);
        stage.chronicle.look();
        assertEquals(List.of("0 founded Rowan Hale"), village(0));
    }

    @Test
    void withoutGrownUpsTheIntroductionWaitsForAChronicler() throws Exception {
        village(130, 2);
        stage.citizens.forEach(one -> when(one.isChild()).thenReturn(true));
        opens();
        assertEquals(List.of("130 old_village"), village(130));
        assertNull(entries(130).getFirst().words());
        restart();
        when(who(2).isChild()).thenReturn(false);
        restart();
        assertEquals("old_village", entries(130).getFirst().words().occasion());
        assertEquals("Colonist 2", person(entries(130).getFirst().words().author()).name());
    }

    @Test
    void aWomanWritesTheIntroductionOfHerselfInRussian() throws Exception {
        village(130, 1);
        when(who(1).isFemale()).thenReturn(true);
        stage.personalities.setArchetype(who(1), "simple");
        opens();
        String key = stage.chronicle.text(Stage.COLONY, entries(130).getFirst()).stream()
                .map(one -> ((TranslatableContents) one.getContents()).getKey()).findFirst().orElseThrow();
        JsonObject russian;
        try (var in = new InputStreamReader(getClass().getResourceAsStream("/assets/hearthvalley/lang/ru_ru.json"), StandardCharsets.UTF_8)) {
            russian = JsonParser.parseReader(in).getAsJsonObject();
        }
        assertTrue(russian.get(key).getAsString().contains("Я спросила"), key);
    }

    // Who came when

    @Test
    void onlyDaysThatAreKnownAreWritten() throws Exception {
        village(130, 5);
        settled(key(2), 40, false, false);
        settled(key(3), 50, false, true);
        settled(key(4), 60, true, false);
        settled(key(5), 300, false, false);
        opens();
        assertEquals(List.of(), past(who(1)), "there from the start, or nobody knows since when");
        assertEquals(List.of("40 arrived Colonist 2"), past(who(2)));
        assertEquals(List.of(), past(who(3)), "a guess");
        assertEquals(List.of("60 grew_up Colonist 4"), past(who(4)), "the day they grew up isn't the day they came");
        assertEquals(List.of(), past(who(5)), "a day that hasn't been yet");
        assertEquals(List.of("130 old_village"), village(130));
        assertFalse(stage.chronicle.season(Stage.COLONY, 1, 1).whole(), "the numbers of a restored season aren't all there were");
        assertEquals(1, stage.chronicle.season(Stage.COLONY, 1, 1).numbers().arrived());
    }

    @Test
    void whoeverIsThereLongestStillWrites() throws Exception {
        village(130, 3);
        stage.citizens.forEach(stage.loneliness::since);
        settled(key(1), 40, false, false);
        departed("Old Tom", "", 20);
        opens();
        assertEquals("Colonist 1", stage.chronicle.chronicler(Stage.COLONY).orElseThrow().name());
        assertEquals(List.of(1, 2, 3), stage.citizens.stream().map(one -> stage.chronicle.person(one).number()).toList(),
                "the dead don't push the living back");
    }

    // The dead

    @Test
    void theDeadWithADayAreAmongTheFormer() throws Exception {
        village(130, 2);
        departed("Old Tom", "", 20);
        departed("Nameless Day", "", -1);
        opens();
        assertEquals(List.of("20 died Old Tom"), village(20));
        assertNull(entries(20).getFirst().words(), "nobody wrote then");
        assertEquals(1, stage.chronicle.dead(Stage.COLONY).size(), "of the other only the name is known");
        Person tom = dead("Old Tom").getFirst();
        assertEquals(20, tom.died());
        assertTrue(tom.dayKnown());
        assertEquals(30, tom.birthday().orElseThrow().day());
        assertEquals("com.minecolonies.job.farmer", tom.job());
        restart();
        assertEquals(30, dead("Old Tom").getFirst().birthday().orElseThrow().day());
    }

    /** Their data waits under a key of its own, or is still under the number the newcomer has. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void whoeverHasTheNumberOfTheDeadHasNothingOfTheirs(boolean parked) throws Exception {
        village(130, 3);
        String waits = parked ? key(-3) : key(3);
        settled(waits, 40, false, false);
        departed("Old Tom", waits, 90);
        if (parked) {
            settled(key(3), 95, false, false);
        }
        opens();
        Person tom = dead("Old Tom").getFirst();
        assertEquals(List.of("40 arrived Old Tom", "90 died Old Tom"), past(tom.number()));
        assertEquals(parked ? List.of("95 arrived Colonist 3") : List.of(), past(who(3)));
    }

    @Test
    void twoDeadOfOneNameAreTwo() throws Exception {
        village(130, 1);
        departed("Old Tom", "", 20);
        departed("Old Tom", "", 60);
        held(1, "tournament", "tournament.winner", "Old Tom");
        held(1, "remembrance", "remembrance.lit", "Old Tom", "Alex");
        opens();
        restart();
        List<Person> toms = dead("Old Tom");
        assertEquals(List.of(60, 20), toms.stream().map(Person::died).toList());
        assertEquals(List.of("43 tournament Old Tom", "60 died Old Tom"), past(toms.get(0).number()), "the first one was dead by then");
        assertEquals(List.of("20 died Old Tom"), past(toms.get(1).number()), "whose candle it was nobody can tell");
        assertEquals(List.of("60 died Old Tom", "69 candle Old Tom"), village(69), "but the village knows of it");
    }

    @Test
    void whoeverWasBroughtBackBeforeIsNotTakenForDead() throws Exception {
        village(130, 2);
        settled(key(2), 40, false, false);
        opens();
        assertEquals(List.of(), stage.chronicle.dead(Stage.COLONY));
        assertEquals(List.of("40 arrived Colonist 2"), past(who(2)));
    }

    /** They died before the chronicle and come back after it. */
    @Test
    void aDeadOneBroughtBackLaterIsTheSame() throws Exception {
        village(130, 3);
        opens();
        falls(3);
        // As if the death had been before: the chronicle begins anew from what the calendar has.
        calendar = calendarNow();
        data = new ChronicleData();
        opens();
        assertEquals(List.of("130 died Colonist 3", "130 old_village"), village(130));
        ICitizenData back = stage.newcomer(12, "Colonist 3");
        when(back.isFemale()).thenReturn(true);
        stage.chronicle.arrived(back, CitizenAddedSource.RESURRECTED);
        stage.afterlife.resurrected(back);
        stage.sweep();
        stage.chronicle.look();
        assertEquals(List.of("130 died Colonist 3", "130 returned Colonist 3"), past(back));
        assertTrue(stage.chronicle.person(back).female(), "the calendar didn't know");
        assertEquals(List.of(), stage.chronicle.dead(Stage.COLONY));
    }

    private CompoundTag calendarNow() {
        return opened.save(new CompoundTag(), RegistryAccess.EMPTY);
    }

    /** The calendar hears of a death first, and only then the chronicle, which had no look at the colony yet. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aDeathBeforeTheFirstLookIsWrittenOnce(boolean stillListed) throws Exception {
        village(130, 3);
        attach();
        ICitizenData one = who(3);
        if (!stillListed) {
            stage.citizens.remove(one);
        }
        stage.afterlife.died(one, stage.now());
        stage.citizens.remove(one);
        stage.sweep();
        stage.chronicle.look();
        assertEquals(1, village(130).stream().filter("130 died Colonist 3"::equals).count(), village(130).toString());
        assertEquals(1, stage.chronicle.dead(Stage.COLONY).size());
    }

    // The holidays

    @Test
    void tenYearsOfHolidaysAreAsTheirPagesHaveThem() throws Exception {
        village(10 * YEAR + 90, 6);
        departed("Old Tom", "", 3 * YEAR + 60);
        for (int year = 1; year <= 11; year++) {
            held(year, "flowers", "flowers.peace", "Colonist 2", "Colonist 1", "Alex");
            held(year, "flowers", "flowers.closer", "Colonist 3", "Colonist 4", "Alex");
            held(year, "fair", year % 2 == 0 ? "fair.won" : year % 3 == 0 ? "fair.alone" : "fair.master", "Colonist " + (1 + year % 6), "job");
            held(year, "tournament", "tournament.winner", "Colonist 5");
            held(year, "harvest", "harvest.shared", "Colonist 3", "Colonist 4", "Alex");
            if (year > 1) {
                held(year, "founding", year % 2 == 0 ? "founding.craft" : "founding.neighbors", "Colonist 6", "Colonist 5", "Alex");
                held(year, "founding", "founding.year", "1", "2", "3");
            }
            if (year > 4) {
                held(year, "remembrance", "remembrance.lit", "Old Tom", "Alex");
            }
        }
        opens();
        restart();
        for (int year = 1; year <= 11; year++) {
            int start = (year - 1) * YEAR;
            List<String> spring = new ArrayList<>();
            if (year > 1) {
                spring.add(start + " helped Colonist 5, Colonist 6");
            }
            spring.add(start + FLOWERS + " reconciled Colonist 1, Colonist 2");
            assertEquals(spring, village(start));
            assertEquals(List.of(start + FAIR + " fair Colonist " + (1 + year % 6), start + TOURNAMENT + " tournament Colonist 5"), village(start + FAIR));
            List<String> autumn = new ArrayList<>();
            if (year == 4) {
                autumn.add(3 * YEAR + 60 + " died Old Tom");
            }
            if (year > 4) {
                autumn.add(start + REMEMBRANCE + " candle Old Tom");
            }
            assertEquals(autumn, village(start + 48));
        }
        // The pages themselves are as they were.
        assertEquals(calendar.getCompound("colonies").getCompound(Stage.COLONY.toString()).getList("chronicle", Tag.TAG_COMPOUND).stream()
                        .map(CompoundTag.class::cast).map(one -> one.getInt("year") + " " + one.getString("event")).toList(),
                stage.calendarPages.page(stage.colony, stage.player.getUUID()).past().stream().map(one -> one.year() + " " + one.event()).toList());
        assertEquals(1, dead("Old Tom").size());
    }

    /** They may have died, been given another name, or never been known to the mod: only the name is told. */
    @Test
    void aNameNobodyHasIsNobodyWeKnow() throws Exception {
        village(2 * YEAR, 2);
        settled(key(2), 60, false, false);
        held(1, "fair", "fair.won", "Rowan Hale", "job", "kind", "Alex");
        held(1, "tournament", "tournament.winner", "Colonist 2");
        held(2, "tournament", "tournament.winner", "Colonist 2");
        opens();
        restart();
        assertEquals(List.of("24 fair Rowan Hale", "43 tournament Colonist 2"), village(24));
        assertEquals(List.of("60 arrived Colonist 2", YEAR + TOURNAMENT + " tournament Colonist 2"), past(who(2)), "the first one wasn't them: they came later");
        assertEquals(List.of(), stage.chronicle.dead(Stage.COLONY));
        ICitizenData rowan = stage.newcomer(9, "Rowan Hale");
        stage.chronicle.arrived(rowan, CitizenAddedSource.HIRED);
        assertEquals(List.of(2 * YEAR + " arrived Rowan Hale"), past(rowan), "a newcomer of that name has nothing to do with it");
    }

    /** Two it could be, or one who may have come later: the village knows of it, and nobody gets what may be another's. */
    @ParameterizedTest
    @ValueSource(strings = {"both live", "one died later", "one died nobody knows when", "came later as far as guessed", "renamed"})
    void aNameThatMayBeAnothersIsOnlyAName(String how) throws Exception {
        village(130, 2);
        String name = "Rowan Hale";
        when(who(1).getName()).thenReturn(name);
        switch (how) {
            case "both live" -> when(who(2).getName()).thenReturn(name);
            case "one died later" -> departed(name, "", 100);
            case "one died nobody knows when" -> departed(name, "", -1);
            case "came later as far as guessed" -> settled(key(1), 90, false, true);
            default -> when(who(1).getName()).thenReturn("Rowan the Great");
        }
        held(1, "tournament", "tournament.winner", name);
        opens();
        restart();
        assertEquals(List.of("43 tournament " + name), village(43));
        for (ICitizenData one : stage.citizens) {
            assertEquals(List.of(), past(one));
        }
        dead(name).forEach(one -> assertEquals(List.of("100 died " + name), past(one.number())));
    }

    @Test
    void theOnlyOneOfTheNameHasTheirHoliday() throws Exception {
        village(130, 2);
        settled(key(2), 30, false, true);
        held(1, "fair", "fair.won", "Colonist 1", "job", "kind", "Alex");
        held(1, "tournament", "tournament.winner", "Colonist 2");
        opens();
        assertEquals(List.of("24 fair Colonist 1"), past(who(1)));
        assertEquals(List.of("43 tournament Colonist 2"), past(who(2)));
    }

    /** Of one there is a day, of the other only the name. */
    @Test
    void aCandleForOneOfTwoDeadIsNobodysUnlessTheCalendarTells() throws Exception {
        village(130, 1);
        departed("Old Tom", "", 20);
        departed("Old Tom", "", -1);
        held(1, "remembrance", "remembrance.lit", "Old Tom", "Alex");
        opens();
        restart();
        assertEquals(List.of("69 candle Old Tom"), village(69));
        assertEquals(1, dead("Old Tom").size());
        assertEquals(List.of("20 died Old Tom"), past(dead("Old Tom").getFirst().number()));
    }

    @Test
    void whoeverTakesTheBookUpLaterWritesTheIntroductionAndNothingBeforeIt() throws Exception {
        village(130, 2);
        stage.citizens.forEach(one -> when(one.isChild()).thenReturn(true));
        departed("Old Tom", "", 20);
        held(1, "fair", "fair.won", "Rowan Hale", "job", "kind", "Alex");
        opens();
        assertNull(entries(130).getFirst().words());
        when(who(2).isChild()).thenReturn(false);
        restart();
        assertEquals("old_village", entries(130).getFirst().words().occasion());
        for (int day : List.of(20, 24)) {
            assertEquals(1, entries(day).size());
            assertNull(entries(day).getFirst().words());
        }
    }

    @Test
    void whatIsRestoredHasNoWordsAndNeverGetsAny() throws Exception {
        village(130, 2);
        stage.dice(0);
        departed("Old Tom", "", 40);
        held(1, "fair", "fair.won", "Colonist 1", "job", "kind", "Alex");
        opens();
        assertEquals("old_village", entries(130).getFirst().words().occasion());
        falls(1);
        restart();
        stage.chronicle.look();
        assertEquals("Colonist 2", stage.chronicle.chronicler(Stage.COLONY).orElseThrow().name());
        for (Entry entry : entries(24)) {
            assertNull(entry.words(), told(entry));
            assertTrue(entry.restored());
            assertEquals(List.of(), stage.chronicle.text(Stage.COLONY, entry));
        }
        assertFalse(entries(130).getFirst().restored());
        // Nor does the chronicler remember them a year later: day 136 is in the summer after the one Tom died in.
        while (stage.calendar.date(Stage.COLONY).orElseThrow().day() < 145) {
            stage.calendar.next(stage.colony);
        }
        Entry end = stage.chronicle.season(Stage.COLONY, 2, 1).end();
        assertNull(end.ago());
        assertEquals(List.of(), end.people());
    }

    // Once, and nothing lost

    @Test
    void twoStartsInARowAddNothing() throws Exception {
        village(130, 3);
        settled(key(2), 40, false, false);
        departed("Old Tom", "", 20);
        held(1, "fair", "fair.won", "Rowan Hale", "job", "kind", "Alex");
        opens();
        CompoundTag first = saved();
        restart();
        assertEquals(first, saved());
        restart();
        assertEquals(first, saved());
    }

    /** The files are written one after another: the server may fall in between. */
    @Test
    void whicheverFileWasSavedBeforeTheServerFellNothingIsDoubled() throws Exception {
        village(130, 3);
        settled(key(2), 40, false, false);
        departed("Old Tom", "", 20);
        opens();
        CompoundTag chronicle = saved();
        // The calendar has a newer day and a death, the chronicle was never saved.
        falls(3);
        CompoundTag before = calendar;
        calendar = calendarNow();
        data = new ChronicleData();
        opens();
        assertEquals(List.of("130 died Colonist 3", "130 old_village"), village(130));
        assertEquals(List.of("20 died Old Tom"), village(20));
        // The chronicle was saved, the calendar wasn't.
        calendar = before;
        data = ChronicleData.factory().deserializer().apply(chronicle.copy(), RegistryAccess.EMPTY);
        opens();
        assertEquals(List.of("130 old_village"), village(130));
        assertEquals(List.of("20 died Old Tom"), village(20));
        assertEquals(List.of("40 arrived Colonist 2"), past(who(2)));
    }

    @Test
    void aCandleForSomebodyRestoredIsTheirs() throws Exception {
        village(REMEMBRANCE - 1, 2);
        UUID id = departed("Old Tom", "", 20);
        UUID other = departed("Ann Gray", "", -1);
        colony().putBoolean("died", true);
        opens();
        stage.calendar.next(stage.colony);
        for (UUID one : List.of(id, other)) {
            Candles.light(stage.remembrance, stage.colony, opened, one);
        }
        restart();
        assertEquals(1, dead("Old Tom").size());
        assertEquals(List.of("20 died Old Tom", REMEMBRANCE + " candle Old Tom"), past(dead("Old Tom").getFirst().number()));
        Person ann = dead("Ann Gray").getFirst();
        assertFalse(ann.dayKnown(), "nobody knows when: no day may be shown");
        assertTrue(ann.birthday().isEmpty());
    }

    @Test
    void theDayOfADeathNowIsKnownAndSoIsTheBirthday() throws Exception {
        village(130, 2);
        calendar.getCompound("births").putInt(key(2), 11);
        opens();
        falls(2);
        restart();
        Person dead = dead("Colonist 2").getFirst();
        assertTrue(dead.dayKnown());
        assertEquals(11, dead.birthday().orElseThrow().day());
    }

    /** What can't be read is left out, the rest is there. */
    @Test
    void aDamagedCalendarGivesWhatIsLeftOfIt() throws Exception {
        village(130, 2);
        settled(key(1), -5, false, false);
        calendar.getCompound("settled").putString(key(2), "nonsense");
        departed("", "", 10);
        departed("Old Tom", "", 20);
        departed("Tomorrow", "", 500);
        held(1, "fair", "fair.won");
        held(1, "founding", "founding.craft", "Colonist 1");
        held(0, "fair", "fair.won", "Colonist 1");
        held(9, "fair", "fair.won", "Colonist 1");
        held(1, "carnival", "fair.won", "Colonist 1");
        held(1, "tournament", "tournament.winner", "");
        held(1, "tournament", "tournament.winner", "Colonist 1");
        opens();
        assertEquals(List.of("20 died Old Tom"), village(20));
        assertEquals(List.of("43 tournament Colonist 1"), village(43));
        assertEquals(List.of("130 old_village"), village(130));
        assertEquals(List.of("43 tournament Colonist 1"), past(who(1)));
        assertEquals(List.of(), past(who(2)));
    }

    @Test
    void aCalendarOfANewerModIsNotTakenForAnEmptyOne(@TempDir Path folder) throws Exception {
        village(130, 2);
        departed("Old Tom", "", 20);
        CompoundTag newer = calendar.copy();
        newer.putInt("formatVersion", 99);
        ChronicleData kept = data;
        reopen(folder, newer);
        stage.parts.chronicles.attach(kept);
        stage.chronicle.look();
        assertEquals(new CompoundTag(), kept.save(new CompoundTag(), RegistryAccess.EMPTY).getCompound("colonies"), "nothing is settled for good");
        assertFalse(kept.isDirty());
        reopen(folder, calendar);
        stage.parts.chronicles.attach(kept);
        stage.chronicle.look();
        assertEquals(List.of("20 died Old Tom"), village(20));
        expected = stage.warnings.stream().filter(one -> one.contains("newer version")).toList();
    }

    /** The game begins it anew for this run; the chronicle of an old village waits for the one that was. */
    @Test
    void aCalendarThatCannotBeReadIsNotTakenForAnEmptyOne(@TempDir Path folder) throws Exception {
        village(130, 2);
        departed("Old Tom", "", 20);
        ChronicleData kept = data;
        reopen(folder, unreadable());
        assertTrue(Reopened.kept(folder, CalendarData.NAME));
        stage.parts.chronicles.attach(kept);
        stage.chronicle.look();
        stage.calendar.next(stage.colony);
        assertEquals(new CompoundTag(), kept.save(new CompoundTag(), RegistryAccess.EMPTY).getCompound("colonies"), "nothing is settled for good");
        assertFalse(kept.isDirty());
        reopen(folder, calendar);
        stage.parts.chronicles.attach(kept);
        stage.chronicle.look();
        assertEquals(List.of("20 died Old Tom"), village(20));
        assertEquals(List.of("130 old_village"), village(130));
        assertTrue(kept.isDirty());
        expected = stage.warnings.stream().filter(one -> one.contains("can't be read")).toList();
    }

    /** What was restored before doesn't wait for anything: the village goes on writing. */
    @Test
    void aChronicleAlreadyBegunGoesOnWithoutTheCalendar(@TempDir Path folder) throws Exception {
        village(130, 2);
        departed("Old Tom", "", 20);
        opens();
        reopen(folder, unreadable());
        stage.parts.chronicles.attach(data);
        stage.chronicle.look();
        assertEquals(List.of("20 died Old Tom"), village(20));
        stage.calendar.next(stage.colony);
        stage.chronicle.arrived(stage.newcomer(7, "Rowan Hale"), CitizenAddedSource.HIRED);
        restart();
        assertEquals(1, dead("Old Tom").size());
        assertEquals(List.of("0 arrived Rowan Hale"), past(who(7)));
        reopen(folder, calendar);
        expected = stage.warnings.stream().filter(one -> one.contains("can't be read")).toList();
    }

    private CompoundTag unreadable() {
        CompoundTag file = calendar.copy();
        file.putInt("formatVersion", 0);
        return file;
    }

    private void reopen(Path folder, CompoundTag file) throws Exception {
        stage.calendar.attach(Reopened.open(folder, CalendarData.factory(), CalendarData.NAME, file.copy()));
    }

    // More colonies than one

    @Test
    void eachColonyHasItsOwnPast() throws Exception {
        village(130, 2);
        List<ICitizenData> theirs = new ArrayList<>();
        IColony other = stage.another(2, Level.NETHER, theirs, "Colonist 1", "Colonist 2");
        ColonyKey there = ColonyKey.of(other);
        colony(there, 50);
        settled(there + ":1", 10, false, false);
        settled(key(2), 40, false, false);
        departed("Old Tom", "", 20);
        opens();
        restart();
        assertEquals(List.of("40 arrived Colonist 2"), past(who(2)));
        assertEquals(List.of(), past(who(1)));
        assertEquals(List.of(), stage.chronicle.dead(there));
        assertEquals(List.of(50), stage.chronicle.season(there, 1, 2).entries().stream().map(Entry::day).toList(), "its own introduction");
        int number = stage.chronicle.person(theirs.getFirst()).number();
        assertEquals(1, stage.chronicle.past(there, number, null).size());
    }

    @Test
    void aNewColonyWithTheNumberOfADeletedOneHasNoneOfItsPast() throws Exception {
        village(130, 2);
        settled(key(2), 40, false, false);
        departed("Old Tom", "", 20);
        opens();
        stage.events.post(new ColonyDeleted(Stage.COLONY));
        stage.chronicle.founded(stage.colony);
        stage.chronicle.look();
        assertEquals(List.of(), stage.chronicle.dead(Stage.COLONY));
        assertEquals(List.of("0 founded"), village(0));
        assertEquals(List.of(), past(who(2)));
    }

    /** What happens from then on is told as in any village. */
    @Test
    void lifeGoesOn() throws Exception {
        village(FAIR, 2);
        held(1, "fair", "fair.won", "Colonist 1", "job", "kind", "Alex");
        opens();
        stage.events.post(new TitleReceived(who(2), "tournament", null));
        restart();
        assertEquals(List.of("24 fair Colonist 1", "24 old_village", "24 tournament Colonist 2"), village(24));
        assertTrue(entries(24).getLast().words().occasion().startsWith("tournament"));
    }

    // What they remember aloud

    private List<String> remembers(ICitizenData citizen) {
        stage.parts.past.recollections.lines(occasion -> true);
        return stage.parts.past.recollections.all(citizen, stage.player.getUUID()).stream()
                .map(one -> (one.occasion() + " " + String.join(", ", one.names())).strip()).toList();
    }

    /** What anybody in the village could tell on any day of the next so many. */
    private List<String> remembered(int days) {
        List<String> all = new ArrayList<>();
        for (int day = 0; day < days; day++) {
            stage.calendar.next(stage.colony);
            stage.chronicle.look(stage.colony);
            stage.citizens.forEach(one -> all.addAll(remembers(one)));
        }
        return all;
    }

    /** The day it came is known, though nobody wrote then. */
    @Test
    void whatIsRestoredOfTheirOwnIsRememberedToo() throws Exception {
        village(YEAR + FAIR, 3);
        settled(key(1), FAIR - 3, false, false);
        settled(key(2), FAIR - 3, false, true);
        held(1, "fair", "fair.won", "Colonist 3", "miner");
        opens();
        assertEquals(List.of("past.holiday.fair Colonist 3", "past.year.arrived"), remembers(who(1)));
        assertEquals(List.of(), remembers(who(2)), "the day is a guess, and whether they were at the fair nobody knows");
        assertEquals(List.of("past.year.fair"), remembers(who(3)));
    }

    @Test
    void theIntroductionIsNobodysMemory() throws Exception {
        village(10, 3);
        opens();
        assertEquals(List.of("10 old_village"), village(10));
        assertEquals(List.of(), remembered(YEAR + 10));
    }

    @Test
    void aDeathWithoutADayHasNoAnniversary() throws Exception {
        village(REMEMBRANCE + 2, 3);
        departed("Rowan Hale", "", -1);
        departed("Wren Marsh", "", -1);
        held(1, "remembrance", "remembrance.lit", "Rowan Hale", "Alex");
        opens();
        assertEquals(1, dead("Rowan Hale").size());
        assertEquals(List.of(), remembered(YEAR - 3), "until the next Night of Remembrance");
    }

    /** Somebody of the same name died nobody knows when: the one who lives may not be the one it was. */
    @Test
    void whoIsKnownOnlyByNameIsNobodysNeighbor() throws Exception {
        village(YEAR + 1, 3);
        for (int id = 1; id <= 3; id++) {
            settled(key(id), 1, false, false);
        }
        departed("Colonist 2", "", -1);
        held(1, "founding", "founding.neighbors", "Colonist 1", "Colonist 2");
        held(1, "fair", "fair.won", "Colonist 2", "miner");
        held(1, "tournament", "tournament.winner", "Colonist 3");
        opens();
        List<String> all = remembered(TOURNAMENT + 1);
        assertTrue(all.stream().noneMatch(one -> one.contains("Colonist 2") || one.contains("helped") || one.contains("year.fair")), all.toString());
        assertTrue(all.contains("past.holiday.tournament Colonist 3") && all.contains("past.year.tournament"), all.toString());
    }
}
