package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenAddedModEvent.CitizenAddedSource;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.api.event.ColonyDeleted;
import me.bytefox.hearthvalley.calendar.PastHolidays;
import me.bytefox.hearthvalley.chronicle.Kind;
import me.bytefox.hearthvalley.chronicle.VillageChronicle.Handed;
import me.bytefox.hearthvalley.network.TalkMenuClose;
import me.bytefox.hearthvalley.network.TalkMenuOpen;
import me.bytefox.hearthvalley.network.TalkMenuState;
import me.bytefox.hearthvalley.recollection.Recollection;
import me.bytefox.hearthvalley.recollection.RecollectionData;
import me.bytefox.hearthvalley.recollection.Recollections;
import me.bytefox.hearthvalley.requests.RequestKind;
import me.bytefox.hearthvalley.talk.TalkMenu;
import me.bytefox.hearthvalley.talk.TalkMenuHooks;
import me.bytefox.hearthvalley.voice.Barks;
import me.bytefox.hearthvalley.voice.Catchphrases;
import me.bytefox.hearthvalley.voice.LineBook;
import me.bytefox.hearthvalley.voice.SetLineVoice;
import me.bytefox.hearthvalley.voice.Speech;
import me.bytefox.hearthvalley.voice.SpeechOutput;
import me.bytefox.hearthvalley.voice.Telling;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

/** What colonists remember aloud of what the chronicle has, when, and to whom (HV-132). */
class RecollectionScenariosTest {
    private static final int YEAR = 96;
    private static final UUID SAM = new UUID(0, 2);

    private Stage stage;
    private ICitizenData anna;
    private ICitizenData bert;
    private ICitizenData cora;
    private UUID alex;
    private Recollections past;

