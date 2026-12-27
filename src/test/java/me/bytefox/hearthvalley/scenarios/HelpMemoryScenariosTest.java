package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.api.event.ColonyDeleted;
import me.bytefox.hearthvalley.memory.HelpMemory;
import me.bytefox.hearthvalley.memory.HelpMemoryData;
import me.bytefox.hearthvalley.requests.Answer;
import me.bytefox.hearthvalley.requests.Difficulty;
import me.bytefox.hearthvalley.requests.Errand;
import me.bytefox.hearthvalley.requests.Request;
import me.bytefox.hearthvalley.requests.RequestKind;
import me.bytefox.hearthvalley.voice.LineBook;
import me.bytefox.hearthvalley.voice.SetLineVoice;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** What colonists remember of a player's help, and when they bring it up (HV-82). */
class HelpMemoryScenariosTest {
    private Stage stage;
    private ICitizenData anna;
    private ICitizenData bert;
    private ICitizenData cora;
    private UUID alex;
    private HelpMemory memory;

    /** Of any kind, about these colonists; done when the test says so. */
    record Favour(RequestKind of, List<ICitizenData> about) implements Errand {
        @Override
        public String id() {
            return "favour_" + of.id();
        }

        @Override
        public Optional<RequestKind> kind() {
            return Optional.of(of);
        }

        @Override
        public boolean possible(ICitizenData author, Difficulty difficulty) {
            return true;
        }

        @Override
        public void begin(ICitizenData author, Request request) {
            ListTag people = new ListTag();
            about.forEach(one -> {
                CompoundTag tag = new CompoundTag();
                tag.putInt(CITIZEN, one.getId());
                people.add(tag);
            });
            request.data().put("people", people);
        }

        @Override
        public List<CompoundTag> people(Request request) {
            return request.data().getList("people", Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast).toList();
        }

        @Override
        public Set<Integer> needed(Request request) {
            return people(request).stream().map(one -> one.getInt(CITIZEN)).collect(Collectors.toSet());
        }
    }

    @BeforeEach
    void open() throws ReflectiveOperationException {
        stage = new Stage("Anna Reed", "Bert Cole", "Cora Lane", "Dora Hill", "Emil West");
        anna = stage.citizens.get(0);
        bert = stage.citizens.get(1);
        cora = stage.citizens.get(2);
        alex = stage.player.getUUID();
        memory = stage.requests.memory;
        for (RequestKind kind : RequestKind.values()) {
            stage.requests.errands.add(new Favour(kind, new ArrayList<>()));
        }
        stage.dice(0);
    }

    @AfterEach
    void close() {
        assertEquals(List.of(), stage.warnings);
        stage.close();
    }

    private Request taken(ICitizenData author, RequestKind kind, ICitizenData... about) {
        Favour favour = (Favour) stage.requests.errands.get("favour_" + kind.id());
        favour.about().clear();
        favour.about().addAll(List.of(about));
        Request request = stage.requests.requests.ask(author, favour, Difficulty.EASY).orElseThrow();
        stage.requests.talk.answer(stage.player, request.id(), Answer.TAKE);
        return request;
    }

    /** The player does what the colonist asks, about these others. */
    private void help(ICitizenData author, RequestKind kind, ICitizenData... about) {
        Request request = taken(author, kind, about);
        stage.requests.requests.done(request);
        stage.requests.requests.handIn(request, stage.player);
    }

    private int count(ICitizenData citizen, RequestKind kind) {
        return memory.count(citizen, alex, kind);
    }

    private Optional<String> other(ICitizenData citizen, RequestKind kind) {
        return memory.other(citizen, alex, kind);
    }

    private String greeting(ICitizenData citizen) {
        return stage.talk.open(stage.player, citizen).occasion();
    }

    // Who remembers what

    @Test
    void itGrowsToThreeAndOnlyWhenHandedIn() {
        Request request = taken(anna, RequestKind.BRING);
        assertEquals(0, count(anna, RequestKind.BRING));
        stage.requests.requests.done(request);
        assertEquals(0, count(anna, RequestKind.BRING), "done, but nobody came back to tell");
        stage.requests.requests.handIn(request, stage.player);
        assertEquals(1, count(anna, RequestKind.BRING));
        assertEquals(0, count(anna, RequestKind.HUNT), "each kind on its own");
        assertEquals(0, memory.count(anna, new UUID(0, 9), RequestKind.BRING), "another player did nothing");
        for (int more = 0; more < 4; more++) {
            help(anna, RequestKind.BRING);
        }
        assertEquals(3, count(anna, RequestKind.BRING));
    }

