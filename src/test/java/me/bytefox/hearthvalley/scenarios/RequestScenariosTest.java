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
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.colony.permissions.Rank;
import com.mojang.authlib.GameProfile;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.api.event.ColonyDeleted;
import me.bytefox.hearthvalley.api.event.RequestAsked;
import me.bytefox.hearthvalley.api.event.RequestClosed;
import me.bytefox.hearthvalley.api.event.RequestDone;
import me.bytefox.hearthvalley.api.event.RequestFailed;
import me.bytefox.hearthvalley.api.event.RequestHandedIn;
import me.bytefox.hearthvalley.api.event.RequestTaken;
import me.bytefox.hearthvalley.requests.Answer;
import me.bytefox.hearthvalley.requests.Difficulty;
import me.bytefox.hearthvalley.requests.Ending;
import me.bytefox.hearthvalley.requests.Errand;
import me.bytefox.hearthvalley.requests.PracticeErrand;
import me.bytefox.hearthvalley.requests.Request;
import me.bytefox.hearthvalley.requests.RequestData;
import me.bytefox.hearthvalley.requests.RequestKind;
import me.bytefox.hearthvalley.requests.RequestState;
import me.bytefox.hearthvalley.requests.RequestTalk.Reply;
import me.bytefox.hearthvalley.requests.Rewards;
import me.bytefox.hearthvalley.requests.WindowEntry;
import me.bytefox.hearthvalley.requests.WindowEntry.Mark;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A colonist's request from the "!" to the reward, and everything that can go wrong with it (scenario of HV-74). */
class RequestScenariosTest {
    private Stage stage;
    private ICitizenData anna;
    private ICitizenData bert;
    private ServerPlayer sam;
    private final Favour favour = new Favour();
    private final List<Object> told = new ArrayList<>();
    private final List<UUID> rewarded = new ArrayList<>();

    /** An easy kind for the tests: it is done when the test says so. */
    private static final class Favour implements Errand {
        final Set<Integer> needed = new HashSet<>();
        final Set<Integer> spared = new HashSet<>();
        boolean ready;
        /** Whoever looks at this one fails. */
        Request breaks;
        boolean room = true;
        String over;
        int handedOver;

        @Override
        public String id() {
            return "favour";
        }

        @Override
        public Optional<RequestKind> kind() {
            return Optional.of(RequestKind.CHECK_ON);
        }

        @Override
        public boolean possible(ICitizenData author, Difficulty difficulty) {
            return true;
        }

        @Override
        public void begin(ICitizenData author, Request request) {
            request.data().putString("what", "tea");
        }

        @Override
        public Set<Integer> needed(Request request) {
            if (request == breaks) {
                throw new IllegalStateException("broken");
            }
            return needed;
        }

        @Override
        public boolean goesOnWithout(Request request, int citizen) {
            return spared.contains(citizen);
        }

        @Override
        public Optional<String> over(Request request, IColony colony) {
            return Optional.ofNullable(over);
        }

        @Override
        public Optional<String> refuses(Request request, ServerPlayer player) {
            return room ? Optional.empty() : Optional.of("no_room");
        }

        @Override
        public boolean ready(Request request, ServerPlayer player) {
            if (request == breaks) {
                throw new IllegalStateException("broken");
            }
            return ready;
        }

        @Override
        public boolean handOver(Request request, ServerPlayer player) {
            handedOver++;
            return ready;
        }
    }

    @BeforeEach
    void open() throws ReflectiveOperationException {
        stage = new Stage("Anna", "Bert", "Cora", "Dora", "Emil", "Finn", "Gwen", "Hugo", "Ivan", "Jana", "Kurt", "Lena");
        anna = stage.citizens.get(0);
        bert = stage.citizens.get(1);
        stage.errands(favour);
        stage.requests.requests.rewards(new Rewards() {
            @Override
            public CompoundTag promise(Request request, ICitizenData author) {
                CompoundTag tag = new CompoundTag();
                tag.putInt("emeralds", 4);
                return tag;
            }

            @Override
            public void give(Request request, ICitizenData author, ServerPlayer player) {
                rewarded.add(player.getUUID());
            }
        });
        sam = other("Sam", 2, IPermissions.FRIEND_RANK_ID);
        for (Class<?> type : List.of(RequestAsked.class, RequestTaken.class, RequestDone.class, RequestHandedIn.class, RequestFailed.class,
                RequestClosed.class)) {
            stage.events.on(type, told::add);
        }
    }

