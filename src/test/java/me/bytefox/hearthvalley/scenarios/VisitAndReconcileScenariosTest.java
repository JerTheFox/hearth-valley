package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.colony.permissions.Rank;
import com.mojang.authlib.GameProfile;
import me.bytefox.hearthvalley.api.event.RequestClosed;
import me.bytefox.hearthvalley.gifts.Taste;
import me.bytefox.hearthvalley.requests.Answer;
import me.bytefox.hearthvalley.requests.Difficulty;
import me.bytefox.hearthvalley.requests.Errand;
import me.bytefox.hearthvalley.requests.Progress;
import me.bytefox.hearthvalley.requests.Request;
import me.bytefox.hearthvalley.requests.RequestData;
import me.bytefox.hearthvalley.requests.RequestKind;
import me.bytefox.hearthvalley.requests.RequestState;
import me.bytefox.hearthvalley.requests.RequestTalk.Reply;
import me.bytefox.hearthvalley.requests.WindowEntry;
import me.bytefox.hearthvalley.requests.WindowEntry.Mark;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** "Check on Bert for me" and "help us make up", from the morning they are asked to the thanks (HV-78). */
class VisitAndReconcileScenariosTest {
    private static final List<Answer> ALL = List.of(Answer.LISTEN, Answer.JOKE, Answer.PLAIN);

    private Stage stage;
    private ICitizenData anna;
    private ICitizenData bert;
    private ICitizenData cora;
    private ICitizenData dora;
    private ServerPlayer sam;
    private final List<RequestClosed> closed = new ArrayList<>();

    @BeforeEach
    void open() throws ReflectiveOperationException {
        open("Anna", "Bert", "Cora", "Dora");
    }

    private void open(String... names) throws ReflectiveOperationException {
        if (stage != null) {
            stage.close();
        }
        stage = new Stage(names);
        anna = stage.citizens.get(0);
        bert = stage.citizens.get(1);
        cora = names.length > 2 ? stage.citizens.get(2) : null;
        dora = names.length > 3 ? stage.citizens.get(3) : null;
        // Anna is won over by a joke, Bert by a calm ear.
        stage.personalities.setArchetype(anna, "joker");
        stage.personalities.setArchetype(bert, "caring");
        for (ICitizenData other : stage.citizens.subList(2, names.length)) {
            stage.personalities.setArchetype(other, "optimist");
        }
        stage.events.on(RequestClosed.class, closed::add);
        sam = mock(ServerPlayer.class, RETURNS_DEEP_STUBS);
        UUID id = new UUID(0, 2);
        when(sam.getUUID()).thenReturn(id);
        when(sam.getGameProfile()).thenReturn(new GameProfile(id, "Sam"));
        ServerLevel level = stage.level();
        when(sam.level()).thenReturn(level);
        when(sam.serverLevel()).thenReturn(level);
        when(stage.colony.getPermissions().getRank(sam)).thenReturn(new Rank(IPermissions.FRIEND_RANK_ID, "Friend", false));
        stage.member(id, IPermissions.FRIEND_RANK_ID);
        stage.others.add(sam);
    }

    @AfterEach
    void close() {
        assertEquals(List.of(), stage.warnings);
        stage.close();
    }

    private Errand errand(String kind) {
        return stage.requests.errands.get(kind);
    }

    private Request visit() {
        return stage.requests.requests.ask(anna, errand("check_on"), Difficulty.EASY).orElseThrow();
    }

    /** Whom the request is to see. */
    private int whom(Request request) {
        return progress(request).people().getFirst().citizen();
    }

    /** Anna asks to check on Bert: a player had to do with the others today. */
    private Request visitBert() {
        for (ICitizenData other : stage.citizens) {
            if (other != anna && other != bert) {
                stage.friendship.change(other, new UUID(0, 9), 1);
            }
        }
        Request request = visit();
        assertEquals(bert.getId(), whom(request));
        return request;
    }

    private Request reconcile(ICitizenData author) {
        return stage.requests.requests.ask(author, errand("reconcile"), Difficulty.MEDIUM).orElseThrow();
    }

    private Request quarrel(ICitizenData author) {
        stage.bonds.nudge(anna, bert, -50);
        return reconcile(author);
    }

    private Request take(ServerPlayer player, Request request) {
        stage.requests.talk.answer(player, request.id(), Answer.TAKE);
        assertEquals(RequestState.TAKEN, request.state());
        return request;
    }