    @Test
    void whatFailedOrWasGivenUpIsNoHelp() {
        stage.requests.requests.fail(taken(anna, RequestKind.HUNT));
        Request given = taken(bert, RequestKind.HUNT);
        stage.requests.talk.answer(stage.player, given.id(), Answer.GIVE_UP);
        stage.requests.talk.answer(stage.player, given.id(), Answer.SURE);
        assertEquals(me.bytefox.hearthvalley.requests.RequestState.CLOSED, given.state());
        assertEquals(0, count(anna, RequestKind.HUNT));
        assertEquals(0, count(bert, RequestKind.HUNT));
    }

    @Test
    void everybodyItWasAboutRemembersAndWhomWith() {
        help(anna, RequestKind.CHECK_ON, bert);
        assertEquals(1, count(anna, RequestKind.CHECK_ON));
        assertEquals(1, count(bert, RequestKind.CHECK_ON));
        assertEquals(Optional.of("Bert Cole"), other(anna, RequestKind.CHECK_ON));
        assertEquals(Optional.of("Anna Reed"), other(bert, RequestKind.CHECK_ON));

        help(anna, RequestKind.DELIVER, bert, cora);
        assertEquals(List.of(1, 1, 1), List.of(count(anna, RequestKind.DELIVER), count(bert, RequestKind.DELIVER), count(cora, RequestKind.DELIVER)));
        assertEquals(Optional.of("Cora Lane"), other(anna, RequestKind.DELIVER), "the last of them");
        assertEquals(Optional.of("Anna Reed"), other(cora, RequestKind.DELIVER));

        help(anna, RequestKind.BRING);
        assertEquals(Optional.empty(), other(anna, RequestKind.BRING), "nobody else had a part in it");
    }

    @Test
    void aFriendWhoAskedForTwoRemembersAndSoDoTheTwo() {
        help(anna, RequestKind.RECONCILE, bert, cora);
        assertEquals(List.of(1, 1, 1), List.of(count(anna, RequestKind.RECONCILE), count(bert, RequestKind.RECONCILE), count(cora, RequestKind.RECONCILE)));
        assertEquals(Optional.of("Cora Lane"), other(bert, RequestKind.RECONCILE), "whom they quarreled with, not who asked");
        assertEquals(Optional.of("Bert Cole"), other(cora, RequestKind.RECONCILE));
    }

    @Test
    void aRequestThatIsOnlyForPracticeIsNotRemembered() {
        Request request = stage.requests.requests.ask(anna, stage.requests.errands.get("practice"), Difficulty.EASY).orElseThrow();
        stage.requests.talk.answer(stage.player, request.id(), Answer.TAKE);
        stage.requests.requests.done(request);
        stage.requests.requests.handIn(request, stage.player);
        assertTrue(memory.of(anna, alex).isEmpty());
    }

    // It fades

    @Test
    void itFadesByOneEveryFourteenDays() {
        memory.set(anna, alex, RequestKind.BRING, 3);
        stage.passDays(13);
        assertEquals(3, count(anna, RequestKind.BRING));
        stage.passDays(1);
        assertEquals(2, count(anna, RequestKind.BRING));
        stage.passDays(14);
        assertEquals(1, count(anna, RequestKind.BRING));
        stage.passDays(14);
        assertEquals(0, count(anna, RequestKind.BRING));
        stage.passDays(100);
        assertEquals(0, count(anna, RequestKind.BRING));
    }

    @Test
    void newHelpAddsToWhatIsLeftAndStartsTheTwoWeeksAnew() {
        memory.set(anna, alex, RequestKind.BRING, 3);
        stage.passDays(27);
        help(anna, RequestKind.BRING);
        assertEquals(3, count(anna, RequestKind.BRING), "two were left");
        stage.passDays(13);
        assertEquals(3, count(anna, RequestKind.BRING));
        stage.passDays(1);
        assertEquals(2, count(anna, RequestKind.BRING));
    }

    // It is saved