    @AfterEach
    void close() {
        assertEquals(List.of(), stage.warnings);
        stage.close();
    }

    private ServerPlayer other(String name, int number, int rank) {
        ServerPlayer other = mock(ServerPlayer.class, RETURNS_DEEP_STUBS);
        UUID id = new UUID(0, number);
        when(other.getUUID()).thenReturn(id);
        when(other.getGameProfile()).thenReturn(new GameProfile(id, name));
        ServerLevel level = stage.level();
        when(other.level()).thenReturn(level);
        when(other.serverLevel()).thenReturn(level);
        when(stage.colony.getPermissions().getRank(other)).thenReturn(new Rank(rank, name, false));
        stage.member(id, rank);
        stage.others.add(other);
        return other;
    }

    private Request asked(ICitizenData author, Difficulty difficulty) {
        return stage.requests.requests.ask(author, favour, difficulty).orElseThrow();
    }

    private Reply answer(ServerPlayer player, Request request, Answer answer) {
        return stage.requests.talk.answer(player, request.id(), answer);
    }

    /** The occasion of the line, whichever character says it. */
    private static String said(Reply reply) {
        return ((TranslatableContents) reply.words().getContents()).getKey().replace("hearthvalley.line.request.", "")
                .replaceAll("(\\.(cheerful|grumpy|quiet|chatty))?\\.\\d+(\\.f)?$", "");
    }

    /** What the colonist's window and mark show this player. */
    private WindowEntry sees(ServerPlayer player, ICitizenData author) {
        return WindowEntry.of(stage.requests.talk.entries(author), player.getUUID());
    }

    /** The day ends, played in the colony by these players. */
    private void day(ServerPlayer... players) {
        for (ServerPlayer player : players) {
            stage.requests.days.stayed(player, stage.calendarTable.nearTicks());
        }
        stage.nextDay();
    }

    private int rapport(ICitizenData citizen, ServerPlayer player) {
        return stage.friendship.rapport(citizen, player.getUUID());
    }

    // From the "!" to the reward

    @Test
    void aRequestIsTakenDoneAndHandedIn() {
        Request request = asked(anna, Difficulty.EASY);
        assertEquals(RequestState.FREE, request.state());
        assertEquals(Mark.OFFER, sees(stage.player, anna).mark());
        assertEquals(List.of(Answer.TAKE, Answer.DECLINE), sees(stage.player, anna).answers());
        assertEquals("tea", request.data().getString("what"));
        assertEquals(4, request.reward().getInt("emeralds"));

        assertEquals("agreed", said(answer(stage.player, request, Answer.TAKE)));
        assertEquals(RequestState.TAKEN, request.state());
        assertEquals(Mark.TAKEN, sees(stage.player, anna).mark());
        assertEquals(List.of(Answer.STILL, Answer.GIVE_UP), sees(stage.player, anna).answers());
        assertNull(sees(sam, anna), "nobody else sees it any more");

        stage.requests.requests.done(request);
        assertEquals(Mark.READY, sees(stage.player, anna).mark());
        assertEquals(List.of(Answer.WELCOME), sees(stage.player, anna).answers());
        assertEquals(List.of(), rewarded);

        answer(stage.player, request, Answer.SHOWN);
        assertEquals(RequestState.HANDED_IN, request.state());
        assertEquals(List.of(stage.player.getUUID()), rewarded);
        assertEquals(5, rapport(anna, stage.player));
        assertNull(sees(stage.player, anna));
        assertEquals(List.of("RequestAsked", "RequestTaken", "RequestDone", "RequestHandedIn"),
                told.stream().map(event -> event.getClass().getSimpleName()).toList());
    }

