package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenAddedModEvent.CitizenAddedSource;
import me.bytefox.hearthvalley.api.event.ChroniclerChanged;
import me.bytefox.hearthvalley.api.event.TitleReceived;
import me.bytefox.hearthvalley.chronicle.ChronicleData;
import me.bytefox.hearthvalley.chronicle.Entry;
import me.bytefox.hearthvalley.chronicle.Kind;
import me.bytefox.hearthvalley.chronicle.Person;
import me.bytefox.hearthvalley.chronicle.VillageChronicle.Handed;
import me.bytefox.hearthvalley.chronicle.VillageChronicle.Past;
import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Who writes the village's chronicle, who does after them, and whose words stay in it. */
class ChroniclerScenariosTest {
    private Stage stage;
    private ChronicleData data = new ChronicleData();

    @AfterEach
    void tearDown() {
        assertEquals(List.of(), stage.warnings);
        stage.close();
    }

    /** A village from before the chronicle, and nobody knows who was there first. */
    private void old(int people) throws Exception {
        open(people);
        stage.chronicle.look(stage.colony);
    }

    private void open(int people) throws Exception {
        stage = new Stage(IntStream.rangeClosed(1, people).mapToObj(i -> "Colonist " + i).toArray(String[]::new));
        stage.chronicle.attach(data);
        stage.raid(false);
        when(stage.colony.getOverallHappiness()).thenReturn(7.0);
        stage.calendar.next(stage.colony);
    }

    private ICitizenData who(int id) {
        return stage.citizens.stream().filter(one -> one.getId() == id).findFirst().orElseThrow();
    }

    private ICitizenData comes(int id, String name) {
        ICitizenData citizen = stage.newcomer(id, name);
        stage.chronicle.arrived(citizen, CitizenAddedSource.HIRED);
        return citizen;
    }

    private void children(boolean children) {
        stage.citizens.forEach(one -> when(one.isChild()).thenReturn(children));
    }

    private void falls(int id, OptionalInt raid) {
        ICitizenData dead = who(id);
        stage.citizens.remove(dead);
        stage.chronicle.struck(dead, raid);
        stage.afterlife.died(dead, stage.now());
        stage.sweep();
        stage.chronicle.look(stage.colony);
    }

    private void dies(int id) {
        falls(id, OptionalInt.empty());
    }

    private ICitizenData back(int id, String name) {
        ICitizenData back = stage.newcomer(id, name);
        stage.chronicle.arrived(back, CitizenAddedSource.RESURRECTED);
        stage.afterlife.resurrected(back);
        stage.sweep();
        stage.chronicle.look(stage.colony);
        return back;
    }

    private void restart() {
        stage.chronicle.look(stage.colony);
        data = ChronicleData.factory().deserializer().apply(data.save(new CompoundTag(), RegistryAccess.EMPTY), RegistryAccess.EMPTY);
        stage.chronicle.attach(data);
        stage.chronicle.look(stage.colony);
    }

    private void fair(ICitizenData citizen) {
        stage.events.post(new TitleReceived(citizen, "fair", null));
    }

    private String writes() {
        return stage.chronicle.chronicler(Stage.COLONY).map(Person::name).orElse("nobody");
    }

    private Handed hand(int id) {
        return stage.chronicle.hand(stage.player, stage.colony, who(id));
    }

    /** Without the introduction, see {@link OldVillageScenariosTest}. */
    private List<Entry> entries() {
        return stage.chronicle.season(Stage.COLONY, 1, 0).entries().stream().filter(entry -> entry.kind() != Kind.OLD_VILLAGE).toList();
    }

    private String name(int number) {
        return stage.chronicle.person(Stage.COLONY, number).orElseThrow().name();
    }

    /** {@code died Colonist 1: Colonist 2 grumbler died}. */
    private String told(Entry entry) {
        return entry.kind().id() + " " + entry.people().stream().map(this::name).collect(Collectors.joining(", ")) + ": "
                + (entry.words() == null ? "waits" : name(entry.words().author()) + " " + entry.words().voice() + " " + entry.words().occasion()).strip();
    }