    /** An old village: nobody knows when its people came. No holiday today, nor on this day a year later. */
    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Anna Reed", "Bert Cole", "Cora Lind");
        anna = stage.citizens.get(0);
        bert = stage.citizens.get(1);
        cora = stage.citizens.get(2);
        alex = stage.player.getUUID();
        past = stage.parts.past.recollections;
        past.lines(occasion -> true);
        stage.raid(false);
        days(50);
        stage.bornToday();
        days(10);
        stage.dice(0);
    }

    @AfterEach
    void tearDown() {
        assertEquals(List.of(), stage.warnings);
        stage.close();
    }

    /** Calendar days go by, a game day each. */
    private void days(int days) {
        IntStream.range(0, days).forEach(day -> {
            stage.skipTime(24000);
            stage.calendar.next(stage.colony);
        });
        stage.chronicle.look(stage.colony);
    }

    private void wrote(Kind kind, UUID mayor, ICitizenData... people) {
        assertTrue(stage.chronicle.write(stage.colony, kind, java.util.Arrays.stream(people).map(one -> stage.chronicle.person(one).number()).toList(), mayor, 0));
    }

    private ICitizenData comes(int id, String name) {
        ICitizenData citizen = stage.newcomer(id, name);
        stage.chronicle.arrived(citizen, CitizenAddedSource.HIRED);
        stage.birthdays.setToday(citizen);
        return citizen;
    }

    private void dies(ICitizenData citizen) {
        stage.citizens.remove(citizen);
        stage.afterlife.died(citizen, stage.now());
        stage.sweep();
        stage.moods.clear();
        stage.chronicle.look(stage.colony);
    }

    private static final JsonObject WORDS = JsonParser.parseReader(new InputStreamReader(
            RecollectionScenariosTest.class.getResourceAsStream("/assets/hearthvalley/lang/en_us.json"), StandardCharsets.UTF_8)).getAsJsonObject();

    /** Whatever is remembered in these scenarios has a line, with a place for each name and no more. */
    private static String told(Recollection one) {
        String line = WORDS.get(LineBook.PREFIX + one.occasion() + ".grumbler.1").getAsString();
        assertEquals(one.names().size(), line.split("%\\d\\$s", -1).length - 1, line);
        return (one.occasion() + " " + String.join(", ", one.names())).strip();
    }

    private List<String> could(ICitizenData citizen, UUID player) {
        return past.all(citizen, player).stream().map(RecollectionScenariosTest::told).toList();
    }

    private String greets(ICitizenData citizen) {
        TalkMenu.Answer answer = stage.talk.open(stage.player, citizen);
        answer.telling().begins();
        answer.telling().ended(true);
        return (answer.occasion() + " " + java.util.Arrays.stream(answer.args()).map(Object::toString).collect(Collectors.joining(", "))).strip();
    }

    private void tells(ICitizenData citizen, Recollection one) {
        Telling telling = past.telling(citizen, one);
        telling.begins();
        telling.ended(true);
    }

    private boolean inPassing(ICitizenData citizen, String occasion) {
        return past.inPassing(citizen, alex, occasion).isPresent();
    }

    @Test
    void aYearLaterForAWeek() {
        wrote(Kind.HELPED, null, anna, bert);
        days(YEAR - 1);
        assertEquals(List.of(), could(anna, alex));
        days(1);
        assertEquals(List.of("past.year.helped Bert Cole"), could(anna, alex));
        assertEquals(List.of("past.year.was_helped Anna Reed"), could(bert, alex));
        assertEquals(List.of(), could(cora, alex), "it wasn't Cora");
        days(6);
        assertEquals(1, could(anna, alex).size());
        days(1);
        assertEquals(List.of(), could(anna, alex));
        days(YEAR - 7);
        assertEquals(List.of(), could(anna, alex), "two years ago isn't a year ago");
    }

    @Test
    void whenTheSameHappensToAnother() {
        ICitizenData dora = comes(4, "Dora Finch");
        days(23);
        ICitizenData evan = comes(5, "Evan Moss");
        assertEquals(List.of(), could(dora, alex), "she is new herself");
        days(1);
        assertEquals(List.of("past.like.arrived"), could(dora, alex));
        assertEquals(List.of(), could(evan, alex));
        assertEquals(List.of(), could(anna, alex), "nobody knows when she came");
        days(1);
        assertEquals(List.of(), could(dora, alex), "that was two days ago");
    }

    @Test
    void inAVillagesFirstYearThereIsNoYearAgo() {
        wrote(Kind.FAIR, null, anna);
        for (int day = 0; day < YEAR - 60 - 1; day++) {
            days(1);
            assertEquals(List.of(), could(anna, alex));
        }
    }

    @Test
    void theFirstSettlersFoundedItOnce() {
        stage.events.post(new ColonyDeleted(Stage.COLONY));
        stage.citizens.clear();
        stage.chronicle.founded(stage.colony);
        ICitizenData first = stage.newcomer(1, "Finn Hall");
        stage.chronicle.arrived(first, CitizenAddedSource.INITIAL);
        days(YEAR + 1);
        assertEquals(List.of("past.year.founded"), could(first, alex));
    }

    @Test
    void theOtherOneHasToBeThere() {
        wrote(Kind.RECONCILED, alex, anna, bert);
        days(YEAR);
        assertEquals(List.of("past.year.reconciled Bert Cole"), could(anna, alex));
        dies(bert);
        assertEquals(List.of(), could(anna, alex));
        ICitizenData stranger = comes(2, "Bert Cole");
        assertEquals(List.of(), could(anna, alex), "another of the name");
        assertEquals(List.of(), could(stranger, alex), "the number of the dead one, not their past");
    }

    @Test
    void whoIsBackRemembersWhatWasBefore() {
        wrote(Kind.TOURNAMENT, null, bert);
        wrote(Kind.HELPED, null, anna, bert);
        days(YEAR - 1);
        dies(bert);
        days(1);
        ICitizenData back = stage.resurrected(9, "Bert Cole");
        assertEquals(List.of("past.year.tournament", "past.year.was_helped Anna Reed"), could(back, alex));
        assertEquals(List.of("past.year.helped Bert Cole"), could(anna, alex));
        days(YEAR);
        assertEquals(List.of("past.year.returned"), could(back, alex), "nobody speaks of their own death");
    }

    @Test
    void thoseWhoFellOutSinceDontSpeakOfPeace() {
        wrote(Kind.QUARREL, null, anna, bert);
        wrote(Kind.RECONCILED, alex, anna, bert);
        days(YEAR);
        assertEquals(List.of("past.year.reconciled Bert Cole"), could(anna, alex));
        wrote(Kind.QUARREL, null, bert, anna);
        assertEquals(List.of(), could(anna, alex));
    }

    @Test
    void aParentRemembersABirthAndAChildNothing() {
        ICitizenData child = stage.newcomer(4, "Tim Reed");
        when(child.isChild()).thenReturn(true);
        stage.chronicle.look(stage.colony);
        wrote(Kind.BORN, null, child, anna);
        wrote(Kind.HELPED, null, child, bert);
        days(YEAR);
        assertEquals(List.of("past.year.born Tim Reed"), could(anna, alex));
        assertEquals("greet", greets(child));
        assertEquals(false, inPassing(child, "bark.day"));
        when(child.isChild()).thenReturn(false);
        days(1);
        assertEquals(List.of("past.year.helped Bert Cole"), could(child, alex), "not their own birth");
    }

    @Test
    void whatIsBetweenTwoIsToldToNobodyElse() {
        stage.member(SAM, IPermissions.OFFICER_RANK_ID);
        stage.friendship.change(anna, alex, 80);
        wrote(Kind.DEFENDED, SAM, anna);
        days(YEAR);
        assertEquals(List.of("past.year.best_friend"), could(anna, alex));
        assertEquals(List.of("past.year.defended"), could(anna, SAM));
        assertEquals("past.year.defended", told(past.inTalk(anna, SAM).orElseThrow()));
    }

    /** decision-80: what they still thank the mayor for has its own lines. */
    @Test
    void whatTheyThankForIsNotRememberedToo() {
        wrote(Kind.HARD_REQUEST, alex, anna);
        wrote(Kind.RECONCILED, alex, anna, bert);
        days(YEAR);
        assertEquals(List.of("past.year.hard_request", "past.year.reconciled Bert Cole"), could(anna, alex));
        stage.requests.memory.set(anna, alex, RequestKind.HUNT, 1);
        assertEquals(List.of("past.year.reconciled Bert Cole"), could(anna, alex));
        stage.requests.memory.set(anna, alex, RequestKind.RECONCILE, 1);
        assertEquals(List.of(), could(anna, alex));
        assertTrue(greets(anna).startsWith("request.memory."));
    }

    @Test
    void oneADayInAVillageAndEachThingOnce() {
        wrote(Kind.HELPED, null, anna, bert);
        wrote(Kind.FAIR, null, cora);
        days(YEAR);
        assertEquals("past.year.helped Bert Cole", greets(anna));
        assertEquals("greet", greets(anna));
        assertEquals("greet", greets(bert), "one a day");
        restart();
        assertEquals("greet", greets(cora), "nor after a restart");
        assertEquals(false, inPassing(bert, "bark.day"));
        days(1);
        assertEquals("greet", greets(anna), "she has told it");
        assertEquals("greet", greets(bert), "the village has heard of that help");
        assertEquals("past.year.fair", greets(cora));
    }

    private void restart() {
        past.attach(RecollectionData.factory().deserializer().apply(stage.saved().get(RecollectionData.NAME), RegistryAccess.EMPTY));
    }

    @Test
    void whoHasToldSomethingIsQuietForASeason() {
        wrote(Kind.FAIR, null, anna);
        days(3);
        wrote(Kind.TOURNAMENT, null, anna);
        days(YEAR - 3);
        assertEquals("past.year.fair", greets(anna));
        days(3);
        assertEquals(List.of("past.year.tournament"), could(anna, alex), "the fair has been told of, within its week still");
        assertEquals(false, inPassing(anna, "bark.day"));
    }

    @Test
    void whatIsNewWithThemRemindsThemOfNothing() {
        wrote(Kind.RECONCILED, null, anna, bert);
        days(30);
        wrote(Kind.RECONCILED, null, anna, cora);
        assertEquals(List.of(), could(anna, alex), "it is her own peace again");
        days(5);
        ICitizenData dora = comes(4, "Dora Finch");
        wrote(Kind.RECONCILED, null, bert, dora);
        assertEquals(List.of("past.like.reconciled Bert Cole"), could(anna, alex), "the one with Cora is too fresh");
    }

    @Test
    void oneTryADayInATalk() {
        wrote(Kind.FAIR, null, anna);
        days(YEAR);
        stage.dice(0.9);
        assertEquals("greet", greets(anna));
        stage.dice(0);
        assertEquals("greet", greets(anna));
        days(1);
        assertEquals("past.year.fair", greets(anna));
    }

    @Test
    void notInARaidNorInGriefNorBeforeWhatMatters() {
        wrote(Kind.FAIR, null, anna);
        days(YEAR);
        stage.raid(true);
        assertEquals(false, inPassing(anna, "bark.day"));
        assertEquals(Optional.empty(), past.inTalk(anna, alex));
        stage.raid(false);
        assertEquals(true, inPassing(anna, "bark.day"));
        for (String first : List.of("bark.sick", "bark.hungry", "bark.homeless", "bark.cold", "birthday.bark", "bark.mood.panic", "bark.mood.grief",
                "bark.mood.worry", "bark.mood.gloom", "holiday.fair")) {
            assertEquals(false, inPassing(anna, first), first);
        }
        stage.grief.mourn(anna, bert, 3);
        assertEquals(false, inPassing(anna, "bark.day"));
        assertEquals(Optional.empty(), past.inTalk(anna, alex));
        assertTrue(inPassingOf(cora), "the others don't mourn");
        stage.moods.raise(stage.colony, "death", List.of("Bert Cole"), Set.of());
        assertEquals(false, inPassingOf(cora));
    }

    private boolean inPassingOf(ICitizenData citizen) {
        if (could(citizen, alex).isEmpty()) {
            wrote(Kind.ARRIVED, null, citizen);
            days(YEAR);
        }
        return inPassing(citizen, "bark.day");
    }

    @Test
    void notOnTheirBirthdayNorToAStranger() {
        wrote(Kind.FAIR, null, anna);
        days(YEAR);
        assertEquals(Optional.empty(), past.inTalk(anna, new UUID(0, 77)));
        stage.birthdays.setToday(anna);
        assertEquals(Optional.empty(), past.inTalk(anna, alex));
    }

    /** Anna became the mayor's best friend a year ago. */
    private void aYearAfterBestFriends() {
        stage.friendship.change(anna, alex, 80);
        days(YEAR);
        stage.moods.clear();
        assertEquals(List.of("past.year.best_friend"), could(anna, alex));
    }

    @Test
    void whoIsNoLongerABestFriendDoesNotSayTheyAre() {
        aYearAfterBestFriends();
        stage.friendship.change(anna, alex, -1);
        assertEquals(List.of(), could(anna, alex));
        assertEquals(false, inPassing(anna, "bark.mood.pride"));
        assertEquals("greet", greets(anna));
        stage.friendship.change(anna, alex, 1);
        assertEquals(true, inPassing(anna, "bark.mood.pride"), "friends as before");
    }

    /** The village's joy comes before a grudge in what a word in passing is about. */
    @ParameterizedTest
    @ValueSource(strings = {"bark.mood.joy.birth", "bark.mood.pride", "bark.mood.relief", "bark.day"})
    void whoBearsAGrudgeRemembersNothingInPassing(String occasion) {
        wrote(Kind.FAIR, null, anna);
        days(YEAR);
        stage.friendship.change(anna, alex, -19);
        assertEquals(true, inPassing(anna, occasion), "only cool");
        stage.friendship.change(anna, alex, -1);
        assertEquals(false, inPassing(anna, occasion));
        stage.member(SAM, IPermissions.OFFICER_RANK_ID);
        assertTrue(past.inPassing(anna, SAM, occasion).isPresent(), "no grudge against Sam");
    }

    @Test
    void whatIsYetToComeRemindsNobody() {
        ICitizenData dora = comes(4, "Dora Finch");
        days(30);
        comes(5, "Evan Moss");
        assertEquals(List.of("past.like.arrived"), could(dora, alex));
        // The date is set back a few days.
        int day = stage.calendar.date(Stage.COLONY).orElseThrow().day();
        stage.calendar.set(stage.colony, 3, 14);
        assertEquals(day - 4, stage.calendar.date(Stage.COLONY).orElseThrow().day());
        assertEquals(List.of(), could(dora, alex));
    }

    // What else reminds them

    @Test
    void anotherBirthRemindsAParentOfTheirs() {
        ICitizenData tim = stage.newcomer(4, "Tim Reed");
        wrote(Kind.BORN, null, tim, anna);
        days(24);
        assertEquals(List.of(), could(anna, alex));
        wrote(Kind.BORN, null, stage.newcomer(5, "Una Cole"), bert);
        assertEquals(List.of("past.like.born Tim Reed"), could(anna, alex));
    }

    @ParameterizedTest
    @CsvSource({"GREW_UP, past.like.grew_up", "RETURNED, past.like.returned"})
    void theSameWithAnotherRemindsThem(Kind kind, String told) {
        wrote(kind, null, anna);
        days(24);
        assertEquals(List.of(), could(anna, alex));
        wrote(kind, null, bert);
        assertEquals(List.of(told), could(anna, alex));
    }

    @Test
    void aYearAfterTheyGrewUp() {
        wrote(Kind.GREW_UP, null, anna);
        days(YEAR);
        assertEquals(List.of("past.year.grew_up"), could(anna, alex));
    }

    @Test
    void oneWordInPassingOfTen() {
        wrote(Kind.FAIR, null, anna);
        days(YEAR);
        stage.dice(0.099);
        assertEquals(true, inPassing(anna, "bark.day"));
        stage.dice(0.1);
        assertEquals(false, inPassing(anna, "bark.day"));
    }

    @Test
    void withoutLinesNothingIsSaid() {
        wrote(Kind.FAIR, null, anna);
        days(YEAR);
        past.lines(occasion -> false);
        assertEquals("greet", greets(anna));
    }

    private void won(ICitizenData champion) {
        PastHolidays.record(stage.calendar, stage.colony, "tournament", "tournament.winner", champion.getName());
    }

    @Test
    void onAHolidayTheySpeakOfTheLastOne() {
        // The tournament is on the twentieth of summer.
        days(YEAR);
        stage.calendar.set(stage.colony, 1, 20);
        assertEquals("tournament", stage.calendar.holiday(Stage.COLONY).orElseThrow().id());
        won(bert);
        ICitizenData dora = comes(4, "Dora Finch");
        days(YEAR);
        assertEquals("tournament", stage.calendar.holiday(Stage.COLONY).orElseThrow().id());
        assertEquals(List.of("past.holiday.tournament Bert Cole"), could(anna, alex));
        assertEquals(List.of(), could(bert, alex), "his own isn't told as another's");
        assertEquals(List.of("past.holiday.tournament Bert Cole", "past.year.arrived"), could(dora, alex));
        assertEquals("past.holiday.tournament Bert Cole", greets(anna));
        days(1);
        assertEquals(List.of(), could(cora, alex));
        ICitizenData evan = comes(5, "Evan Moss");
        assertEquals(List.of(), could(evan, alex));
    }

    /** Each holiday by what its evening writes; a mayor's name, a trade and a present are nobody of the village. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "0 | 1  | founding      | founding.craft        | Bert Cole,Cora Lind,Alex   | Bert Cole, Cora Lind",
            "0 | 1  | founding      | founding.year         | 3,2                        | ",
            "0 | 6  | flowers       | flowers.peace         | Bert Cole,Cora Lind,Alex   | Bert Cole, Cora Lind",
            "1 | 1  | fair          | fair.won              | Bert Cole,miner,kind,Alex  | Bert Cole",
            "1 | 1  | fair          | fair.alone            | Bert Cole,miner,kind,Alex  | Bert Cole",
            "1 | 1  | fair          | fair.master           | Bert Cole,miner            | Bert Cole",
            "2 | 11 | harvest       | harvest.shared        | Bert Cole,Cora Lind,Alex   | Bert Cole, Cora Lind",
            "2 | 22 | remembrance   | remembrance.lit       | Dead One,Alex              | Dead One",
            "2 | 22 | remembrance   | remembrance.lit       | Bert Cole,Alex             | ",
            "3 | 6  | gift_exchange | gift_exchange.found   | Bert Cole,Alex,item        | Bert Cole"})
    void whatEachHolidayIsRememberedFor(int season, int day, String holiday, String event, String names, String told) {
        // The Night of Remembrance is kept once somebody has died.
        dies(stage.newcomer(9, "Dead One"));
        days(YEAR);
        stage.calendar.set(stage.colony, season, day);
        PastHolidays.record(stage.calendar, stage.colony, holiday, event, names.split(","));
        days(YEAR);
        assertEquals(holiday, stage.calendar.holiday(Stage.COLONY).orElseThrow().id());
        assertEquals(told == null ? List.of() : List.of("past.holiday." + holiday + " " + told), could(anna, alex));
    }

    @Test
    void whoCameLaterWasNotAtTheLastHoliday() {
        days(YEAR);
        stage.calendar.set(stage.colony, 1, 20);
        won(bert);
        days(1);
        ICitizenData dora = comes(4, "Dora Finch");
        days(YEAR - 1);
        assertEquals(List.of(), could(dora, alex));
        assertEquals(1, could(anna, alex).size());
        dies(bert);
        assertEquals(List.of(), could(anna, alex), "the champion is dead");
    }

    /** The chronicle takes back a day's earlier handings (decision-116): what is written after them moves up. */
    @Test
    void handingTheChronicleOverChangesNothingOfWhatIsRememberedOrTold() {
        handedAround(() -> {
            wrote(Kind.HELPED, null, anna, bert);
            wrote(Kind.FAIR, null, anna);
        });
        days(YEAR);
        assertEquals(List.of("past.year.helped Bert Cole", "past.year.fair"), could(anna, alex));
        tells(anna, past.all(anna, alex).getFirst());
        handedAround(() -> wrote(Kind.TOURNAMENT, null, cora));
        assertEquals(List.of("past.year.fair"), could(anna, alex), "told is told, and the other one isn't");
        assertEquals(List.of("past.year.was_helped Anna Reed"), could(bert, alex));
    }

    /** To Bert, to Cora and back within a day; all this is taken back. */
    private void handedAround(Runnable meanwhile) {
        int entries = stage.chronicle.since(Stage.COLONY, 0).size();
        assertEquals(Handed.DONE, stage.chronicle.hand(stage.colony, bert));
        assertEquals(entries + 1, stage.chronicle.since(Stage.COLONY, 0).size());
        meanwhile.run();
        int written = stage.chronicle.since(Stage.COLONY, 0).size();
        assertEquals(Handed.DONE, stage.chronicle.hand(stage.colony, cora));
        assertEquals(Handed.DONE, stage.chronicle.hand(stage.colony, anna));
        assertEquals(written - 1, stage.chronicle.since(Stage.COLONY, 0).size());
    }

    /** The champion died or was gone without a death, and a newcomer has their name. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aNewcomerIsNotTakenForTheHeroOfTheLastHoliday(boolean died) {
        days(YEAR);
        stage.calendar.set(stage.colony, 1, 20);
        won(bert);
        if (died) {
            dies(bert);
        } else {
            stage.citizens.remove(bert);
        }
        days(10);
        comes(4, "Bert Cole");
        days(YEAR - 10);
        assertEquals("tournament", stage.calendar.holiday(Stage.COLONY).orElseThrow().id());
        assertEquals(List.of(), could(anna, alex));
    }

    @Test
    void theVillageGoneNothingIsKept() {
        wrote(Kind.FAIR, null, anna);
        days(YEAR);
        greets(anna);
        assertTrue(stage.saved().get(RecollectionData.NAME).toString().contains(Stage.COLONY.toString()));
        stage.events.post(new ColonyDeleted(Stage.COLONY));
        assertEquals(false, stage.saved().get(RecollectionData.NAME).toString().contains(Stage.COLONY.toString()));
    }

    // Over their heads

    private final List<String> said = new ArrayList<>();

    private Barks barks(Set<String> lines) {
        Speech speech = new Speech(new SetLineVoice(new LineBook(lines), stage.personalities, stage.friendship, Dice.random()), new SpeechOutput() {
            @Override
            public void typing(ICitizenData citizen, Collection<ServerPlayer> audience, boolean on) {
            }

            @Override
            public void line(ICitizenData citizen, Collection<ServerPlayer> audience, Component line, boolean personal) {
                said.add(citizen.getName() + ": " + line.getString());
            }
        }, stage.pacer, stage.events);
        Barks barks = new Barks(speech, stage.friendship, () -> Barks.Frequency.NORMAL, () -> Catchphrases.NONE);
        barks.past(stage.parts.past::inPassing);
        return barks;
    }

    private static void stand(ICitizenData citizen, BlockPos at) {
        AbstractEntityCitizen body = mock(AbstractEntityCitizen.class);
        when(body.isAlive()).thenReturn(true);
        when(body.blockPosition()).thenReturn(at);
        when(citizen.getEntity()).thenReturn(Optional.of(body));
    }

    private void walk(Barks barks, int ticks) throws InterruptedException {
        for (int i = 0; i < ticks; i++) {
            barks.tick(stage.server());
            stage.runTicks(1);
        }
    }

    @Test
    void passingByOneOfThemRemembersInsteadOfTheWeather() throws InterruptedException {
        wrote(Kind.FAIR, null, anna);
        wrote(Kind.TOURNAMENT, null, bert);
        days(YEAR);
        Barks barks = barks(Set.of("hearthvalley.line.past.year.fair.1", "hearthvalley.line.past.year.tournament.1", "hearthvalley.line.bark.1"));
        walk(barks, 100);
        assertEquals(List.of(), said, "nobody is near");
        stand(anna, new BlockPos(3, 0, 0));
        walk(barks, 300);
        assertEquals(List.of("Anna Reed: hearthvalley.line.past.year.fair.1"), said);
        when(anna.getEntity()).thenReturn(Optional.empty());
        stand(bert, new BlockPos(3, 0, 0));
        walk(barks, 600);
        assertEquals(List.of("Anna Reed: hearthvalley.line.past.year.fair.1", "Bert Cole: hearthvalley.line.bark.1"), said);
    }

    private String saved() {
        return stage.saved().get(RecollectionData.NAME).toString();
    }

    /** Anna begins to speak of the fair she won a year ago, over her head, and Bert has something to remember too. */
    private Recollection annaBegins() {
        wrote(Kind.FAIR, null, anna);
        wrote(Kind.TOURNAMENT, null, bert);
        days(YEAR);
        Recollection one = past.inPassing(anna, alex, "bark.day").orElseThrow();
        assertEquals(true, inPassing(bert, "bark.day"), "chosen isn't begun");
        assertTrue(stage.parts.talks.barks.say(anna, stage.player, stage.parts.past.remark(anna, one)));
        return one;
    }

    private long heard() {
        return stage.spoken.stream().filter(line -> line.contains(".past.")).count();
    }

    @Test
    void nobodyBeginsAnotherWhileOneIsTyped() throws InterruptedException {
        Recollection one = annaBegins();
        assertEquals(false, inPassing(anna, "bark.day"));
        assertEquals(false, inPassing(bert, "bark.day"));
        assertEquals(Optional.empty(), past.inTalk(bert, alex));
        assertEquals(false, saved().contains(one.mark()), "it counts once it shows");
        stage.runTicks(200);
        assertEquals(1, heard());
        assertTrue(saved().contains(one.mark()));
        assertEquals(false, inPassing(bert, "bark.day"), "one a day");
        days(1);
        assertEquals(List.of(), could(anna, alex), "each thing once");
        assertEquals(true, inPassing(bert, "bark.day"));
    }

    @Test
    void anInterruptedOneWasNotTold() throws InterruptedException {
        Recollection one = annaBegins();
        stage.speech.say(anna, alex, "gift.love");
        stage.runTicks(200);
        assertEquals(List.of("Anna Reed"), stage.stopped);
        assertEquals(0, heard());
        assertEquals(false, saved().contains(one.mark()));
        assertEquals(true, inPassing(anna, "bark.day"), "it may still be heard");
        assertEquals(true, inPassing(bert, "bark.day"));
    }

    @Test
    void whoIsGoneBeforeItShowsHasNotToldIt() throws InterruptedException {
        annaBegins();
        stage.citizens.remove(anna);
        stage.runTicks(200);
        assertEquals(0, heard());
        assertEquals(true, inPassing(bert, "bark.day"));
    }

    @Test
    void theVillageGoneMeanwhileNothingIsTold() throws InterruptedException {
        Recollection one = annaBegins();
        stage.events.post(new ColonyDeleted(Stage.COLONY));
        stage.runTicks(200);
        assertEquals(false, saved().contains(one.mark()));
    }

    @Test
    void aRestartLetsGoOfWhatWasBeingTyped() {
        annaBegins();
        stage.pacer.clear();
        restart();
        assertEquals(true, inPassing(bert, "bark.day"));
    }

    @Test
    void whoIsBusyBeginsNothing() {
        wrote(Kind.FAIR, null, anna);
        days(YEAR);
        stage.speech.say(anna, alex, "gift.love");
        Recollection one = past.inPassing(anna, alex, "bark.day").orElseThrow();
        assertEquals(false, stage.parts.talks.barks.say(anna, stage.player, stage.parts.past.remark(anna, one)));
        assertEquals(true, inPassing(anna, "bark.day"));
    }

    // In the talk menu

    /** Anna opens a talk with the fair; the menu closes before her words come, or doesn't. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void inATalkItCountsOnceTheMenuShowsIt(boolean closed) throws InterruptedException {
        wrote(Kind.FAIR, null, anna);
        wrote(Kind.TOURNAMENT, null, bert);
        days(YEAR);
        AbstractEntityCitizen body = mock(AbstractEntityCitizen.class, RETURNS_DEEP_STUBS);
        when(anna.getEntity()).thenReturn(Optional.of(body));
        IPayloadContext context = mock(IPayloadContext.class);
        when(context.player()).thenReturn(stage.player);
        TalkMenuHooks menu = TalkMenuHooks.create(stage.talk, stage.parts.voices.voice, stage.pacer);
        try (MockedStatic<PacketDistributor> packets = mockStatic(PacketDistributor.class)) {
            List<String> lines = new ArrayList<>();
            packets.when(() -> PacketDistributor.sendToPlayer(any(), any())).thenAnswer(call -> {
                lines.add(((TalkMenuState) call.getArgument(1)).line().toString());
                return null;
            });
            menu.open(new TalkMenuOpen(Stage.COLONY_ID, 1), context);
            assertEquals(false, inPassing(bert, "bark.day"), "nobody begins another");
            assertEquals(false, saved().contains(":fair:"));
            if (closed) {
                menu.close(new TalkMenuClose(Stage.COLONY_ID, 1), context);
            }
            stage.runTicks(30);
            assertTrue(lines.getLast().contains("past.year.fair"), lines.toString());
        }
        assertEquals(!closed, saved().contains(":fair:"));
        assertEquals(closed, inPassing(bert, "bark.day"));
        days(1);
        assertEquals(closed ? 1 : 0, could(anna, alex).size());
    }
}