    private Reply answer(ServerPlayer player, Request request, ICitizenData to, Answer answer) {
        return stage.requests.talk.answer(player, request.id(), to.getId(), answer);
    }

    private static String said(net.minecraft.network.chat.Component words) {
        return ((TranslatableContents) words.getContents()).getKey().replace("hearthvalley.line.request.", "")
                .replaceAll("(\\.(cheerful|grumpy|quiet|chatty|joker|caring|optimist|chatterbox))?\\.\\d+(\\.f)?$", "");
    }

    private WindowEntry sees(ServerPlayer player, ICitizenData citizen) {
        return WindowEntry.of(stage.requests.talk.entries(citizen), player.getUUID());
    }

    private Progress progress(Request request) {
        return stage.requests.requests.errand(request).progress(request);
    }

    private void restart() {
        CompoundTag saved = stage.requestData.save(new CompoundTag(), RegistryAccess.EMPTY);
        stage.requests.requests.attach(RequestData.factory().deserializer().apply(saved, RegistryAccess.EMPTY));
    }

    private void day(ServerPlayer... players) {
        for (ServerPlayer player : players) {
            stage.requests.days.stayed(player, stage.calendarTable.nearTicks());
        }
        stage.nextDay();
    }

    // Asked by themselves

    @Test
    void bothKindsComeInTheMorningByThemselves() {
        Set<String> expected = Set.of("check_on", "reconcile");
        Set<String> kinds = new HashSet<>();
        // The dice are real: long enough for the rarer of the two.
        for (int i = 0; i < 60 || i < 1000 && !kinds.containsAll(expected); i++) {
            if (stage.bonds.rapport(anna, bert) > -40) {
                stage.bonds.nudge(anna, bert, -40 - stage.bonds.rapport(anna, bert));
            }
            day(stage.player);
            stage.requests.days.check();
            stage.requests.requests.in(Stage.COLONY).forEach(request -> kinds.add(request.kind()));
        }
        assertTrue(kinds.containsAll(expected), "" + kinds);
    }

    // Check on somebody

    @Test
    void theOneWhoNeedsCompanyMostIsAskedAbout() {
        when(cora.getCitizenDiseaseHandler().isSick()).thenReturn(true);
        stage.grief.mourn(dora, bert, 3);
        assertEquals(cora.getId(), whom(visit()), "the sick first");
        Request next = stage.requests.requests.ask(bert, errand("check_on"), Difficulty.EASY).orElseThrow();
        assertEquals(dora.getId(), whom(next), "then those in mourning, and nobody twice");
    }

    @Test
    void theLonelyComeBeforeTheRest() {
        for (int i = 0; i < 30; i++) {
            stage.nextDay();
        }
        stage.bonds.nudge(anna, bert, 60);
        stage.bonds.nudge(cora, bert, 60);
        assertTrue(stage.loneliness.isLonely(dora));
        assertFalse(stage.loneliness.isLonely(bert));
        assertEquals(dora.getId(), whom(visit()));
    }

    @Test
    void nobodyIsAskedAboutWhomAPlayerSawToday() {
        stage.friendship.talked(bert, sam.getUUID());
        stage.friendship.talked(cora, stage.player.getUUID());
        assertEquals(dora.getId(), whom(visit()));
        stage.friendship.talked(dora, sam.getUUID());
        assertEquals(anna.getId(), whom(stage.requests.requests.ask(bert, errand("check_on"), Difficulty.EASY).orElseThrow()));
        stage.friendship.talked(anna, sam.getUUID());
        assertFalse(errand("check_on").possible(cora, Difficulty.EASY));
    }

    @Test
    void neitherAChildNorTheAuthorIsVisited() throws ReflectiveOperationException {
        open("Anna", "Bert");
        when(bert.isChild()).thenReturn(true);
        assertFalse(errand("check_on").possible(anna, Difficulty.EASY));
        when(bert.isChild()).thenReturn(false);
        assertEquals(bert.getId(), whom(visit()), "two are enough");
    }

