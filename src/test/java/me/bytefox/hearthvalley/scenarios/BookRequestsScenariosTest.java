package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.colony.permissions.Rank;
import com.mojang.authlib.GameProfile;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.book.MayorBook.Asked;
import me.bytefox.hearthvalley.book.MayorBook.Standing;
import me.bytefox.hearthvalley.requests.Answer;
import me.bytefox.hearthvalley.requests.Difficulty;
import me.bytefox.hearthvalley.requests.Ending;
import me.bytefox.hearthvalley.requests.Errand;
import me.bytefox.hearthvalley.requests.Request;
import me.bytefox.hearthvalley.requests.RequestState;
import me.bytefox.hearthvalley.requests.RequestThings;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What of the colony's requests a player's book shows, from the asking to the end. */
class BookRequestsScenariosTest {
    private Stage stage;
    private ICitizenData anna;
    private ICitizenData bert;
    private ServerPlayer sam;

    @BeforeEach
    void open() throws ReflectiveOperationException {
        stage = new Stage("Anna", "Bert", "Cora", "Dora");
        anna = stage.citizens.get(0);
        bert = stage.citizens.get(1);
        sam = mock(ServerPlayer.class, RETURNS_DEEP_STUBS);
        UUID id = new UUID(0, 2);
        when(sam.getUUID()).thenReturn(id);
        when(sam.getGameProfile()).thenReturn(new GameProfile(id, "Sam"));
        var level = stage.level();
        when(sam.level()).thenReturn(level);
        when(sam.serverLevel()).thenReturn(level);
        when(stage.colony.getPermissions().getRank(sam)).thenReturn(new Rank(IPermissions.FRIEND_RANK_ID, "Friend", false));
        stage.member(id, IPermissions.FRIEND_RANK_ID);
        stage.others.add(sam);
        var bag = stage.inventory(stage.player.getUUID());
        when(stage.player.getInventory()).thenReturn(bag);
    }

    @AfterEach
    void close() {
        assertEquals(List.of(), stage.warnings);
        stage.close();
    }

    private Request asked(ICitizenData author, String kind, Difficulty difficulty) {
        Errand errand = stage.requests.errands.get(kind);
        return stage.requests.requests.ask(author, errand, difficulty).orElseThrow();
    }

    private void answer(ServerPlayer player, Request request, Answer answer) {
        stage.requests.talk.answer(player, request.id(), answer);
    }

    private List<Asked> seen(ServerPlayer player) {
        return stage.book.contents(player, stage.colony).requests().all();
    }

    private Asked one(ServerPlayer player) {
        assertEquals(1, seen(player).size());
        return seen(player).get(0);
    }

    /** The day ends, played in the colony by the player. */
    private void day() {
        stage.requests.days.stayed(stage.player, stage.calendarTable.nearTicks());
        stage.nextDay();
    }

    /** No new ones by themselves: the tests ask for theirs. */
    private Asked of(Request request) {
        return seen(stage.player).stream().filter(one -> one.author() == Integer.parseInt(request.citizen().replaceAll(".*:", ""))).findFirst().orElseThrow();
    }

    @Test
    void aFreeOneSaysWhoAsksForWhatAndTillWhen() {
        asked(anna, "practice", Difficulty.MEDIUM);
        Asked free = one(stage.player);
        assertEquals(Standing.FREE, free.standing());
        assertEquals("practice", free.kind());
        assertEquals(anna.getId(), free.author());
        assertEquals("Anna", free.name());
        assertEquals(4, free.count());
        assertEquals(Items.LANTERN, free.icon().getItem());
        assertEquals(1, free.due(), "there today and tomorrow");
        day();
        assertEquals(0, one(stage.player).due(), "the last day");
        day();
        assertEquals(List.of(), seen(stage.player));
    }

    @Test
    void theBookKnowsTheRulesItNames() {
        MayorBook.Board board = stage.book.contents(stage.player, stage.colony).requests();
        assertEquals(2, board.most());
        assertEquals(2, board.freeDays());
        assertEquals(14, board.waryDays());
    }