    private List<String> village() {
        return entries().stream().map(this::told).toList();
    }

    private void everyoneIs(String character) {
        stage.citizens.forEach(one -> stage.personalities.setArchetype(one, character));
    }

    private List<String> past(int number) {
        return stage.chronicle.past(Stage.COLONY, number, stage.player.getUUID()).stream().map(Past::entry).map(this::told).toList();
    }

    // The first one

    @Test
    void theFirstSettlerWritesFromTheFoundingOn() throws Exception {
        stage = new Stage();
        stage.chronicle.attach(data);
        stage.raid(false);
        stage.chronicle.founded(stage.colony);
        assertNull(entries().getFirst().words(), "nobody is there yet");
        ICitizenData child = stage.newcomer(1, "Little Kim");
        when(child.isChild()).thenReturn(true);
        stage.chronicle.arrived(child, CitizenAddedSource.INITIAL);
        assertEquals("nobody", writes());
        for (int id = 4; id > 1; id--) {
            stage.chronicle.arrived(stage.newcomer(id, "Colonist " + id), CitizenAddedSource.INITIAL);
        }
        restart();
        assertEquals("Colonist 4", writes(), "came first, whatever the number");
        assertEquals("founded", entries().getFirst().words().occasion());
        assertEquals(1, entries().size(), "the first one takes over from nobody");
    }

    /** By the days the mod has seen them; of those who were there with the mod's first look, the lowest number. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void inAnOldVillageWhoeverIsKnownToHaveComeFirst(boolean known) throws Exception {
        open(5);
        if (known) {
            data = new ChronicleData();
            stage.chronicle.attach(data);
            List<ICitizenData> later = stage.citizens.stream().filter(one -> one.getId() < 4).toList();
            stage.citizens.removeAll(later);
            // Whatever was seen before now is forgotten: these two come first.
            stage.parts.village.loneliness.attach(new me.bytefox.hearthvalley.village.VillageData());
            stage.citizens.forEach(stage.parts.village.loneliness::since);
            stage.skipTime(3 * 24000);
            stage.citizens.addAll(later);
        }
        Collections.reverse(stage.citizens);
        data = new ChronicleData();
        stage.chronicle.attach(data);
        stage.chronicle.look(stage.colony);
        assertEquals(known ? "Colonist 4" : "Colonist 1", writes());
        Collections.shuffle(stage.citizens, new java.util.Random(3));
        restart();
        assertEquals(known ? "Colonist 4" : "Colonist 1", writes());
        dies(known ? 4 : 1);
        assertEquals(known ? "Colonist 5" : "Colonist 2", writes());
        assertEquals(List.of(Kind.DIED, Kind.SUCCESSOR), entries().stream().map(Entry::kind).toList());
    }

    @Test
    void whoeverGrewUpHereHasBeenHereSinceTheirBirth() throws Exception {
        old(1);
        ICitizenData kim = comes(5, "Little Kim");
        when(kim.isChild()).thenReturn(true);
        comes(6, "Rowan Hale");
        dies(1);
        assertEquals("Rowan Hale", writes(), "no children");
        when(kim.isChild()).thenReturn(false);
        stage.chronicle.look(stage.colony);
        assertEquals("Rowan Hale", writes(), "nobody takes it from who has it");
        comes(7, "Ash Reed");
        dies(6);
        assertEquals("Little Kim", writes());
    }

    // The next one

    /** In a raid too: the deaths are one entry, and nobody tells of their own. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void afterADeathTheNextOneWritesAndSaysSo(boolean raid) throws Exception {
        old(4);
        everyoneIs("grumbler");
        int one = stage.chronicle.person(who(1)).number();
        int two = stage.chronicle.person(who(2)).number();
        fair(who(3));
        falls(1, raid ? OptionalInt.of(12) : OptionalInt.empty());
        restart();
        assertEquals("Colonist 2", writes());
        String died = (raid ? "died_raid" : "died") + " Colonist 1: Colonist 2 grumbler " + (raid ? "died_raid" : "died");
        String successor = "successor Colonist 1, Colonist 2: Colonist 2 grumbler successor";
        assertEquals(List.of("fair Colonist 3: Colonist 1 grumbler fair", died, successor), village());
        assertEquals(List.of(died, successor), past(one));
        assertEquals(List.of(successor), past(two));
    }

    /** The game tells of the death while MineColonies still has them. */
    @Test
    void theDyingOneIsNotTheirOwnSuccessor() throws Exception {
        old(2);
        ICitizenData one = who(1);
        stage.afterlife.died(one, stage.now());
        assertEquals("Colonist 2", writes());
        stage.citizens.remove(one);
        stage.chronicle.look(stage.colony);
        assertEquals(2, entries().size());
    }