    @Test
    void theVisitIsMadeInTheirOwnWindow() {
        Request request = visitBert();
        assertEquals("hearthvalley.request.need.who", sees(stage.player, anna).need().orElseThrow().key());
        assertNull(sees(stage.player, bert), "nothing to see before it is taken");
        take(stage.player, request);
        stage.requestsShown.clear();
        WindowEntry entry = sees(stage.player, bert);
        assertEquals(Mark.TAKEN, entry.mark());
        assertEquals("met.check_on", said(entry.words()));
        assertEquals(List.of(Answer.OK), entry.answers());
        assertTrue(entry.tells());
        assertNull(sees(sam, bert), "it is its taker's alone");

        answer(sam, request, bert, Answer.SHOWN);
        assertEquals(RequestState.TAKEN, request.state());
        answer(stage.player, request, bert, Answer.SHOWN);
        assertEquals(RequestState.DONE, request.state());
        assertTrue(stage.requestsShown.contains(bert.getId()), "the mark goes at once");
        assertNull(sees(stage.player, bert));
        assertEquals(Mark.READY, sees(stage.player, anna).mark());
        stage.requests.talk.answer(stage.player, request.id(), Answer.SHOWN);
        assertEquals(RequestState.HANDED_IN, request.state());
        assertEquals(5, stage.friendship.rapport(anna, stage.player.getUUID()));
    }

    @Test
    void anyTopicOfTheTalkMenuIsAVisitButOnlyAfterItIsTaken() {
        Request request = visitBert();
        stage.talk.answer(stage.player, bert, "how");
        assertEquals(RequestState.FREE, request.state(), "before the promise");
        take(stage.player, request);
        stage.talk.answer(sam, bert, "how");
        stage.talk.answer(stage.player, cora, "how");
        stage.talk.answer(stage.player, bert, "bye");
        stage.talk.answer(stage.player, bert, "gift");
        stage.talk.answer(stage.player, bert, "birthday");
        stage.talk.answer(stage.player, bert, "nonsense");
        assertEquals(RequestState.TAKEN, request.state());
        stage.talk.answer(stage.player, bert, "news");
        assertEquals(RequestState.DONE, request.state(), "though it isn't the day's first talk");
    }

    @Test
    void aBirthdayWishIsAVisitToo() {
        stage.bornToday();
        Request request = take(stage.player, visitBert());
        assertEquals("birthday.thanks", stage.talk.answer(stage.player, bert, "birthday").occasion());
        assertEquals(RequestState.DONE, request.state());
    }

    /** decision-79: whatever they are given, even what isn't to their taste. */
    @Test
    void aGiftIsAVisitToo() {
        Item disliked = BuiltInRegistries.ITEM.get(ResourceLocation.parse(stage.gifts.set(bert).items().get(Taste.DISLIKE).getFirst()));
        for (Item gift : List.of(Items.CAKE, disliked, Items.COMMAND_BLOCK)) {
            Request request = visitBert();
            stage.gifts.gave(bert, stage.player.getUUID(), Map.of(new ItemStack(gift), 1));
            assertEquals(RequestState.FREE, request.state(), "before the promise");
            take(stage.player, request);
            stage.gifts.gave(bert, sam.getUUID(), Map.of(new ItemStack(gift), 1));
            stage.gifts.gave(cora, stage.player.getUUID(), Map.of(new ItemStack(gift), 1));
            assertEquals(RequestState.TAKEN, request.state(), "by another player or to another colonist");
            stage.gifts.gave(bert, stage.player.getUUID(), Map.of(new ItemStack(gift), 1));
            assertEquals(RequestState.DONE, request.state());
            stage.requests.requests.close(request, "debug");
            day(stage.player);
        }
    }

    @Test
    void comfortingAgainTheSameDayIsAVisitToo() {
        Request request = visitBert();
        stage.grief.mourn(bert, cora, 6);
        assertEquals("comfort", stage.talk.answer(stage.player, bert, "comfort").occasion());
        take(stage.player, request);
        assertEquals("comfort.again", stage.talk.answer(stage.player, bert, "comfort").occasion());
        assertEquals(RequestState.DONE, request.state());
    }

    @Test
    void whoSleepsIsVisitedInTheMorning() {
        Request request = take(stage.player, visitBert());
        stage.asleep.add(bert.getId());
        answer(stage.player, request, bert, Answer.SHOWN);
        stage.talk.answer(stage.player, bert, "how");
        assertEquals(RequestState.TAKEN, request.state());
        stage.asleep.clear();
        day(stage.player);
        answer(stage.player, request, bert, Answer.SHOWN);
        assertEquals(RequestState.DONE, request.state());
    }