    @Test
    void theTermIsCountedDownToTheDayItEndsOn() {
        Request request = asked(anna, "practice", Difficulty.EASY);
        answer(stage.player, request, Answer.TAKE);
        for (int due = 3; due >= 0; due--) {
            assertEquals(RequestState.TAKEN, request.state());
            assertEquals(Standing.MINE, of(request).standing());
            assertEquals(due, of(request).due());
            day();
        }
        assertEquals(RequestState.FAILED, request.state(), "that was the last day");
        assertEquals(Standing.FAILED, of(request).standing());
        day();
        assertTrue(seen(stage.player).stream().noneMatch(one -> one.standing() == Standing.FAILED), "a day is enough to see it");
    }

    @Test
    void anotherPlayerSeesWhoTookItAndNoMore() {
        Request request = asked(anna, "practice", Difficulty.HARD);
        answer(sam, request, Answer.TAKE);
        Asked taken = one(stage.player);
        assertEquals(Standing.OTHERS, taken.standing());
        assertEquals("Sam", taken.taker());
        assertEquals(List.of(), taken.money());
        assertEquals(null, taken.whose());
        assertEquals(Standing.MINE, one(sam).standing());
    }

    /** Not even how many mistakes they made with those who quarrel, though the page doesn't show it. */
    @Test
    void anothersMistakesAreNotSent() {
        stage.bonds.nudge(anna, stage.citizens.get(1), -60);
        Request request = asked(anna, "reconcile", Difficulty.HARD);
        answer(sam, request, Answer.TAKE);
        assertEquals(3, one(sam).allowed());
        assertEquals(0, one(stage.player).allowed());
        assertEquals(0, one(stage.player).mistakes());
    }

    @Test
    void whatIsInTheBagCounts() {
        things("\"minecraft:lantern\": 4");
        Request request = asked(anna, "bring", Difficulty.MEDIUM);
        answer(stage.player, request, Answer.TAKE);
        assertEquals(0, one(stage.player).have());
        stage.player.getInventory().add(new ItemStack(Items.LANTERN, 3));
        assertEquals(3, one(stage.player).have());
        stage.player.getInventory().add(new ItemStack(Items.LANTERN, 9));
        assertEquals(4, one(stage.player).have(), "no more than needed");
    }

    @Test
    void whatTheAuthorWouldNotTakeDoesNotCount() {
        things("\"minecraft:shears\": 1");
        Request request = asked(anna, "bring", Difficulty.MEDIUM);
        answer(stage.player, request, Answer.TAKE);
        ItemStack worn = new ItemStack(Items.SHEARS);
        worn.setDamageValue(worn.getMaxDamage() - 1);
        stage.player.getInventory().add(worn);
        assertEquals(0, one(stage.player).have());
        stage.player.getInventory().add(new ItemStack(Items.SHEARS));
        assertEquals(1, one(stage.player).have());
    }

    @Test
    void whatIsToBeTakenToOthersIsCountedToo() {
        things("\"minecraft:apple\": 2");
        stage.citizens.stream().skip(1).forEach(citizen -> stage.bonds.nudge(anna, citizen, 60));
        Request request = asked(anna, "deliver", Difficulty.MEDIUM);
        answer(stage.player, request, Answer.TAKE);
        Asked mine = one(stage.player);
        assertEquals(3, mine.people().size());
        assertEquals(2, mine.icon().getCount(), "for each");
        assertEquals(6, mine.have());
        stage.player.getInventory().clearContent();
        assertEquals(0, one(stage.player).have(), "lost");
    }

    /** Colonists have only these to ask for and to give. */
    private void things(String list) {
        stage.requestThings = RequestThings.parse("""
                {"format": 1, "bring": {"restDays": 14, "byCharacter": 0, "nether": [], "jobs": {}, "characters": {},
                "anyone": {"medium": {%1$s}}}, "deliver": {"groups": [], "anyone": {%1$s}}}""".formatted(list));
    }

    @Test
    void theThingIsASurpriseAndItsTradeIsnt() {
        asked(anna, "practice", Difficulty.HARD);
        Asked hard = one(stage.player);
        assertTrue(hard.money().stream().mapToInt(ItemStack::getCount).sum() >= 20);
        assertEquals("Anna", hard.whose().getString(), "no trade: theirs by name");
        assertTrue(hard.money().stream().allMatch(stack -> stack.is(Items.EMERALD)));
    }