    @Test
    void whoToldOfTheRaidFallsInItAndTheNextOneToo() throws Exception {
        old(5);
        everyoneIs("grumbler");
        falls(4, OptionalInt.of(12));
        falls(1, OptionalInt.of(12));
        falls(2, OptionalInt.of(12));
        restart();
        assertEquals("Colonist 3", writes());
        assertEquals(List.of("died_raid Colonist 4, Colonist 1, Colonist 2: Colonist 1 grumbler",
                "successor Colonist 1, Colonist 2: Colonist 2 grumbler successor", "successor Colonist 2, Colonist 3: Colonist 3 grumbler successor"), village());
    }

    @Test
    void withoutGrownUpsWhatHappensWaitsForItsWords() throws Exception {
        old(3);
        stage.dice(0);
        when(who(2).isChild()).thenReturn(true);
        when(who(3).isChild()).thenReturn(true);
        dies(1);
        assertEquals("nobody", writes());
        fair(who(3));
        IntStream.range(0, 24).forEach(day -> stage.calendar.next(stage.colony));
        restart();
        assertEquals(List.of("died Colonist 1: waits", "fair Colonist 3: waits"), village());
        assertNull(stage.chronicle.season(Stage.COLONY, 1, 0).end().words());
        assertEquals(1, stage.chronicle.season(Stage.COLONY, 1, 0).numbers().died(), "but the numbers are there");
        ICitizenData rowan = comes(9, "Rowan Hale");
        stage.personalities.setArchetype(rowan, "optimist");
        restart();
        assertEquals("Rowan Hale", writes());
        assertEquals(List.of("died", "fair"), entries().stream().map(one -> one.words().occasion()).toList());
        assertEquals("season.hard", stage.chronicle.season(Stage.COLONY, 1, 0).end().words().occasion());
        Entry taken = stage.chronicle.season(Stage.COLONY, 1, 1).entries().getFirst();
        assertTrue(told(taken).startsWith("successor Colonist 1, Rowan Hale: Rowan Hale "), told(taken));
        assertEquals(24, taken.day(), "the day they took it up, not the day of the death");
        String before = village().toString();
        restart();
        assertEquals(before, village().toString(), "words once found stay");
    }

    @Test
    void aVillageOfChildrenHasItsFirstChroniclerWhenOneGrowsUp() throws Exception {
        open(3);
        children(true);
        data = new ChronicleData();
        stage.chronicle.attach(data);
        stage.chronicle.look(stage.colony);
        fair(who(1));
        assertEquals("nobody", writes());
        when(who(2).isChild()).thenReturn(false);
        restart();
        assertEquals("Colonist 2", writes());
        assertEquals(List.of("fair"), entries().stream().map(one -> one.words().occasion()).toList(), "there was nobody before them");
    }

    @Test
    void whoeverIsBroughtBackDoesntTakeTheChronicleBack() throws Exception {
        old(3);
        dies(1);
        back(1, "Colonist 1");
        restart();
        assertEquals("Colonist 2", writes());
        assertEquals(3, entries().size(), "a death, a successor and a return");
        assertEquals("Colonist 2", name(entries().getLast().words().author()));
        assertEquals(Handed.DONE, hand(1));
        assertEquals("Colonist 1", writes(), "a mayor may give it back");
    }