    @Test
    void theServerLooksWhereThePlayerStandsToo() {
        Request request = take(stage.player, visitBert());
        stage.requestsFar.add(bert.getId());
        answer(stage.player, request, bert, Answer.SHOWN);
        answer(stage.player, request, cora, Answer.SHOWN);
        assertEquals(RequestState.TAKEN, request.state());
        stage.requestsFar.clear();
        stage.member(stage.player.getUUID(), IPermissions.NEUTRAL_RANK_ID);
        answer(stage.player, request, bert, Answer.SHOWN);
        assertEquals(RequestState.TAKEN, request.state());
    }

    @Test
    void aFriendOfTheColonyMayDoBoth() {
        Request request = take(sam, visitBert());
        assertEquals(Mark.TAKEN, sees(sam, bert).mark());
        answer(sam, request, bert, Answer.SHOWN);
        assertEquals(RequestState.DONE, request.state());
        stage.bonds.nudge(cora, dora, -60);
        stage.personalities.setArchetype(cora, "joker");
        Request second = take(sam, reconcile(cora));
        assertEquals("reconcile.right", said(answer(sam, second, cora, Answer.JOKE).words()));
    }

    @Test
    void whoeverIsVisitedAsksForTheirOwnThingAfterwards() {
        Request request = take(stage.player, visitBert());
        stage.friendship.change(anna, new UUID(0, 9), 1);
        stage.bonds.nudge(bert, cora, -60);
        Request own = reconcile(bert);
        assertEquals(request.id(), sees(stage.player, bert).request());
        assertEquals(own.id(), sees(sam, bert).request());
        answer(stage.player, request, bert, Answer.SHOWN);
        assertEquals(own.id(), sees(stage.player, bert).request());
    }

    @Test
    void theVisitIsOffIfEitherIsGone() {
        Request request = take(stage.player, visitBert());
        stage.afterlife.died(bert, stage.now());
        assertEquals("needed_gone", closed.getLast().reason());
        assertEquals(0, stage.friendship.rapport(anna, stage.player.getUUID()));

        Request second = take(stage.player, stage.requests.requests.ask(anna, errand("check_on"), Difficulty.EASY).or(() -> {
            stage.nextDay();
            return stage.requests.requests.ask(anna, errand("check_on"), Difficulty.EASY);
        }).orElseThrow());
        stage.afterlife.died(anna, stage.now());
        assertEquals("author_gone", closed.getLast().reason());
        assertEquals(RequestState.CLOSED, request.state());
        assertEquals(RequestState.CLOSED, second.state());
    }

    @Test
    void whoGotTheNumberOfTheVisitedWasNotVisited() {
        Request request = take(stage.player, visitBert());
        answer(stage.player, request, bert, Answer.SHOWN);
        assertEquals(RequestState.DONE, request.state());
        stage.afterlife.died(bert, stage.now());
        stage.citizens.remove(bert);
        ICitizenData zoe = stage.newcomer(bert.getId(), "Zoe");
        stage.sweep();
        assertFalse(errand("check_on").needed(request).contains(zoe.getId()));
        ICitizenData back = stage.resurrected(40, "Bert");
        answer(stage.player, request, anna, Answer.SHOWN);
        assertEquals(RequestState.HANDED_IN, request.state());
        assertEquals(0, stage.requests.memory.count(zoe, stage.player.getUUID(), RequestKind.CHECK_ON));
        assertEquals(1, stage.requests.memory.count(back, stage.player.getUUID(), RequestKind.CHECK_ON));
    }

    @Test
    void theVisitIsOffIfTheyLeftWithoutAWord() {
        Request request = take(stage.player, visitBert());
        stage.citizens.remove(bert);
        stage.requests.days.check();
        assertEquals("needed_gone", request.ending());
    }

    // Help two make up