    private CompoundTag saved() {
        return stage.memoryData.save(new CompoundTag(), RegistryAccess.EMPTY);
    }

    @Test
    void itOutlivesARestart() {
        help(anna, RequestKind.CHECK_ON, bert);
        help(anna, RequestKind.CHECK_ON, bert);
        stage.passDays(10);
        greeting(anna);
        CompoundTag before = saved();
        assertTrue(stage.memoryData.isDirty());
        HelpMemoryData again = HelpMemoryData.factory().deserializer().apply(before.copy(), RegistryAccess.EMPTY);
        assertFalse(again.isDirty(), "of today's format");
        assertEquals(before, again.save(new CompoundTag(), RegistryAccess.EMPTY));
        memory.attach(again);
        assertEquals(2, count(anna, RequestKind.CHECK_ON));
        assertEquals(Optional.of("Bert Cole"), other(anna, RequestKind.CHECK_ON));
        stage.passDays(4);
        assertEquals(1, count(anna, RequestKind.CHECK_ON), "the days go on from where they were");
    }

    @Test
    void aKindOfANewerVersionIsLeftOut() {
        memory.set(anna, alex, RequestKind.HUNT, 2);
        CompoundTag tag = saved();
        CompoundTag kinds = tag.getCompound("players").getCompound(tag.getCompound("players").getAllKeys().iterator().next()).getCompound("kinds");
        kinds.put("sing", kinds.getCompound("hunt").copy());
        memory.attach(HelpMemoryData.factory().deserializer().apply(tag, RegistryAccess.EMPTY));
        assertEquals(Set.of(RequestKind.HUNT), memory.of(anna, alex).keySet());
    }

    @Test
    void whatHasFadedIsNotKeptForever() {
        help(anna, RequestKind.CHECK_ON, bert);
        for (int day = 0; day < 15; day++) {
            stage.nextDay();
        }
        assertTrue(saved().getCompound("players").isEmpty());
    }

    // Those who are gone

    private void dies(ICitizenData citizen) {
        stage.afterlife.died(citizen, stage.now());
        stage.citizens.remove(citizen);
    }

    @Test
    void theDeadAreNotNamedNorIsTheStrangerWithTheirNumber() {
        help(anna, RequestKind.CHECK_ON, bert);
        dies(bert);
        assertEquals(Optional.empty(), other(anna, RequestKind.CHECK_ON));
        assertEquals(1, count(anna, RequestKind.CHECK_ON), "the help itself isn't forgotten");
        ICitizenData rowan = stage.newcomer(2, "Rowan Hale");
        assertEquals(Optional.empty(), other(anna, RequestKind.CHECK_ON), "before the mod has looked who is who");
        stage.sweep();
        assertEquals(Optional.empty(), other(anna, RequestKind.CHECK_ON));
        assertEquals(0, count(rowan, RequestKind.CHECK_ON), "nor does Rowan remember what was Bert's");
    }

    @Test
    void whoLeftIsNotNamedAndForgottenWithTheirName() {
        help(anna, RequestKind.CHECK_ON, bert);
        stage.citizens.remove(bert);
        assertEquals(Optional.empty(), other(anna, RequestKind.CHECK_ON));
        stage.sweep();
        assertFalse(saved().toString().contains("Bert"), saved().toString());
        stage.newcomer(2, "Bert Cole");
        assertEquals(Optional.empty(), other(anna, RequestKind.CHECK_ON), "a namesake is somebody else");
    }

    @Test
    void whoIsBroughtBackRemembersAndIsNamedAgain() {
        help(anna, RequestKind.CHECK_ON, bert);
        dies(bert);
        stage.newcomer(2, "Rowan Hale");
        stage.sweep();
        ICitizenData back = stage.resurrected(9, "Bert Cole");
        assertEquals(1, count(back, RequestKind.CHECK_ON));
        assertEquals(Optional.of("Anna Reed"), other(back, RequestKind.CHECK_ON));
        assertEquals(Optional.of("Bert Cole"), other(anna, RequestKind.CHECK_ON));
    }

    /** Anna asks for Bert and Cora; they made up, and Cora dies before the player is back with Anna. */
    private Request madeUpThenCoraDies() {
        Request request = taken(anna, RequestKind.RECONCILE, bert, cora);
        stage.requests.requests.done(request);
        dies(cora);
        return request;
    }