    /** Nobody took it up meanwhile: they go on, and there was no change. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void theOnlyGrownUpBroughtBackGoesOn(boolean met) throws Exception {
        old(2);
        when(who(2).isChild()).thenReturn(true);
        fair(who(2));
        dies(1);
        if (met) {
            // A look meets them before anybody knows who they are.
            ICitizenData back = stage.newcomer(12, "Colonist 1");
            stage.chronicle.look(stage.colony);
            assertTrue(village().toString().contains("successor"), village().toString());
            stage.afterlife.resurrected(back);
        } else {
            back(12, "Colonist 1");
        }
        restart();
        assertEquals("Colonist 1", writes());
        assertEquals(List.of(Kind.FAIR, Kind.DIED, Kind.RETURNED), entries().stream().map(Entry::kind).toList());
        assertEquals(List.of("fair", "", ""), entries().stream().map(one -> one.words().occasion()).toList(), "no words for their own death");
    }

    /** MineColonies read a backup without them: nobody died, so nothing is told of it. */
    @Test
    void whoeverIsGoneWithoutADeathLeavesNoFalseEntry() throws Exception {
        old(3);
        fair(who(3));
        stage.citizens.remove(who(1));
        stage.chronicle.look(stage.colony);
        for (int i = 0; i < 8; i++) {
            stage.nextDay();
            stage.sweep();
            stage.chronicle.look(stage.colony);
        }
        assertEquals("Colonist 2", writes());
        assertEquals(1, entries().size());
    }

    // Handed over

    @ParameterizedTest
    @EnumSource(Rank.class)
    void onlyTheOwnerAndTheOfficersHandItOver(Rank rank) throws Exception {
        old(3);
        rank.give(stage);
        assertEquals(rank.may ? Handed.DONE : Handed.NOT_ALLOWED, hand(2));
        restart();
        assertEquals(rank.may ? "Colonist 2" : "Colonist 1", writes());
        assertEquals(rank.may ? 1 : 0, entries().size());
    }

    private enum Rank {
        OWNER(IPermissions.OWNER_RANK_ID, true), OFFICER(IPermissions.OFFICER_RANK_ID, true), FRIEND(IPermissions.FRIEND_RANK_ID, false),
        NEUTRAL(IPermissions.NEUTRAL_RANK_ID, false), HOSTILE(IPermissions.HOSTILE_RANK_ID, false);

        private final int id;
        private final boolean may;

        Rank(int id, boolean may) {
            this.id = id;
            this.may = may;
        }

        private void give(Stage stage) {
            stage.rank(id);
        }
    }

    /** Trying one voice after another leaves one line, of who began the day with it and who ends it. */
    @Test
    void ofADaysHandingsTheLastOneStays() throws Exception {
        old(4);
        everyoneIs("grumbler");
        hand(2);
        fair(who(4));
        hand(3);
        hand(4);
        assertEquals(List.of("fair Colonist 4: Colonist 2 grumbler fair", "handed Colonist 1, Colonist 4: Colonist 4 grumbler handed"), village(),
                "what else was written that day keeps its author");
        assertEquals(List.of(), past(stage.chronicle.person(who(3)).number()));
        stage.calendar.next(stage.colony);
        hand(2);
        assertEquals(3, village().size(), "another day");
        assertEquals("handed Colonist 4, Colonist 2: Colonist 2 grumbler handed", village().getLast());
        restart();
        hand(3);
        assertEquals("handed Colonist 4, Colonist 3: Colonist 3 grumbler handed", village().getLast());
        assertEquals(3, village().size());
    }

    @Test
    void backWithWhoeverHadItInTheMorningNothingIsTold() throws Exception {
        old(3);
        hand(2);
        hand(3);
        hand(1);
        assertEquals(List.of(), village());
        assertEquals("Colonist 1", writes());
        hand(2);
        assertEquals(1, village().size());
    }