    @Test
    void onlyGrownUpsAtOddsNeedHelp() {
        Errand reconcile = errand("reconcile");
        assertFalse(reconcile.possible(anna, Difficulty.MEDIUM));
        stage.bonds.nudge(anna, bert, -29);
        assertFalse(reconcile.possible(anna, Difficulty.MEDIUM), "cold isn't a quarrel yet");
        stage.bonds.nudge(anna, bert, -1);
        assertTrue(reconcile.possible(anna, Difficulty.MEDIUM));
        assertTrue(reconcile.possible(bert, Difficulty.MEDIUM));
        assertFalse(reconcile.possible(cora, Difficulty.MEDIUM), "it is nothing to a stranger");
        stage.bonds.nudge(cora, anna, 30);
        assertFalse(reconcile.possible(cora, Difficulty.MEDIUM), "nor to a friend of one");
        stage.bonds.nudge(cora, bert, 30);
        assertTrue(reconcile.possible(cora, Difficulty.MEDIUM));
        when(bert.isChild()).thenReturn(true);
        assertFalse(reconcile.possible(anna, Difficulty.MEDIUM));
        assertFalse(reconcile.possible(cora, Difficulty.MEDIUM));
    }

    @Test
    void oneQuarrelIsAskedAboutOnce() {
        stage.bonds.nudge(cora, anna, 30);
        stage.bonds.nudge(cora, bert, 30);
        quarrel(anna);
        assertFalse(errand("reconcile").possible(bert, Difficulty.MEDIUM));
        assertTrue(stage.requests.requests.ask(cora, errand("reconcile"), Difficulty.MEDIUM).isEmpty());
    }

    @Test
    void theAuthorWhoIsSpokenToLastThanksAtOnce() {
        Request request = quarrel(anna);
        assertEquals("offer.reconcile", said(sees(stage.player, anna).words()));
        assertEquals("hearthvalley.request.need.with", sees(stage.player, anna).need().orElseThrow().key());
        assertEquals("Bert", sees(stage.player, anna).need().orElseThrow().what().getString());
        take(stage.player, request);

        WindowEntry second = sees(stage.player, bert);
        assertEquals(Mark.TAKEN, second.mark());
        assertEquals("reconcile.start", said(second.words()));
        assertEquals(ALL, second.answers());
        assertNull(sees(sam, bert));
        assertEquals(List.of(Answer.LISTEN, Answer.JOKE, Answer.PLAIN, Answer.GIVE_UP), sees(stage.player, anna).answers(),
                "the author can still be told that nothing will come of it");

        Reply right = answer(stage.player, request, bert, Answer.LISTEN);
        assertEquals("reconcile.right", said(right.words()));
        assertEquals(List.of(Answer.OK), right.answers());
        assertNull(sees(stage.player, bert));
        assertEquals(-50, stage.bonds.rapport(anna, bert), "not before both are won over");

        Reply thanks = answer(stage.player, request, anna, Answer.JOKE);
        assertEquals("thanks.reconcile", said(thanks.words()));
        assertEquals(List.of(Answer.WELCOME), thanks.answers());
        assertEquals(RequestState.HANDED_IN, request.state());
        assertEquals(8, stage.friendship.rapport(anna, stage.player.getUUID()));
        assertEquals(-20, stage.bonds.rapport(anna, bert));
        assertNull(sees(stage.player, anna));
        assertEquals(List.of("reconciled Anna Bert"), Chronicles.village(stage));
    }

    @Test
    void theAuthorSpokenToFirstIsToldInTheEnd() {
        Request request = take(stage.player, quarrel(anna));
        answer(stage.player, request, anna, Answer.JOKE);
        assertEquals("remind.reconcile", said(sees(stage.player, anna).words()), "their part is over");
        assertEquals("reconcile.right", said(answer(stage.player, request, bert, Answer.LISTEN).words()));
        assertEquals(RequestState.DONE, request.state());
        assertEquals(Mark.READY, sees(stage.player, anna).mark());
        assertEquals("thanks.reconcile", said(sees(stage.player, anna).words()));
    }

    @Test
    void aFriendOfBothAsks() {
        stage.bonds.nudge(cora, anna, 40);
        stage.bonds.nudge(cora, bert, 40);
        Request request = quarrel(cora);
        WindowEntry offer = sees(stage.player, cora);
        assertEquals("offer.reconcile.friend", said(offer.words()));
        assertEquals("hearthvalley.request.need.who", offer.need().orElseThrow().key());
        assertEquals(Set.of("Anna", "Bert"), Set.of(offer.need().orElseThrow().what().getString().split(", ")));
        assertEquals("agreed.reconcile", said(stage.requests.talk.answer(stage.player, request.id(), Answer.TAKE).words()));
        assertEquals("remind.reconcile", said(sees(stage.player, cora).words()));
        assertEquals(ALL, sees(stage.player, anna).answers());
        answer(stage.player, request, anna, Answer.JOKE);
        answer(stage.player, request, bert, Answer.LISTEN);
        assertEquals(RequestState.DONE, request.state());
        assertEquals(List.of("reconciled Anna Bert"), Chronicles.village(stage), "the two, not who asked");
        assertEquals("thanks.reconcile", said(sees(stage.player, cora).words()));
    }