    @Test
    void whoGotTheNumberOfTheDeadHadNoPartInIt() {
        Request request = madeUpThenCoraDies();
        ICitizenData rowan = stage.newcomer(cora.getId(), "Rowan Hale");
        stage.sweep();
        stage.requests.requests.handIn(request, stage.player);
        assertEquals(0, count(rowan, RequestKind.RECONCILE));
        assertEquals(Optional.empty(), memory.recall(rowan, alex));
        assertEquals(1, count(bert, RequestKind.RECONCILE));
        assertEquals(Optional.empty(), other(bert, RequestKind.RECONCILE));
    }

    /** One of the two is dead, but the quarrel was still theirs. */
    @Test
    void theFriendWhoAskedDoesNotSpeakOfAQuarrelOfTheirOwn() {
        Request request = madeUpThenCoraDies();
        stage.sweep();
        stage.requests.requests.handIn(request, stage.player);
        assertEquals(Optional.empty(), memory.recall(anna, alex));
        assertEquals(Optional.of(RequestKind.RECONCILE), memory.recall(bert, alex));
    }

    @Test
    void whoIsBroughtBackBeforeTheThanksRemembersIt() {
        Request request = madeUpThenCoraDies();
        stage.newcomer(cora.getId(), "Rowan Hale");
        stage.sweep();
        ICitizenData back = stage.resurrected(9, "Cora Lane");
        stage.requests.requests.handIn(request, stage.player);
        assertEquals(1, count(back, RequestKind.RECONCILE));
        assertEquals(Optional.of("Cora Lane"), other(bert, RequestKind.RECONCILE));
    }

    /** Nobody took their number while they were in the grave: after it there is nothing to park. */
    @Test
    void whoGotTheNumberLongAfterHadNoPartInItEither() {
        Request request = madeUpThenCoraDies();
        stage.skipTime(6 * 24000);
        stage.sweep();
        ICitizenData rowan = stage.newcomer(cora.getId(), "Rowan Hale");
        stage.sweep();
        stage.requests.requests.handIn(request, stage.player);
        assertEquals(0, count(rowan, RequestKind.RECONCILE));
    }

    @Test
    void whoIsGoneForGoodIsForgotten() {
        help(anna, RequestKind.CHECK_ON, bert);
        dies(bert);
        stage.skipTime(6 * 24000);
        stage.sweep();
        assertFalse(saved().toString().contains("Bert"), saved().toString());
        assertEquals(1, saved().getCompound("players").size(), "Anna's alone");
        assertEquals(1, count(anna, RequestKind.CHECK_ON));
    }

    @Test
    void aDeletedColonyLeavesNothing() {
        help(anna, RequestKind.CHECK_ON, bert);
        stage.events.post(new ColonyDeleted(Stage.COLONY));
        assertTrue(saved().getCompound("players").isEmpty());
        assertEquals(0, count(anna, RequestKind.CHECK_ON));
    }

    @Test
    void theCommandTellsItAll() {
        assertEquals("Anna Reed remembers no help of yours", memory.describe(anna, alex));
        help(anna, RequestKind.CHECK_ON, bert);
        stage.passDays(4);
        assertEquals("Anna Reed remembers:\n check_on 1, one less in 10 days, with Bert Cole\n May greet you with it now", memory.describe(anna, alex));
        greeting(anna);
        assertTrue(memory.describe(anna, alex).endsWith("in 7 days"), memory.describe(anna, alex));
        assertTrue(memory.describe(bert, alex).contains("with Anna Reed, never says so"), memory.describe(bert, alex));
    }

    // They bring it up

    @ParameterizedTest
    @EnumSource(RequestKind.class)
    void theyGreetWithItInTheirOwnWords(RequestKind kind) {
        assertEquals("greet", greeting(anna), "nothing to remember");
        memory.set(anna, alex, kind, 1);
        assertEquals("request.memory." + kind.id(), greeting(anna));
        String line = new SetLineVoice(LineBook.bundled(), stage.personalities, stage.friendship, new Random(1))
                .line(anna, alex, "request.memory." + kind.id()).orElseThrow().toString();
        assertTrue(line.contains("hearthvalley.line.request.memory." + kind.id() + "."), line);
    }