    /** What happened after a death is told as it was: without the first line nobody would know how the dead one came to write. */
    @Test
    void afterASuccessorTheDaysHandingsAreCountedAnew() throws Exception {
        old(4);
        everyoneIs("grumbler");
        hand(3);
        dies(3);
        hand(2);
        hand(4);
        assertEquals(List.of("handed Colonist 1, Colonist 3: Colonist 3 grumbler handed", "died Colonist 3: Colonist 1 grumbler died",
                "successor Colonist 3, Colonist 1: Colonist 1 grumbler successor", "handed Colonist 1, Colonist 4: Colonist 4 grumbler handed"), village());
        hand(1);
        assertEquals(3, village().size());
    }

    @Test
    void handedOverItIsToldOnceAndInThePastOfBoth() throws Exception {
        old(3);
        everyoneIs("grumbler");
        assertEquals(Handed.DONE, hand(3));
        assertEquals(Handed.ALREADY, hand(3));
        restart();
        String handed = "handed Colonist 1, Colonist 3: Colonist 3 grumbler handed";
        assertEquals(List.of(handed), village());
        assertEquals(List.of(handed), past(stage.chronicle.person(who(1)).number()));
        assertEquals(List.of(handed), past(stage.chronicle.person(who(3)).number()));
        assertEquals(List.of(), past(stage.chronicle.person(who(2)).number()));
    }

    @Test
    void notToAChildTheDeadOrAStranger() throws Exception {
        old(4);
        when(who(2).isChild()).thenReturn(true);
        assertEquals(Handed.CHILD, hand(2));
        ICitizenData dead = who(3);
        dies(3);
        assertEquals(Handed.NOT_HERE, stage.chronicle.hand(stage.player, stage.colony, dead));
        // Somebody else has the number of the dead one by now.
        comes(3, "Rowan Hale");
        assertEquals(Handed.NOT_HERE, stage.chronicle.hand(stage.player, stage.colony, dead));
        List<ICitizenData> others = new ArrayList<>();
        stage.another(2, Level.OVERWORLD, others, "Ash Reed");
        assertEquals(Handed.NOT_HERE, stage.chronicle.hand(stage.player, stage.colony, others.getFirst()));
        assertEquals("Colonist 1", writes());
        assertEquals(List.of(Kind.DIED), entries().stream().map(Entry::kind).toList());
    }

    @Test
    void theNewOneDiesAtOnce() throws Exception {
        old(3);
        everyoneIs("grumbler");
        hand(3);
        dies(3);
        restart();
        assertEquals("Colonist 1", writes(), "by the same rule, though they gave it away");
        assertEquals(List.of("handed Colonist 1, Colonist 3: Colonist 3 grumbler handed", "died Colonist 3: Colonist 1 grumbler died",
                "successor Colonist 3, Colonist 1: Colonist 1 grumbler successor"), village());
    }

    @Test
    void eachColonyHasItsOwn() throws Exception {
        old(2);
        List<ICitizenData> others = new ArrayList<>();
        IColony second = stage.another(1, Level.NETHER, others, "Ash Reed", "Rowan Hale");
        ColonyKey there = ColonyKey.of(second);
        stage.chronicle.look(second);
        assertEquals(Handed.DONE, stage.chronicle.hand(stage.player, second, others.get(1)));
        stage.chronicle.write(second, Kind.FAIR, List.of(1), null, 0);
        dies(1);
        restart();
        assertEquals("Colonist 2", writes());
        assertEquals("Rowan Hale", stage.chronicle.chronicler(there).orElseThrow().name());
        assertEquals(List.of(Kind.OLD_VILLAGE, Kind.HANDED, Kind.FAIR), stage.chronicle.season(there, 1, 0).entries().stream().map(Entry::kind).toList());
        assertEquals(List.of(Kind.DIED, Kind.SUCCESSOR), entries().stream().map(Entry::kind).toList());
    }

    // What other mods hear