    @Test
    void aWrongWayIsClosedAndTheNextTryIsTomorrow() {
        Request request = take(stage.player, quarrel(anna));
        Reply wrong = answer(stage.player, request, bert, Answer.PLAIN);
        assertEquals("reconcile.wrong.plain", said(wrong.words()));
        assertEquals(List.of(Answer.TOMORROW), wrong.answers());
        assertNull(sees(stage.player, bert));
        assertEquals(new Progress.Person(bert.getId(), "Bert", false, true),
                progress(request).people().stream().filter(one -> one.citizen() == bert.getId()).findFirst().orElseThrow());
        assertTrue(answer(stage.player, request, bert, Answer.LISTEN).closes(), "a client could send it all the same");
        assertEquals(RequestState.TAKEN, request.state());
        assertEquals(ALL.size() + 1, sees(stage.player, anna).answers().size(), "the other one can still be talked with");

        restart();
        request = stage.requests.requests.get(request.id());
        assertNull(sees(stage.player, bert), "a restart changes nothing");
        stage.requestsShown.clear();
        day(stage.player);
        assertTrue(stage.requestsShown.contains(bert.getId()));
        WindowEntry again = sees(stage.player, bert);
        assertEquals("reconcile.again", said(again.words()));
        assertEquals(List.of(Answer.LISTEN, Answer.JOKE), again.answers());
        assertTrue(answer(stage.player, request, bert, Answer.PLAIN).closes());
        assertEquals(1, progress(request).mistakes());
        assertEquals(3, progress(request).allowed());
        assertEquals("reconcile.right", said(answer(stage.player, request, bert, Answer.LISTEN).words()));
    }

    @Test
    void theThirdMistakeWithTheTwoOfThemFailsIt() {
        Request request = take(stage.player, quarrel(anna));
        answer(stage.player, request, bert, Answer.PLAIN);
        answer(stage.player, request, anna, Answer.LISTEN);
        assertEquals(2, progress(request).mistakes());
        day(stage.player);
        int before = stage.friendship.rapport(anna, stage.player.getUUID());
        Reply last = answer(stage.player, request, bert, Answer.JOKE);
        assertEquals("reconcile.last", said(last.words()), "there is no tomorrow to come back on");
        assertEquals(List.of(Answer.OK), last.answers());
        assertEquals(RequestState.FAILED, request.state());
        assertEquals(before - 4, stage.friendship.rapport(anna, stage.player.getUUID()));
        assertEquals("failed", said(sees(stage.player, anna).words()));
        assertNull(sees(stage.player, bert));
        assertEquals(-50, stage.bonds.rapport(anna, bert));
    }

    @Test
    void theAuthorSaysAtOnceWhatTheyThinkOfTheThirdMistake() {
        Request request = take(stage.player, quarrel(anna));
        answer(stage.player, request, anna, Answer.LISTEN);
        answer(stage.player, request, bert, Answer.JOKE);
        day(stage.player);
        assertEquals("failed", said(answer(stage.player, request, anna, Answer.PLAIN).words()));
        assertEquals(RequestState.FAILED, request.state());
        assertNull(sees(stage.player, anna), "once is enough");
    }

    @Test
    void theWorstQuarrelEndsAndIsWarmedOnce() {
        stage.bonds.nudge(anna, bert, -100);
        Request request = take(stage.player, reconcile(anna));
        answer(stage.player, request, anna, Answer.JOKE);
        answer(stage.player, request, bert, Answer.LISTEN);
        assertEquals(-20, stage.bonds.rapport(anna, bert));
        answer(stage.player, request, bert, Answer.LISTEN);
        answer(stage.player, request, anna, Answer.JOKE);
        assertEquals(-20, stage.bonds.rapport(anna, bert));
        assertFalse(errand("reconcile").possible(bert, Difficulty.MEDIUM));
    }