    @Test
    void aKindHandedOverOnTheSpotAsksForIt() {
        Request request = asked(anna, Difficulty.MEDIUM);
        answer(stage.player, request, Answer.TAKE);
        assertEquals("remind", said(answer(stage.player, request, Answer.HAND_OVER)), "nothing to hand over yet");

        favour.ready = true;
        stage.requests.days.refresh();
        assertEquals(Mark.READY, sees(stage.player, anna).mark());
        assertEquals(List.of(Answer.HAND_OVER, Answer.STILL), sees(stage.player, anna).answers());
        favour.ready = false;
        stage.requests.days.refresh();
        assertEquals(Mark.TAKEN, sees(stage.player, anna).mark(), "put away again");

        favour.ready = true;
        assertEquals("thanks", said(answer(stage.player, request, Answer.HAND_OVER)));
        assertEquals(RequestState.HANDED_IN, request.state());
        assertEquals(8, rapport(anna, stage.player));
        assertEquals(1, rewarded.size());
        answer(stage.player, request, Answer.HAND_OVER);
        assertEquals(1, rewarded.size());
        assertEquals(1, favour.handedOver);
    }

    @Test
    void whateverChangesIsShownAtOnce() {
        Request request = asked(anna, Difficulty.EASY);
        assertEquals(List.of(anna.getId()), stage.requestsShown);
        answer(stage.player, request, Answer.TAKE);
        stage.requests.requests.done(request);
        answer(stage.player, request, Answer.SHOWN);
        assertEquals(4, stage.requestsShown.size());
    }

    // Two players

    @Test
    void twoPlayersCantTakeOneRequest() {
        Request request = asked(anna, Difficulty.EASY);
        assertEquals("agreed", said(answer(sam, request, Answer.TAKE)));
        assertEquals("taken", said(answer(stage.player, request, Answer.TAKE)));
        assertEquals("taken", said(answer(stage.player, request, Answer.DECLINE)), "nor refuse what is somebody's");
        assertEquals(sam.getUUID(), request.taker());
        assertEquals("Sam", request.takerName());
    }

    @Test
    void oneRequestIsHandedInOnceAndByItsTaker() {
        Request request = asked(anna, Difficulty.EASY);
        answer(sam, request, Answer.TAKE);
        stage.requests.requests.done(request);
        assertTrue(answer(stage.player, request, Answer.SHOWN).closes());
        assertEquals(RequestState.DONE, request.state());
        answer(sam, request, Answer.SHOWN);
        answer(sam, request, Answer.SHOWN);
        assertEquals(List.of(sam.getUUID()), rewarded);
        assertEquals(5, rapport(anna, sam));
    }

    @Test
    void aFriendOfTheColonyIsAsGoodAsItsMayorAndAStrangerIsnt() {
        Request request = asked(anna, Difficulty.EASY);
        stage.member(sam.getUUID(), IPermissions.NEUTRAL_RANK_ID);
        assertTrue(answer(sam, request, Answer.TAKE).closes());
        assertEquals(RequestState.FREE, request.state());
        stage.member(sam.getUUID(), IPermissions.FRIEND_RANK_ID);
        assertEquals("agreed", said(answer(sam, request, Answer.TAKE)));
    }

    @Test
    void theServerLooksWhereThePlayerIsAndWhetherTheAuthorIsUp() {
        Request request = asked(anna, Difficulty.EASY);
        stage.requestsFar.add(anna.getId());
        assertTrue(answer(stage.player, request, Answer.TAKE).closes());
        stage.requestsFar.clear();
        stage.asleep.add(anna.getId());
        assertTrue(answer(stage.player, request, Answer.TAKE).closes());
        assertEquals(RequestState.FREE, request.state());
        assertTrue(stage.requests.talk.answer(stage.player, UUID.randomUUID(), Answer.TAKE).closes(), "there is no such request");
    }

    @Test
    void aThirdRequestStaysFree() {
        answer(stage.player, asked(anna, Difficulty.EASY), Answer.TAKE);
        Request second = asked(bert, Difficulty.EASY);
        answer(stage.player, second, Answer.TAKE);
        stage.requests.requests.done(second);
        Request third = asked(stage.citizens.get(2), Difficulty.EASY);
        assertEquals("busy", said(answer(stage.player, third, Answer.TAKE)), "a done one still takes its place");
        assertEquals(RequestState.FREE, third.state());
        assertEquals("agreed", said(answer(sam, third, Answer.TAKE)));
    }

    @Test
    void aKindCanSayWhyNotNow() {
        favour.room = false;
        Request request = asked(anna, Difficulty.EASY);
        assertEquals("no_room", said(answer(stage.player, request, Answer.TAKE)));
        assertEquals(RequestState.FREE, request.state());
    }

    // Refusals and failures