    private List<String> listen() {
        List<String> heard = new ArrayList<>();
        stage.events.on(ChroniclerChanged.class, changed -> {
            assertEquals(changed.citizen().getName(), stage.chronicle.chronicler(ColonyKey.of(changed.citizen().getColony())).orElseThrow().name(),
                    "they write by then");
            heard.add(changed.citizen().getName());
        });
        return heard;
    }

    @Test
    void otherModsHearOfTheFirstTheHandedAndTheNextOne() throws Exception {
        open(4);
        data = new ChronicleData();
        stage.chronicle.attach(data);
        List<String> heard = listen();
        stage.chronicle.look(stage.colony);
        assertEquals(List.of("Colonist 1"), heard);
        restart();
        assertEquals(1, heard.size(), "a restart changes nobody");
        hand(3);
        hand(3);
        assertEquals(List.of("Colonist 1", "Colonist 3"), heard, "once, and not for whoever has it");
        dies(3);
        restart();
        assertEquals(List.of("Colonist 1", "Colonist 3", "Colonist 1"), heard);
        when(who(2).isChild()).thenReturn(true);
        hand(2);
        stage.rank(IPermissions.FRIEND_RANK_ID);
        hand(4);
        dies(4);
        assertEquals(3, heard.size(), "refused, or somebody else's death");
    }

    /** The chronicle tells nothing of a day that ends as it began, and still it was somebody else's for a while. */
    @Test
    void otherModsHearOfEveryHandingInADay() throws Exception {
        old(3);
        List<String> heard = listen();
        hand(2);
        hand(1);
        assertEquals(List.of(), village());
        assertEquals(List.of("Colonist 2", "Colonist 1"), heard);
    }

    @Test
    void otherModsHearOfTheNextOneWhenThereIsAGrownUpAgain() throws Exception {
        old(2);
        when(who(2).isChild()).thenReturn(true);
        List<String> heard = listen();
        dies(1);
        assertEquals(List.of(), heard, "nobody writes");
        when(who(2).isChild()).thenReturn(false);
        stage.chronicle.look(stage.colony);
        assertEquals(List.of("Colonist 2"), heard);
        stage.citizens.remove(who(2));
        comes(9, "Rowan Hale");
        for (int i = 0; i < 8; i++) {
            stage.nextDay();
            stage.sweep();
            stage.chronicle.look(stage.colony);
        }
        assertEquals(List.of("Colonist 2", "Rowan Hale"), heard, "gone without a death");
    }

    // The words

    @Test
    void whatIsWrittenStaysWhateverBecomesOfItsAuthor() throws Exception {
        old(4);
        everyoneIs("grumbler");
        fair(who(4));
        Entry fair = entries().getFirst();
        List<Component> text = stage.chronicle.text(Stage.COLONY, fair);
        stage.personalities.setArchetype(who(1), "optimist");
        when(who(1).getName()).thenReturn("Colonist the Great");
        restart();
        assertEquals(fair, entries().getFirst(), "another character and name");
        hand(2);
        restart();
        assertEquals(fair, entries().getFirst(), "handed over");
        dies(1);
        back(12, "Colonist the Great");
        restart();
        assertEquals(fair, entries().getFirst(), "dead and back");
        assertEquals(text, stage.chronicle.text(Stage.COLONY, entries().getFirst()));
        assertEquals("Colonist the Great", name(fair.words().author()));
        stage.personalities.setArchetype(who(2), "optimist");
        fair(who(3));
        assertEquals("optimist", entries().getLast().words().voice(), "the new ones are as the author is now");
    }

    private static String russian(Component text) throws Exception {
        TranslatableContents contents = (TranslatableContents) text.getContents();
        try (var in = new InputStreamReader(ChroniclerScenariosTest.class.getResourceAsStream("/assets/hearthvalley/lang/ru_ru.json"), StandardCharsets.UTF_8)) {
            JsonObject lang = JsonParser.parseReader(in).getAsJsonObject();
            return String.format(lang.get(contents.getKey()).getAsString(), contents.getArgs());
        }
    }