    @Test
    void onesWhoMadeUpThemselvesNeedNobody() {
        Request request = take(stage.player, quarrel(anna));
        stage.requests.days.check();
        assertEquals(RequestState.TAKEN, request.state());
        stage.bonds.nudge(anna, bert, 25);
        stage.requests.days.check();
        assertEquals(RequestState.CLOSED, request.state());
        assertEquals("made_up", closed.getLast().reason());
        assertEquals(0, stage.friendship.rapport(anna, stage.player.getUUID()));
        assertNull(sees(stage.player, bert));
    }

    /** They did so between two looks at the colony: the last answer isn't what made them friends. */
    @Test
    void madeUpBeforeTheLastAnswerItIsOffToo() {
        Request request = take(stage.player, quarrel(anna));
        answer(stage.player, request, bert, Answer.LISTEN);
        stage.bonds.nudge(anna, bert, 25);
        assertTrue(answer(stage.player, request, anna, Answer.JOKE).closes());
        assertEquals("made_up", request.ending());
        assertEquals(-25, stage.bonds.rapport(anna, bert));
        assertEquals(0, stage.friendship.rapport(anna, stage.player.getUUID()));
    }

    @Test
    void nobodyIsLeftToMakeUpWith() {
        Request request = take(stage.player, quarrel(anna));
        stage.afterlife.died(bert, stage.now());
        assertEquals(RequestState.CLOSED, request.state());
        assertEquals("needed_gone", closed.getLast().reason());
        assertEquals(0, stage.friendship.rapport(anna, stage.player.getUUID()));
        stage.bonds.nudge(cora, dora, -60);
        Request second = take(stage.player, reconcile(cora));
        stage.citizens.remove(cora);
        stage.requests.days.check();
        assertEquals("author_gone", second.ending());
    }

    @Test
    void onlyItsTakerTalksWithTheTwo() {
        Request request = take(sam, quarrel(anna));
        assertTrue(answer(stage.player, request, bert, Answer.LISTEN).closes());
        assertTrue(answer(stage.player, request, anna, Answer.JOKE).closes());
        assertFalse(progress(request).people().stream().anyMatch(Progress.Person::done));
        assertEquals(0, progress(request).mistakes());
    }

    @Test
    void theAuthorAmongTheTwoCanBeToldItWontWork() {
        Request request = take(stage.player, quarrel(anna));
        assertEquals("drop.ask", said(stage.requests.talk.answer(stage.player, request.id(), Answer.GIVE_UP).words()));
        stage.requests.talk.answer(stage.player, request.id(), Answer.SURE);
        assertEquals("given_up", request.ending());
        assertTrue(answer(stage.player, request, bert, Answer.GIVE_UP).closes());
    }

    @Test
    void aSickOneIsTalkedWithInBedAndASleeperIsNot() {
        Request request = take(stage.player, quarrel(anna));
        stage.asleep.add(bert.getId());
        assertTrue(answer(stage.player, request, bert, Answer.LISTEN).closes());
        stage.asleep.clear();
        when(bert.getCitizenDiseaseHandler().isSick()).thenReturn(true);
        assertEquals("reconcile.right", said(answer(stage.player, request, bert, Answer.LISTEN).words()));
    }

    @Test
    void aColonyOfTwoCanMakeUp() throws ReflectiveOperationException {
        open("Anna", "Bert");
        Request request = take(stage.player, quarrel(bert));
        answer(stage.player, request, anna, Answer.JOKE);
        assertEquals("thanks.reconcile", said(answer(stage.player, request, bert, Answer.LISTEN).words()));
    }

    /** Everything a colonist can say in these talks is there for every character. */
    @Test
    void everyCharacterHasOneRightWayAndWordsForTheOthers() {
        for (var character : me.bytefox.hearthvalley.personality.Archetypes.parse(
                me.bytefox.hearthvalley.content.ContentLibrary.bundled(me.bytefox.hearthvalley.personality.Archetypes.FILE))) {
            stage.personalities.setArchetype(bert, character.id());
            int right = 0;
            for (Answer way : ALL) {
                stage.bonds.nudge(anna, bert, -100);
                Request request = take(stage.player, reconcile(anna));
                String said = answer(stage.player, request, bert, way).words().toString();
                right += said.contains("reconcile.right." + character.id()) ? 1 : 0;
                assertTrue(said.contains("reconcile.right.") || said.contains("reconcile.wrong.") && said.contains("." + character.id() + "."),
                        character.id() + " " + way + ": " + said);
                stage.requests.requests.close(request, "test");
            }
            assertEquals(1, right, character.id());
        }
    }
}