    @Test
    void aRefusalAtOnceCostsNothing() {
        Request request = asked(anna, Difficulty.HARD);
        assertEquals("declined", said(answer(stage.player, request, Answer.DECLINE)));
        assertEquals(RequestState.CLOSED, request.state());
        assertEquals(Ending.DECLINED, request.ending());
        assertEquals(0, rapport(anna, stage.player));
        assertNull(sees(sam, anna));
    }

    @Test
    void givingUpATakenOneIsAskedAboutTwice() {
        Request request = asked(anna, Difficulty.MEDIUM);
        answer(stage.player, request, Answer.TAKE);
        Reply sure = answer(stage.player, request, Answer.GIVE_UP);
        assertEquals("drop.ask", said(sure));
        assertEquals(List.of(Answer.SURE, Answer.TRY_AGAIN), sure.answers());
        assertEquals(RequestState.TAKEN, request.state());
        assertTrue(answer(sam, request, Answer.SURE).closes(), "it isn't theirs");
        assertEquals("drop.done", said(answer(stage.player, request, Answer.SURE)));
        assertEquals(RequestState.CLOSED, request.state());
        assertEquals(Ending.GIVEN_UP, request.ending());
        assertEquals(-2, rapport(anna, stage.player));
        assertEquals(Mark.OFFER, sees(stage.player, askedAgain(anna)).mark(), "no two weeks' pause");
    }

    /** "I'm sure" is an answer to a question: without it a click too many or a made-up message would end the request. */
    @Test
    void nobodyIsSureOfWhatTheyWerentAsked() {
        Request request = asked(anna, Difficulty.EASY);
        Request other = asked(bert, Difficulty.EASY);
        answer(stage.player, request, Answer.TAKE);
        answer(stage.player, other, Answer.TAKE);
        assertTrue(answer(stage.player, request, Answer.SURE).closes());
        answer(stage.player, other, Answer.GIVE_UP);
        assertTrue(answer(stage.player, request, Answer.SURE).closes(), "it was about the other one");
        answer(stage.player, request, Answer.GIVE_UP);
        answer(stage.player, request, Answer.TRY_AGAIN);
        assertTrue(answer(stage.player, request, Answer.SURE).closes(), "they thought better of it");
        assertEquals(RequestState.TAKEN, request.state());
        assertEquals(RequestState.TAKEN, other.state());
        assertEquals(0, rapport(anna, stage.player));
    }

    /** What the taker just got shows the moment the server looks, not when their bag changes again. */
    @Test
    void whoGotItAMomentAgoCanHandItOverAfterAll() {
        Request request = asked(anna, Difficulty.EASY);
        answer(stage.player, request, Answer.TAKE);
        favour.ready = true;
        stage.requestsShown.clear();
        answer(stage.player, request, Answer.GIVE_UP);
        assertTrue(stage.requestsShown.contains(anna.getId()), "their window is sent anew");
        assertEquals(List.of(Answer.HAND_OVER, Answer.STILL), sees(stage.player, anna).answers());
    }

    /** What is sent of a free one says who may have it, and no more: neither that a stranger can, nor who let the colonist down. */
    @Test
    void aStrangerSeesNothingAndNobodyLearnsWhoLetThemDown() {
        Request failed = asked(anna, Difficulty.EASY);
        answer(stage.player, failed, Answer.TAKE);
        while (failed.state() == RequestState.TAKEN) {
            day(stage.player);
        }
        answer(stage.player, failed, Answer.SHOWN);
        asked(anna, Difficulty.EASY);
        ServerPlayer stranger = other("Stranger", 3, IPermissions.NEUTRAL_RANK_ID);
        assertNull(sees(stranger, anna));
        assertNull(sees(stage.player, anna));
        assertEquals(List.of(sam.getUUID()), stage.requests.talk.entries(anna).getFirst().to());
    }

    private ICitizenData askedAgain(ICitizenData author) {
        asked(author, Difficulty.EASY);
        return author;
    }