    /** In Russian a woman writes of herself as a woman, and it stays so when a man takes over; a line alike for both is the usual one. */
    @Test
    void aWomanWritesAsAWoman() throws Exception {
        old(2);
        everyoneIs("grumbler");
        stage.dice(0);
        stage.chronicle.write(stage.colony, Kind.DIED, List.of(2), null, 0);
        stage.chronicle.write(stage.colony, Kind.DIED, List.of(2), null, 0);
        hand(2);
        stage.chronicle.write(stage.colony, Kind.DIED, List.of(1), null, 0);
        stage.chronicle.write(stage.colony, Kind.DIED, List.of(1), null, 0);
        List<String> texts = new ArrayList<>();
        for (Entry entry : entries()) {
            texts.add(russian(stage.chronicle.text(Stage.COLONY, entry).getFirst()));
        }
        assertEquals("Colonist 2 больше не с нами. Вышла во двор, наорала на калитку. Калитка-то при чём.", texts.get(0));
        assertTrue(texts.get(1).startsWith("Из жизни уходит Colonist 2."), texts.get(1));
        assertTrue(texts.get(2).contains("Стул я уже починил."), texts.get(2));
        assertEquals("Colonist 1 больше не с нами. Вышел во двор, наорал на калитку. Калитка-то при чём.", texts.get(4));
    }

    @Test
    void everyoneOfARaidIsNamedAndTheChroniclerNotToThemselves() throws Exception {
        old(5);
        falls(4, OptionalInt.of(12));
        falls(5, OptionalInt.of(12));
        stage.chronicle.write(stage.colony, Kind.RECONCILED, List.of(1, 2), null, 0);
        assertEquals("Colonist 4, Colonist 5", args(entries().get(0)));
        assertEquals("Colonist 2", args(entries().get(1)));
    }

    private String args(Entry entry) {
        TranslatableContents contents = (TranslatableContents) stage.chronicle.text(Stage.COLONY, entry).getFirst().getContents();
        return List.of(contents.getArgs()).stream().map(arg -> arg instanceof Component names ? names.getString() : arg.toString()).collect(Collectors.joining("|"));
    }

    /** A server may have characters of its own, and the mod has no chronicle for them. */
    @Test
    void aCharacterWithoutWordsBorrowsThem() throws Exception {
        old(2);
        stage.personalities.setArchetype(who(1), "removed from the file");
        fair(who(2));
        assertEquals("optimist", entries().getFirst().words().voice(), "as the character that stands for the family");
        assertTrue(russian(stage.chronicle.text(Stage.COLONY, entries().getFirst()).getFirst()).contains("Colonist 2"));
    }

    /** About every other season, not each of them. */
    @Test
    void aYearAgoIsRememberedNowAndThen() throws Exception {
        old(3);
        me.bytefox.hearthvalley.Dice.use(new java.util.Random(126));
        int remembered = 0;
        for (int day = 0; day < 201 * 24; day++) {
            if (day % 24 == 5) {
                stage.chronicle.write(stage.colony, Kind.RECONCILED, List.of(2, 3), null, 0);
            }
            stage.calendar.next(stage.colony);
        }
        for (int season = 4; season < 200; season++) {
            remembered += stage.chronicle.season(Stage.COLONY, season / 4 + 1, season % 4).end().ago() == null ? 0 : 1;
        }
        assertTrue(remembered > 196 * 0.38 && remembered < 196 * 0.62, remembered + " of 196");
    }

    // The file

    @Test
    void aFileWithoutAChroniclerOpens() throws Exception {
        old(3);
        fair(who(3));
        hand(2);
        CompoundTag saved = data.save(new CompoundTag(), RegistryAccess.EMPTY);
        saved.getCompound("colonies").getCompound(Stage.COLONY.toString()).remove("chronicler");
        data = ChronicleData.factory().deserializer().apply(saved, RegistryAccess.EMPTY);
        stage.chronicle.attach(data);
        stage.chronicle.look(stage.colony);
        assertEquals("Colonist 1", writes());
        assertEquals(2, entries().size(), "as the first one: nobody died");
    }
}