    @Test
    void onlyInTheFirstTalkOfADayAndNotAgainForAWeek() {
        memory.set(anna, alex, RequestKind.BRING, 3);
        stage.dice(0.99);
        assertEquals("greet", greeting(anna));
        stage.dice(0);
        assertEquals("greet", greeting(anna), "the day's chance is gone, opening the menu again gives no other");
        stage.passDays(1);
        assertEquals("request.memory.bring", greeting(anna));
        for (int day = 0; day < HelpMemory.QUIET_DAYS - 1; day++) {
            stage.passDays(1);
            assertEquals("greet", greeting(anna));
        }
        stage.passDays(1);
        assertEquals("request.memory.bring", greeting(anna));
    }

    @Test
    void whoIsInTroubleSpeaksOfNothingElse() {
        memory.set(anna, alex, RequestKind.BRING, 3);
        when(anna.getSaturation()).thenReturn(1.0);
        assertEquals("greet", greeting(anna));
        when(anna.getSaturation()).thenReturn(20.0);
        assertEquals("request.memory.bring", greeting(anna), "the day's chance waited");
        memory.set(bert, alex, RequestKind.BRING, 3);
        stage.friendship.change(bert, alex, -40);
        assertEquals("greet", greeting(bert), "in a quarrel");
    }

    /** The lines are written for whoever asked: "that parcel from me". One who got the parcel keeps the count, but has no words for it. */
    @Test
    void whoOnlyHadAPartInItDoesNotSpeakAsIfTheyAsked() {
        help(anna, RequestKind.DELIVER, bert);
        assertEquals("request.memory.deliver", greeting(anna));
        assertEquals("greet", greeting(bert));
        help(cora, RequestKind.CHECK_ON, bert);
        assertEquals("greet", greeting(bert));
        help(bert, RequestKind.CHECK_ON, cora);
        assertEquals("request.memory.check_on", greeting(bert));
    }

    /** "We made up thanks to you": both who quarreled say so, not the friend who asked for them. */
    @Test
    void ofAQuarrelSpeakThoseWhoQuarreled() {
        help(anna, RequestKind.RECONCILE, bert, cora);
        assertEquals("greet", greeting(anna));
        assertEquals("request.memory.reconcile", greeting(bert));
        assertEquals("request.memory.reconcile", greeting(cora));
        ICitizenData dora = stage.citizens.get(3);
        ICitizenData emil = stage.citizens.get(4);
        help(dora, RequestKind.RECONCILE, emil);
        assertEquals("request.memory.reconcile", greeting(dora), "Dora asked for herself");
        assertEquals("request.memory.reconcile", greeting(emil));
    }

    @Test
    void aChildHasNoWordsForIt() {
        memory.set(anna, alex, RequestKind.BRING, 3);
        when(anna.isChild()).thenReturn(true);
        assertEquals("greet", greeting(anna));
    }

    /** The more help, the oftener; none, never. */
    @Test
    void theHigherTheCountTheOftener() {
        memory.set(anna, alex, RequestKind.BRING, 0);
        assertEquals("greet", greeting(anna));
        for (int count = 1; count <= HelpMemory.MOST; count++) {
            memory.set(anna, alex, RequestKind.BRING, count);
            stage.dice(HelpMemory.CHANCE * count + 0.001);
            assertEquals("greet", greeting(anna), "at " + count);
            stage.passDays(1);
            stage.dice(HelpMemory.CHANCE * count - 0.001);
            assertEquals("request.memory.bring", greeting(anna), "at " + count);
            stage.passDays(HelpMemory.QUIET_DAYS);
        }
    }

    @Test
    void ofSeveralKindsTheBetterRememberedComesUpMore() {
        List<String> said = new ArrayList<>();
        for (int draw = 0; draw < 4; draw++) {
            memory.set(anna, alex, RequestKind.BRING, 3);
            memory.set(anna, alex, RequestKind.HUNT, 1);
            int drawn = draw;
            Dice.use(new Random() {
                @Override
                public double nextDouble() {
                    return 0;
                }

                @Override
                public int nextInt(int bound) {
                    assertEquals(4, bound);
                    return drawn;
                }
            });
            said.add(greeting(anna).replace("request.memory.", ""));
            stage.passDays(HelpMemory.QUIET_DAYS);
        }
        assertEquals(List.of("bring", "bring", "bring", "hunt"), said);
    }
}