    @Test
    void theTermCountsOnlyDaysTheTakerPlayedInTheColony() {
        Request request = asked(anna, Difficulty.EASY);
        answer(sam, request, Answer.TAKE);
        day(sam);
        assertEquals(3, stage.requests.requests.daysLeft(request), "the day it was taken on doesn't count");
        day(sam);
        day(sam, stage.player);
        for (int i = 0; i < 5; i++) {
            day(stage.player);
        }
        assertEquals(RequestState.TAKEN, request.state());
        assertEquals(1, stage.requests.requests.daysLeft(request));
        day(sam);
        assertEquals(RequestState.FAILED, request.state());
        assertEquals(-2, rapport(anna, sam));
        assertEquals(0, rapport(anna, stage.player));
    }

    @Test
    void aMinuteInTheColonyMakesADayOfIt() {
        Request request = asked(anna, Difficulty.EASY);
        answer(stage.player, request, Answer.TAKE);
        day(stage.player);
        stage.requests.days.stayed(stage.player, stage.calendarTable.nearTicks() - 100);
        stage.nextDay();
        assertEquals(3, stage.requests.requests.daysLeft(request));
        stage.playerAway(true);
        stage.requests.days.stayed(stage.player, stage.calendarTable.nearTicks());
        stage.nextDay();
        assertEquals(3, stage.requests.requests.daysLeft(request));
    }

    @Test
    void whoFailedHearsOfItOnceAndIsntAskedForTwoWeeks() {
        Request request = asked(anna, Difficulty.EASY);
        answer(stage.player, request, Answer.TAKE);
        stage.requests.requests.fail(request);
        WindowEntry failed = sees(stage.player, anna);
        assertEquals(Mark.NONE, failed.mark());
        assertEquals(List.of(Answer.OK), failed.answers());
        assertNull(sees(sam, anna));

        Request next = asked(anna, Difficulty.EASY);
        assertEquals(Mark.OFFER, sees(sam, anna).mark());
        assertEquals(request.id(), sees(stage.player, anna).request(), "the new one isn't for them");
        answer(stage.player, request, Answer.SHOWN);
        assertNull(sees(stage.player, anna));
        assertTrue(answer(stage.player, next, Answer.TAKE).closes());
        assertTrue(answer(stage.player, next, Answer.DECLINE).closes());
        assertEquals(RequestState.FREE, next.state());

        for (int i = 0; i < 13; i++) {
            day();
        }
        asked(anna, Difficulty.EASY);
        assertNull(sees(stage.player, anna));
        day();
        assertEquals(Mark.OFFER, sees(stage.player, anna).mark());
    }

    /** The player let them down and never came: that costs them the friendship, but nobody was visited. */
    @Test
    void theTimeUpIsNoVisit() {
        for (int i = 0; i < 20; i++) {
            stage.nextDay();
        }
        assertTrue(stage.loneliness.isLonely(anna));
        Request request = asked(anna, Difficulty.EASY);
        answer(stage.player, request, Answer.TAKE);
        for (int i = 0; i < 30 && request.state() == RequestState.TAKEN; i++) {
            day(stage.player);
        }
        assertEquals(RequestState.FAILED, request.state());
        assertEquals(-2, rapport(anna, stage.player));
        assertTrue(stage.loneliness.isLonely(anna));
    }

    @Test
    void whatNobodyTookIsGoneInTwoDaysAndADoneOneWaits() {
        Request free = asked(anna, Difficulty.EASY);
        Request done = asked(bert, Difficulty.EASY);
        answer(stage.player, done, Answer.TAKE);
        stage.requests.requests.done(done);
        day();
        assertEquals(RequestState.FREE, free.state());
        day();
        assertEquals(RequestState.CLOSED, free.state());
        assertEquals(Ending.UNTAKEN, free.ending());
        assertEquals(0, rapport(anna, stage.player));
        for (int i = 0; i < 30; i++) {
            day(stage.player);
        }
        assertEquals(RequestState.DONE, done.state());
    }

    // Who dies or leaves

    @Test
    void theAuthorsDeathClosesItWithoutPenaltyADoneOneToo() {
        Request taken = asked(anna, Difficulty.EASY);
        Request done = asked(bert, Difficulty.EASY);
        answer(stage.player, taken, Answer.TAKE);
        answer(stage.player, done, Answer.TAKE);
        stage.requests.requests.done(done);
        stage.afterlife.died(anna, stage.now());
        stage.afterlife.died(bert, stage.now());
        for (Request request : List.of(taken, done)) {
            assertEquals(RequestState.CLOSED, request.state());
            assertEquals(Ending.AUTHOR_GONE, request.ending());
        }
        assertEquals(List.of(), rewarded);
        assertEquals(0, rapport(anna, stage.player));
        assertEquals(0, rapport(bert, stage.player));
    }