    @Test
    void aDoneOneWaitsWithoutATerm() {
        Request request = asked(anna, "check_on", Difficulty.EASY);
        assertEquals(1, one(stage.player).people().size());
        answer(stage.player, request, Answer.TAKE);
        stage.requests.requests.done(request);
        assertEquals(Standing.DONE, one(stage.player).standing());
        answer(stage.player, request, Answer.SHOWN);
        assertEquals(List.of(), seen(stage.player));
    }

    /** What is done waits for its reward as long as it takes: no days are left to anybody's eyes. */
    @Test
    void aDoneOneHasNoTermForAnyone() {
        Request request = asked(anna, "practice", Difficulty.EASY);
        answer(sam, request, Answer.TAKE);
        assertEquals(3, one(stage.player).due());
        stage.requests.requests.done(request);
        assertEquals(Standing.OTHERS, one(stage.player).standing());
        assertEquals(Asked.NO_TERM, one(stage.player).due());
        assertEquals(Asked.NO_TERM, one(sam).due());
    }

    /** What the page is told of a delivery with nobody left to go to: the thing, and no names. */
    @Test
    void aDeliveryThatIsDoneStillHasItsThing() {
        things("\"minecraft:apple\": 2");
        stage.citizens.stream().skip(1).forEach(citizen -> stage.bonds.nudge(anna, citizen, 60));
        Request request = asked(anna, "deliver", Difficulty.EASY);
        answer(stage.player, request, Answer.TAKE);
        int to = request.data().getList("to", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0).getInt("citizen");
        stage.requests.talk.answer(stage.player, request.id(), to, Answer.HAND_OVER);
        for (Asked done : List.of(one(sam), one(stage.player))) {
            assertEquals("", done.what().getString());
            assertEquals(Items.APPLE, done.icon().getItem());
        }
    }

    @Test
    void whoeverWasLetDownAsksThisPlayerNothing() {
        Request first = asked(anna, "practice", Difficulty.EASY);
        answer(stage.player, first, Answer.TAKE);
        stage.requests.requests.fail(first);
        asked(anna, "practice", Difficulty.EASY);
        assertEquals(List.of(Standing.FAILED), seen(stage.player).stream().map(Asked::standing).toList());
        assertEquals(List.of(Standing.FREE), seen(sam).stream().map(Asked::standing).toList());
    }

    @Test
    void oneThatIsOverWithoutThePlayerSaysWhyForADay() {
        Request request = asked(anna, "practice", Difficulty.EASY);
        answer(stage.player, request, Answer.TAKE);
        stage.requests.requests.close(request, Ending.NEEDED_GONE);
        assertEquals(Standing.CLOSED, one(stage.player).standing());
        assertEquals(Ending.NEEDED_GONE, one(stage.player).ending());
        assertEquals(List.of(), seen(sam));
        stage.nextDay();
        assertEquals(List.of(), seen(stage.player));
    }

    @Test
    void whatThePlayerRefusedOrGaveUpIsGoneAtOnce() {
        answer(stage.player, asked(anna, "practice", Difficulty.EASY), Answer.DECLINE);
        Request second = asked(bert, "practice", Difficulty.EASY);
        answer(stage.player, second, Answer.TAKE);
        answer(stage.player, second, Answer.GIVE_UP);
        answer(stage.player, second, Answer.SURE);
        assertEquals(RequestState.CLOSED, second.state());
        assertEquals(List.of(), seen(stage.player));
    }

    @Test
    void aCharacterIsKnownFromTheFirstTalk() {
        var before = stage.book.contents(stage.player, stage.colony).album();
        assertTrue(before.stream().allMatch(known -> known.character().isEmpty()));
        stage.friendship.talked(anna, stage.player.getUUID());
        var after = stage.book.contents(stage.player, stage.colony).album();
        assertEquals(List.of(stage.personalities.archetype(anna).id()), after.stream().map(MayorBook.Known::character).filter(id -> !id.isEmpty()).toList());
    }
}