    @Test
    void whoLeavesWithoutDyingIsNoticed() {
        Request request = asked(anna, Difficulty.EASY);
        answer(stage.player, request, Answer.TAKE);
        stage.citizens.remove(anna);
        stage.requests.days.check();
        assertEquals(Ending.AUTHOR_GONE, request.ending());
        assertEquals(RequestState.CLOSED, request.state());
        assertNull(((RequestClosed) told.getLast()).citizen());
    }

    @Test
    void theNeededPersonsDeathClosesItUnlessTheOthersAreEnough() {
        favour.needed.addAll(Set.of(2, 3));
        favour.spared.add(3);
        Request request = asked(anna, Difficulty.EASY);
        answer(stage.player, request, Answer.TAKE);
        stage.afterlife.died(stage.citizens.get(2), stage.now());
        assertEquals(RequestState.TAKEN, request.state());
        stage.afterlife.died(bert, stage.now());
        assertEquals(RequestState.CLOSED, request.state());
        assertEquals(Ending.NEEDED_GONE, request.ending());
        assertEquals(0, rapport(anna, stage.player));
    }

    @Test
    void aDoneOneNeedsNobodyButItsAuthor() {
        favour.needed.add(2);
        Request request = asked(anna, Difficulty.EASY);
        answer(stage.player, request, Answer.TAKE);
        stage.requests.requests.done(request);
        stage.afterlife.died(bert, stage.now());
        assertEquals(RequestState.DONE, request.state());
    }

    @Test
    void aKindCanCloseItsRequest() {
        Request request = asked(anna, Difficulty.EASY);
        favour.over = "made_up";
        stage.requests.days.check();
        assertEquals(RequestState.CLOSED, request.state());
        assertEquals("made_up", request.ending());
    }

    @Test
    void aTakerPutOutOfTheColonyLosesItWithoutPenalty() {
        Request request = asked(anna, Difficulty.EASY);
        answer(sam, request, Answer.TAKE);
        stage.member(sam.getUUID(), IPermissions.NEUTRAL_RANK_ID);
        stage.requests.days.check();
        assertEquals(RequestState.CLOSED, request.state());
        assertEquals(Ending.TAKER_GONE, request.ending());
        assertEquals(0, rapport(anna, sam));
    }

    @Test
    void aDeletedColonyTakesItsRequestsAlong() {
        Request request = asked(anna, Difficulty.EASY);
        stage.events.post(new ColonyDeleted(Stage.COLONY));
        assertNull(stage.requests.requests.get(request.id()));
        assertEquals(List.of(), stage.requests.requests.in(Stage.COLONY));
    }

    /** One that can't be looked at doesn't stop the others, nor the morning. */
    @Test
    void theTroubleWithOneIsNoTroubleForTheOthers() {
        Request broken = asked(anna, Difficulty.EASY);
        Request other = asked(bert, Difficulty.EASY);
        answer(stage.player, broken, Answer.TAKE);
        answer(stage.player, other, Answer.TAKE);
        favour.breaks = broken;
        favour.ready = true;
        stage.requests.days.refresh();
        assertTrue(other.ready());
        for (int i = 0; i < 4; i++) {
            day(stage.player);
            stage.requests.days.check();
        }
        assertEquals(RequestState.FAILED, other.state(), "its time is up");
        assertTrue(told.stream().filter(RequestAsked.class::isInstance).count() > 2, "the mornings go on");
        assertFalse(stage.warnings.isEmpty(), "and the log says so");
        stage.warnings.clear();
    }

    /** MineColonies changed and its window doesn't take requests any more (decision-85). */
    @Test
    void withoutTheWindowTimeStandsStill() {
        day(stage.player);
        Request free = asked(anna, Difficulty.EASY);
        Request taken = asked(bert, Difficulty.EASY);
        answer(stage.player, taken, Answer.TAKE);
        day(stage.player);
        // Their morning is still to come, with one request due.
        int left = stage.requests.requests.due(free);
        int days = stage.requests.requests.daysLeft(taken);
        stage.requestWindow = false;
        stage.requests.days.begin();
        assertEquals(1, stage.warnings.size(), "" + stage.warnings);
        stage.warnings.clear();
        told.clear();
        for (int i = 0; i < 20; i++) {
            day(stage.player);
            stage.requests.days.check();
        }
        assertEquals(List.of(), told);
        assertEquals(RequestState.FREE, free.state());
        assertEquals(left, stage.requests.requests.due(free));
        assertEquals(RequestState.TAKEN, taken.state());
        assertEquals(days, stage.requests.requests.daysLeft(taken));
        assertEquals(0, rapport(bert, stage.player));
        assertEquals(0, stage.requests.requests.lately(me.bytefox.hearthvalley.colony.ColonyKey.of(stage.colony)).all());
        stage.requestWindow = true;
        stage.requests.days.begin();
        for (int i = 0; i < 5; i++) {
            day(stage.player);
            stage.requests.days.check();
        }
        assertEquals(RequestState.FAILED, taken.state(), "it goes on where it stopped");
        assertFalse(told.stream().filter(RequestAsked.class::isInstance).toList().isEmpty());
    }

    // The schedule

    @Test
    void requestsComeInTheMorningOfADayAfterOneThatWasPlayed() {
        stage.dice(0);
        for (int i = 0; i < 3; i++) {
            day(stage.player);
            stage.requests.days.check();
        }
        List<Request> came = stage.requests.requests.in(Stage.COLONY);
        assertEquals(2, came.size(), "5/7 of a request a day");
        assertEquals("favour", came.getFirst().kind());
        assertEquals(2, told.stream().filter(RequestAsked.class::isInstance).count());
    }

    /** Two are due and only one can ask for this: the other asks for something else, not for the same in vain. */
    @Test
    void theSecondOfAMorningKnowsWhatTheFirstAskedFor() throws ReflectiveOperationException {
        Errand once = new Errand() {
            @Override
            public String id() {
                return "once";
            }

            @Override
            public Optional<RequestKind> kind() {
                return Optional.of(RequestKind.RECONCILE);
            }

            @Override
            public boolean possible(ICitizenData author, Difficulty difficulty) {
                return stage.requests.requests.in(Stage.COLONY).stream().noneMatch(request -> request.kind().equals(id()) && request.state().open());
            }

            @Override
            public void begin(ICitizenData author, Request request) {
            }
        };
        stage.errands(favour, once);
        for (int id = 13; id <= 30; id++) {
            stage.newcomer(id, "Neighbor " + id);
        }
        ServerPlayer[] four = {stage.player, sam, other("Kim", 3, IPermissions.FRIEND_RANK_ID), other("Lee", 4, IPermissions.FRIEND_RANK_ID)};
        for (int seed = 0; seed < 40; seed++) {
            Dice.use(new Random(seed));
            stage.requests.requests.attach(new RequestData());
            day(four);
            stage.requests.days.check();
            assertEquals(2, stage.requests.requests.in(Stage.COLONY).size(), "with seed " + seed);
        }
        Dice.use(null);
    }

    @Test
    void withNobodyInTheColonyNobodyAsks() {
        for (int i = 0; i < 20; i++) {
            day();
            stage.requests.days.check();
        }
        assertEquals(List.of(), stage.requests.requests.in(Stage.COLONY));
    }

    @Test
    void theySleepFirstAndAskWhenTheyAreUp() {
        stage.citizens.forEach(citizen -> stage.asleep.add(citizen.getId()));
        day(stage.player);
        stage.requests.days.check();
        day(stage.player);
        stage.requests.days.check();
        assertEquals(List.of(), stage.requests.requests.in(Stage.COLONY));
        stage.asleep.clear();
        stage.requests.days.check();
        assertEquals(1, stage.requests.requests.in(Stage.COLONY).size(), "of two days one is due");
    }

    /** Ten players in a big colony: more is due in the two days a free one waits than may wait at once. */
    @Test
    void aRefusedOneMakesNoRoomForTheNext() {
        for (int id = 13; id <= 60; id++) {
            stage.newcomer(id, "Neighbor " + id);
        }
        ServerPlayer[] ten = new ServerPlayer[10];
        ten[0] = stage.player;
        ten[1] = sam;
        for (int i = 2; i < ten.length; i++) {
            ten[i] = other("Player " + i, i + 1, IPermissions.FRIEND_RANK_ID);
        }
        int most = 0;
        for (int i = 0; i < 40; i++) {
            day(ten);
            stage.requests.days.check();
            List<Request> all = stage.requests.requests.in(Stage.COLONY);
            int counted = (int) all.stream().filter(r -> stage.day() - r.askedOn() < 2).count();
            assertTrue(counted <= 11, "with ten players no more than eleven in two days: " + counted);
            most = Math.max(most, counted);
            all.stream().filter(r -> r.state() == RequestState.FREE).forEach(r -> answer(stage.player, r, Answer.DECLINE));
        }
        assertEquals(11, most, "as many as there may be");
    }

    @Test
    void withoutKindsThereAreNoRequests() throws ReflectiveOperationException {
        stage.close();
        stage = new Stage("Anna", "Bert", "Cora", "Dora");
        stage.errands(new PracticeErrand());
        for (int i = 0; i < 20; i++) {
            day(stage.player);
            stage.requests.days.check();
        }
        assertEquals(List.of(), stage.requests.requests.in(Stage.COLONY));
        assertTrue(stage.requests.requests.ask(stage.citizens.getFirst(), stage.requests.errands.get("practice"), Difficulty.EASY).isPresent(),
                "the one for practice only comes when called");
    }

    @Test
    void oneAuthorHasOneRequestAtATime() {
        asked(anna, Difficulty.EASY);
        assertTrue(stage.requests.requests.ask(anna, favour, Difficulty.EASY).isEmpty());
    }

    // A restart

    @Test
    void everyStateSurvivesARestart() {
        Request free = asked(anna, Difficulty.EASY);
        Request taken = asked(bert, Difficulty.MEDIUM);
        Request done = asked(stage.citizens.get(2), Difficulty.HARD);
        Request failed = asked(stage.citizens.get(3), Difficulty.EASY);
        Request declined = asked(stage.citizens.get(4), Difficulty.EASY);
        Request handedIn = asked(stage.citizens.get(5), Difficulty.EASY);
        for (Request request : List.of(taken, done)) {
            answer(sam, request, Answer.TAKE);
        }
        day(sam);
        stage.requests.requests.done(done);
        answer(stage.player, failed, Answer.TAKE);
        stage.requests.requests.fail(failed);
        answer(stage.player, declined, Answer.DECLINE);
        answer(stage.player, handedIn, Answer.TAKE);
        stage.requests.requests.done(handedIn);
        answer(stage.player, handedIn, Answer.SHOWN);
        stage.requests.days.stayed(sam, stage.calendarTable.nearTicks());

        CompoundTag saved = stage.requestData.save(new CompoundTag(), RegistryAccess.EMPTY);
        RequestData read = RequestData.factory().deserializer().apply(saved, RegistryAccess.EMPTY);
        assertEquals(saved, read.save(new CompoundTag(), RegistryAccess.EMPTY));
        stage.requests.requests.attach(read);

        for (Request before : List.of(free, taken, done, failed, declined, handedIn)) {
            Request after = stage.requests.requests.get(before.id());
            assertEquals(before.state(), after.state());
            assertEquals(before.taker(), after.taker());
            assertEquals(before.takerName(), after.takerName());
            assertEquals(before.ending(), after.ending());
            assertEquals(before.data(), after.data());
            assertEquals(before.reward(), after.reward());
        }
        assertEquals(5, stage.requests.requests.daysLeft(stage.requests.requests.get(taken.id())));
        stage.nextDay();
        assertEquals(4, stage.requests.requests.daysLeft(stage.requests.requests.get(taken.id())), "what was played before the restart counts");
        assertFalse(stage.requests.requests.asks(stage.citizens.get(3), stage.player.getUUID()));
    }

    @Test
    void theWarinessFollowsWhoComesBackFromTheDead() {
        Request request = asked(anna, Difficulty.EASY);
        answer(stage.player, request, Answer.TAKE);
        stage.requests.requests.fail(request);
        stage.afterlife.died(anna, stage.now());
        stage.citizens.remove(anna);
        ICitizenData back = stage.resurrected(40, "Anna");
        assertFalse(stage.requests.requests.asks(back, stage.player.getUUID()));
        ICitizenData stranger = stage.newcomer(1, "Zoe");
        assertTrue(stage.requests.requests.asks(stranger, stage.player.getUUID()));
    }
}
