package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.colony.permissions.Rank;
import com.mojang.authlib.GameProfile;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.api.event.RequestClosed;
import me.bytefox.hearthvalley.api.event.RequestFailed;
import me.bytefox.hearthvalley.content.ContentLibrary;
import me.bytefox.hearthvalley.gifts.Taste;
import me.bytefox.hearthvalley.requests.Answer;
import me.bytefox.hearthvalley.requests.Difficulty;
import me.bytefox.hearthvalley.requests.Errand;
import me.bytefox.hearthvalley.requests.Need;
import me.bytefox.hearthvalley.requests.Progress;
import me.bytefox.hearthvalley.requests.Request;
import me.bytefox.hearthvalley.requests.RequestData;
import me.bytefox.hearthvalley.requests.RequestKind;
import me.bytefox.hearthvalley.requests.RequestState;
import me.bytefox.hearthvalley.requests.RequestTalk.Reply;
import me.bytefox.hearthvalley.requests.RequestThings;
import me.bytefox.hearthvalley.requests.WindowEntry;
import me.bytefox.hearthvalley.requests.WindowEntry.Mark;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.item.component.WritableBookContent;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** "Take this to Bert" and "bring me some lanterns", from the morning they are asked to the thanks (HV-79). */
class CarryAndBringScenariosTest {
    private Stage stage;
    private ICitizenData anna;
    private ICitizenData bert;
    private ICitizenData cora;
    private ICitizenData dora;
    private ServerPlayer sam;
    private Inventory bag;
    private Inventory sams;
    /** The saved requests as the server has them now. */
    private RequestData data;
    private final List<RequestClosed> closed = new ArrayList<>();
    private final List<RequestFailed> failed = new ArrayList<>();

    @BeforeEach
    void open() throws ReflectiveOperationException {
        stage = new Stage("Anna", "Bert", "Cora", "Dora", "Emil");
        anna = stage.citizens.get(0);
        bert = stage.citizens.get(1);
        cora = stage.citizens.get(2);
        dora = stage.citizens.get(3);
        stage.citizens.forEach(citizen -> {
            stage.personalities.setArchetype(citizen, "optimist");
            stage.job(citizen, null);
        });
        stage.events.on(RequestClosed.class, closed::add);
        stage.events.on(RequestFailed.class, failed::add);
        data = stage.requestData;
        bag = bag(stage.player);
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
        sams = bag(sam);
    }

    @AfterEach
    void close() {
        Dice.use(null);
        assertEquals(List.of(), stage.warnings);
        stage.close();
    }

    private static Inventory bag(ServerPlayer player) {
        Inventory bag = new Inventory(player);
        when(player.getInventory()).thenReturn(bag);
        when(player.hasInfiniteMaterials()).thenReturn(false);
        return bag;
    }

    private Errand errand(String kind) {
        return stage.requests.errands.get(kind);
    }

    /** The lists have only these: {@code "minecraft:bread": 1}. */
    private void only(String give, String bring) {
        stage.requestThings = RequestThings.parse("""
                {"format": 1, "bring": {"restDays": 14, "byCharacter": 0.33, "nether": ["minecraft:quartz"], "jobs": {}, "characters": {},
                "anyone": {"easy": {%2$s}, "medium": {%2$s}, "hard": {%2$s}}}, "deliver": {"groups": [], "anyone": {%1$s}}}""".formatted(give, bring));
    }

    private void friends(ICitizenData... others) {
        for (ICitizenData other : others) {
            stage.bonds.nudge(anna, other, 60);
        }
    }

    private Request deliver(Difficulty difficulty) {
        return stage.requests.requests.ask(anna, errand("deliver"), difficulty).orElseThrow();
    }

    /** Anna gives this for Bert, or one each for Bert, Cora and Dora. */
    private Request deliver(Difficulty difficulty, String things) {
        only(things, "\"minecraft:lantern\": 6");
        friends(bert);
        if (difficulty == Difficulty.MEDIUM) {
            friends(cora, dora);
        }
        return deliver(difficulty);
    }

    private Request bring(String things) {
        only("\"minecraft:bread\": 1", things);
        return stage.requests.requests.ask(anna, errand("bring"), Difficulty.MEDIUM).orElseThrow();
    }

    private Request take(ServerPlayer player, Request request) {
        stage.requests.talk.answer(player, request.id(), Answer.TAKE);
        assertEquals(RequestState.TAKEN, request.state());
        return request;
    }

    private Reply answer(Request request, Answer answer) {
        return stage.requests.talk.answer(stage.player, request.id(), answer);
    }

    private Reply give(ServerPlayer player, Request request, ICitizenData to) {
        return stage.requests.talk.answer(player, request.id(), to.getId(), Answer.HAND_OVER);
    }

    private static String said(Component words) {
        return ((TranslatableContents) words.getContents()).getKey().replace("hearthvalley.line.request.", "")
                .replaceAll("(\\.(cheerful|optimist))?\\.\\d+(\\.f)?$", "");
    }

    private WindowEntry sees(ServerPlayer player, ICitizenData citizen) {
        return WindowEntry.of(stage.requests.talk.entries(citizen), player.getUUID());
    }

    private Progress progress(Request request) {
        return stage.requests.requests.errand(request).progress(request);
    }

    private Request restart(Request request) {
        data = RequestData.factory().deserializer().apply(data.save(new CompoundTag(), RegistryAccess.EMPTY), RegistryAccess.EMPTY);
        stage.requests.requests.attach(data);
        return stage.requests.requests.get(request.id());
    }

    private void day(ServerPlayer... players) {
        for (ServerPlayer player : players) {
            stage.requests.days.stayed(player, stage.calendarTable.nearTicks());
        }
        stage.nextDay();
    }

    private void put(Item item, int count) {
        bag.add(new ItemStack(item, count));
        stage.requests.days.refresh();
    }

    private void lose(Item item) {
        bag.items.replaceAll(stack -> stack.is(item) ? ItemStack.EMPTY : stack);
        stage.requests.days.refresh();
    }

    private int rapport(ServerPlayer player) {
        return stage.friendship.rapport(anna, player.getUUID());
    }

    private Set<Integer> to(Request request) {
        return Set.copyOf(progress(request).people().stream().map(Progress.Person::citizen).toList());
    }

    private static ItemStack enchanted(Item item) {
        ItemStack stack = new ItemStack(item);
        ItemEnchantments.Mutable enchantments = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        enchantments.set(Holder.direct(mock(Enchantment.class)), 1);
        stack.set(DataComponents.ENCHANTMENTS, enchantments.toImmutable());
        assertTrue(stack.isEnchanted());
        return stack;
    }

    private static ItemStack worn(Item item, int damage) {
        ItemStack stack = new ItemStack(item);
        stack.setDamageValue(damage);
        return stack;
    }

    @Test
    void bothKindsComeInTheMorningByThemselves() {
        friends(bert, cora, dora);
        Set<String> expected = Set.of("bring easy", "bring medium", "bring hard", "deliver easy", "deliver medium");
        Set<String> kinds = new HashSet<>();
        // The dice are real: long enough for the rarest, which only Anna can ask.
        for (int i = 0; i < 60 || i < 1000 && !kinds.containsAll(expected); i++) {
            day(stage.player);
            stage.requests.days.check();
            stage.requests.requests.in(Stage.COLONY).forEach(request -> kinds.add(request.kind() + " " + request.difficulty().id()));
        }
        assertTrue(kinds.containsAll(expected), "" + kinds);
        assertFalse(kinds.contains("deliver hard"));
    }

    // Take this to them

    @Test
    void aThingIsTakenToOneAndTheAuthorThanks() {
        Request request = deliver(Difficulty.EASY, "\"minecraft:apple\": 2");
        assertEquals(Set.of(bert.getId()), to(request));
        assertEquals("offer.deliver", said(sees(stage.player, anna).words()));
        Need need = sees(stage.player, anna).need().orElseThrow();
        assertEquals("hearthvalley.request.need.to", need.key());
        assertEquals("Bert", need.what().getString());
        assertTrue(need.icon().is(Items.APPLE) && need.icon().getCount() == 2);
        assertEquals(0, bag.countItem(Items.APPLE), "nothing before the promise");
        assertNull(sees(stage.player, bert));

        assertEquals("agreed.deliver", said(answer(request, Answer.TAKE).words()));
        assertEquals(2, bag.countItem(Items.APPLE));
        assertEquals("remind.deliver", said(sees(stage.player, anna).words()));
        assertEquals(List.of(Answer.STILL, Answer.GIVE_UP), sees(stage.player, anna).answers());
        assertEquals(new Progress.Goods(Items.APPLE, 2, 2), progress(request).goods().orElseThrow());
        WindowEntry entry = sees(stage.player, bert);
        assertEquals(Mark.TAKEN, entry.mark());
        assertEquals("deliver.guess", said(entry.words()));
        assertEquals(List.of(Answer.HAND_OVER), entry.answers());
        assertNull(sees(sam, bert), "it is its taker's alone");

        Reply received = give(stage.player, request, bert);
        assertEquals("deliver.received", said(received.words()));
        assertEquals(List.of(Answer.WELCOME), received.answers());
        assertEquals(0, bag.countItem(Items.APPLE));
        assertEquals(RequestState.DONE, request.state());
        assertNull(sees(stage.player, bert));
        assertEquals("thanks.deliver", said(sees(stage.player, anna).words()));
        assertEquals(new Progress.Goods(Items.APPLE, 0, 0), progress(request).goods().orElseThrow());
        answer(request, Answer.SHOWN);
        assertEquals(RequestState.HANDED_IN, request.state());
        assertEquals(5, rapport(stage.player));
    }

    @Test
    void oneEachIsTakenToThree() {
        Request request = take(stage.player, deliver(Difficulty.MEDIUM, "\"minecraft:pumpkin_pie\": 1"));
        assertEquals(Set.of(bert.getId(), cora.getId(), dora.getId()), to(request));
        assertEquals(3, bag.countItem(Items.PUMPKIN_PIE));
        give(stage.player, request, cora);
        assertEquals(2, bag.countItem(Items.PUMPKIN_PIE));
        assertTrue(give(stage.player, request, cora).closes(), "one each");
        assertEquals(2, bag.countItem(Items.PUMPKIN_PIE));
        assertEquals(RequestState.TAKEN, request.state());
        assertEquals(Set.of("Bert", "Dora"), Set.of(sees(stage.player, anna).need().orElseThrow().what().getString().split(", ")));
        assertEquals(new Progress.Goods(Items.PUMPKIN_PIE, 2, 2), progress(request).goods().orElseThrow());

        request = restart(request);
        stage.requests.days.refresh();
        assertNull(sees(stage.player, cora), "a restart changes nothing");
        assertNotNull(sees(stage.player, bert));
        give(stage.player, request, bert);
        give(stage.player, request, dora);
        assertEquals(RequestState.DONE, request.state());
        assertEquals(Set.of(bert.getId(), cora.getId(), dora.getId()), errand("deliver").needed(request), "all are remembered");
        answer(request, Answer.SHOWN);
        assertEquals(8, rapport(stage.player));
    }

    /** The window names how many there are for all who wait and for each; to the last of them it is as with one alone. */
    @Test
    void ofAThingForSeveralBothNumbersAreSaid() {
        Request request = deliver(Difficulty.MEDIUM, "\"minecraft:bowl\": 2");
        assertEquals(List.of("hearthvalley.request.need.to_each", 6, 2), numbers(anna));
        take(stage.player, request);
        assertEquals(6, bag.countItem(Items.BOWL));
        give(stage.player, request, cora);
        assertEquals(List.of("hearthvalley.request.need.to_each", 4, 2), numbers(anna));
        give(stage.player, request, bert);
        Need last = sees(stage.player, anna).need().orElseThrow();
        assertEquals("hearthvalley.request.need.to", last.key());
        assertEquals("Dora", last.what().getString());
        assertEquals(2, last.icon().getCount());
    }

    private List<Object> numbers(ICitizenData author) {
        TranslatableContents words = (TranslatableContents) sees(stage.player, author).need().orElseThrow().words().getContents();
        return List.of(words.getKey(), words.getArgs()[1], words.getArgs()[2]);
    }

    /** Friends, and those who are ill, in mourning or lonely; nobody the thing is hateful to, no child. */
    @Test
    void itIsForThoseTheAuthorCaresFor() {
        only("\"minecraft:bread\": 1", "\"minecraft:lantern\": 6");
        assertFalse(errand("deliver").possible(anna, Difficulty.EASY));
        stage.bonds.nudge(anna, bert, 29);
        assertFalse(errand("deliver").possible(anna, Difficulty.EASY), "an acquaintance");
        when(cora.getCitizenDiseaseHandler().isSick()).thenReturn(true);
        assertEquals(Set.of(cora.getId()), to(deliver(Difficulty.EASY)));
        assertFalse(errand("deliver").possible(anna, Difficulty.MEDIUM));
        stage.grief.mourn(dora, stage.citizens.get(4), 3);
        stage.bonds.nudge(anna, bert, 40);
        assertTrue(errand("deliver").possible(anna, Difficulty.MEDIUM));
        assertFalse(errand("deliver").possible(anna, Difficulty.HARD));
        when(bert.isChild()).thenReturn(true);
        assertFalse(errand("deliver").possible(anna, Difficulty.MEDIUM));
    }

    @Test
    void nobodyIsBroughtWhatTheyHate() {
        String hated = stage.gifts.set(bert).items().get(Taste.HATE).getFirst();
        only("\"" + hated + "\": 1", "\"minecraft:lantern\": 6");
        friends(bert);
        assertFalse(errand("deliver").possible(anna, Difficulty.EASY));
    }

    @Test
    void theThingIsByTheAuthorsTrade() {
        stage.job(anna, "fisherman");
        friends(bert);
        Request request = take(stage.player, deliver(Difficulty.EASY));
        assertTrue(bag.countItem(Items.COOKED_COD) + bag.countItem(Items.BOWL) + bag.countItem(Items.STRING) > 0, "" + request);
    }

    @Test
    void withoutRoomForAllOfItItStaysFree() {
        Request request = deliver(Difficulty.MEDIUM, "\"minecraft:iron_shovel\": 1");
        for (int i = 0; i < 34; i++) {
            bag.items.set(i, new ItemStack(Items.DIRT, 64));
        }
        Reply reply = answer(request, Answer.TAKE);
        assertEquals("no_room", said(reply.words()));
        assertEquals(RequestState.FREE, request.state());
        assertEquals(0, bag.countItem(Items.IRON_SHOVEL), "nothing of it is given");
        bag.items.set(0, ItemStack.EMPTY);
        take(stage.player, request);
        assertEquals(3, bag.countItem(Items.IRON_SHOVEL));
    }

    @Test
    void aStackAlreadyThereIsRoomEnough() {
        Request request = deliver(Difficulty.MEDIUM, "\"minecraft:torch\": 8");
        for (int i = 0; i < 36; i++) {
            bag.items.set(i, new ItemStack(Items.DIRT, 64));
        }
        bag.items.set(3, new ItemStack(Items.TORCH, 41));
        assertEquals("no_room", said(answer(request, Answer.TAKE).words()));
        bag.items.set(3, new ItemStack(Items.TORCH, 40));
        take(stage.player, request);
        assertEquals(64, bag.countItem(Items.TORCH));
    }

    @Test
    void whatIsLostCanBeReplacedByAnother() {
        Request request = take(stage.player, deliver(Difficulty.EASY, "\"minecraft:candle\": 1"));
        lose(Items.CANDLE);
        assertNull(sees(stage.player, bert), "nothing to give");
        assertEquals(List.of(Answer.STILL, Answer.LOST), sees(stage.player, anna).answers());
        assertTrue(give(stage.player, request, bert).closes());
        assertEquals(RequestState.TAKEN, request.state());
        stage.requestsShown.clear();
        put(Items.CANDLE, 1);
        assertTrue(stage.requestsShown.contains(bert.getId()), "the mark is back at once");
        assertEquals("deliver.received", said(give(stage.player, request, bert).words()));
    }

    @Test
    void anEnchantedOrWornOneIsNotTheSame() {
        Request request = take(stage.player, deliver(Difficulty.EASY, "\"minecraft:iron_shovel\": 1"));
        lose(Items.IRON_SHOVEL);
        bag.add(enchanted(Items.IRON_SHOVEL));
        bag.add(worn(Items.IRON_SHOVEL, 200));
        stage.requests.days.refresh();
        assertNull(sees(stage.player, bert));
        put(Items.IRON_SHOVEL, 1);
        give(stage.player, request, bert);
        assertEquals(RequestState.DONE, request.state());
        assertEquals(2, bag.countItem(Items.IRON_SHOVEL), "the player's own stay");
    }

    /** A thing with a text, a place or a pattern of its own can't be had again: it goes after the plain ones, like a named one. */
    @Test
    void whatPlayersMadeTheirsStaysWhileThereIsAPlainOne() {
        for (ItemStack own : List.of(manuscript(), boundCompass(), paintedShield())) {
            String thing = "\"" + BuiltInRegistries.ITEM.getKey(own.getItem()) + "\": 1";
            for (String way : List.of("given to them", "given back", "brought")) {
                bag.clearContent();
                bag.items.set(0, own.copy());
                if (way.equals("brought")) {
                    Request request = take(stage.player, bring(thing));
                    bag.items.set(1, new ItemStack(own.getItem()));
                    answer(request, Answer.HAND_OVER);
                    assertEquals(RequestState.HANDED_IN, request.state());
                } else {
                    Request request = take(stage.player, deliver(Difficulty.EASY, thing));
                    assertEquals(2, bag.countItem(own.getItem()));
                    if (way.equals("given back")) {
                        answer(request, Answer.GIVE_UP);
                        answer(request, Answer.SURE);
                    } else {
                        give(stage.player, request, bert);
                        answer(request, Answer.SHOWN);
                    }
                    assertFalse(request.state().open());
                }
                assertEquals(1, bag.countItem(own.getItem()), own + " " + way);
                assertTrue(ItemStack.isSameItemSameComponents(own, bag.items.getFirst()), own + " " + way);
            }
        }
    }

    @Test
    void wearAloneMakesNothingTheirs() {
        Request request = take(stage.player, bring("\"minecraft:shield\": 1"));
        bag.items.set(0, paintedShield());
        bag.items.set(1, worn(Items.SHIELD, 100));
        answer(request, Answer.HAND_OVER);
        assertEquals(RequestState.HANDED_IN, request.state());
        assertEquals(1, bag.countItem(Items.SHIELD));
        assertTrue(bag.items.getFirst().has(DataComponents.BASE_COLOR), "the used one is as good as new, the painted one stays");
    }

    private static ItemStack manuscript() {
        ItemStack book = new ItemStack(Items.WRITABLE_BOOK);
        book.set(DataComponents.WRITABLE_BOOK_CONTENT, new WritableBookContent(List.of(Filterable.passThrough("My diary"))));
        return book;
    }

    private static ItemStack boundCompass() {
        ItemStack compass = new ItemStack(Items.COMPASS);
        compass.set(DataComponents.LODESTONE_TRACKER, new LodestoneTracker(Optional.of(GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO)), true));
        return compass;
    }

    private static ItemStack paintedShield() {
        ItemStack shield = new ItemStack(Items.SHIELD);
        shield.set(DataComponents.BASE_COLOR, DyeColor.RED);
        return shield;
    }

    // Nobody keeps the author's things for nothing

    @Test
    void aRefusedOneGivesNothing() {
        Request request = deliver(Difficulty.EASY, "\"minecraft:bread\": 1");
        answer(request, Answer.DECLINE);
        assertEquals(RequestState.CLOSED, request.state());
        assertEquals(0, bag.countItem(Items.BREAD));
        assertTrue(answer(request, Answer.TAKE).closes());
        assertEquals(0, bag.countItem(Items.BREAD));
    }

    @Test
    void whoGivesUpGivesTheThingBack() {
        Request request = take(stage.player, deliver(Difficulty.EASY, "\"minecraft:bread\": 1"));
        assertEquals("drop.return", said(answer(request, Answer.GIVE_UP).words()));
        assertEquals("drop.done", said(answer(request, Answer.SURE).words()));
        assertEquals(0, bag.countItem(Items.BREAD));
        assertEquals("given_up", request.ending());
        assertEquals(-1, rapport(stage.player));
        assertEquals(List.of(), failed);
    }

    @Test
    void whoGivesUpWithoutTheThingFails() {
        Request request = take(stage.player, deliver(Difficulty.EASY, "\"minecraft:bread\": 1"));
        lose(Items.BREAD);
        assertEquals("drop.ask", said(answer(request, Answer.LOST).words()));
        assertEquals("drop.lost", said(answer(request, Answer.SURE).words()));
        assertEquals(RequestState.FAILED, request.state());
        assertEquals(-2, rapport(stage.player));
        assertEquals(1, failed.size());
        assertNull(sees(stage.player, anna), "they have said it already");
        assertTrue(answer(request, Answer.SURE).closes());
        assertEquals(-2, rapport(stage.player), "once");
    }

    /** Hidden between the question and the answer: the bag is looked into again. */
    @Test
    void theThingHiddenAtTheLastMomentIsMissed() {
        Request request = take(stage.player, deliver(Difficulty.EASY, "\"minecraft:bread\": 1"));
        assertEquals("drop.return", said(answer(request, Answer.GIVE_UP).words()));
        bag.clearContent();
        assertEquals("drop.lost", said(answer(request, Answer.SURE).words()));
        assertEquals(RequestState.FAILED, request.state());
    }

    @Test
    void someOfTheThingsBackIsNotAllOfThem() {
        Request request = take(stage.player, deliver(Difficulty.MEDIUM, "\"minecraft:pumpkin_pie\": 1"));
        give(stage.player, request, bert);
        lose(Items.PUMPKIN_PIE);
        put(Items.PUMPKIN_PIE, 1);
        assertEquals(List.of(Answer.STILL, Answer.LOST), sees(stage.player, anna).answers());
        answer(request, Answer.LOST);
        answer(request, Answer.SURE);
        assertEquals(RequestState.FAILED, request.state());
        assertEquals(1, bag.countItem(Items.PUMPKIN_PIE), "and the one left isn't taken");
    }

    @Test
    void afterOneIsGivenOnlyTheRestIsOwed() {
        Request request = take(stage.player, deliver(Difficulty.MEDIUM, "\"minecraft:pumpkin_pie\": 1"));
        give(stage.player, request, bert);
        answer(request, Answer.GIVE_UP);
        answer(request, Answer.SURE);
        assertEquals("given_up", request.ending());
        assertEquals(0, bag.countItem(Items.PUMPKIN_PIE));
    }

    @Test
    void theTimeUpIsAFailure() {
        Request request = take(stage.player, deliver(Difficulty.MEDIUM, "\"minecraft:bread\": 1"));
        for (int i = 0; i < 30 && request.state() == RequestState.TAKEN; i++) {
            day(stage.player);
        }
        assertEquals(RequestState.FAILED, request.state());
        assertEquals(-4, rapport(stage.player));
        assertTrue(give(stage.player, request, bert).closes());
        assertEquals(3, bag.countItem(Items.BREAD));
        assertFalse(stage.requests.requests.asks(anna, stage.player.getUUID()), "and they give this player nothing for a while");
    }

    @Test
    void daysAwayDontCount() {
        Request request = take(stage.player, deliver(Difficulty.EASY, "\"minecraft:bread\": 1"));
        stage.offline = true;
        for (int i = 0; i < 30; i++) {
            day(sam);
            stage.requests.days.refresh();
        }
        request = restart(request);
        assertEquals(RequestState.TAKEN, request.state());
        stage.offline = false;
        stage.requests.days.refresh();
        give(stage.player, request, bert);
        assertEquals(RequestState.DONE, request.state());
    }

    @Test
    void theAuthorsDeathClosesIt() {
        Request request = take(stage.player, deliver(Difficulty.EASY, "\"minecraft:bread\": 1"));
        stage.afterlife.died(anna, stage.now());
        assertEquals("author_gone", request.ending());
        assertEquals(List.of(), failed);
        assertNull(sees(stage.player, bert));
        assertTrue(give(stage.player, request, bert).closes());
    }

    @Test
    void theDeathOfTheOnlyOneClosesIt() {
        Request request = take(stage.player, deliver(Difficulty.EASY, "\"minecraft:bread\": 1"));
        stage.afterlife.died(bert, stage.now());
        assertEquals("needed_gone", closed.getLast().reason());
        assertEquals(RequestState.CLOSED, request.state());
        assertEquals(0, rapport(stage.player));
    }

    @Test
    void theOthersOfThreeAreEnough() {
        Request request = take(stage.player, deliver(Difficulty.MEDIUM, "\"minecraft:bread\": 1"));
        give(stage.player, request, bert);
        stage.afterlife.died(cora, stage.now());
        assertEquals(RequestState.TAKEN, request.state());
        assertEquals(Set.of(bert.getId(), dora.getId()), errand("deliver").needed(request));
        assertEquals(new Progress.Goods(Items.BREAD, 1, 1), progress(request).goods().orElseThrow());
        assertEquals(List.of(Answer.STILL, Answer.GIVE_UP), sees(stage.player, anna).answers(), "the one for the dead is still in the bag");
        lose(Items.BREAD);
        put(Items.BREAD, 1);
        assertEquals(List.of(Answer.STILL, Answer.LOST), sees(stage.player, anna).answers(), "and it is the author's");
        stage.afterlife.died(dora, stage.now());
        assertEquals(RequestState.DONE, request.state(), "whoever is left has theirs");
        answer(request, Answer.SHOWN);
        assertEquals(RequestState.HANDED_IN, request.state());
    }

    /** Bert dies while nobody has taken it: the window asks for two pies, so two are given, and two are all that is owed. */
    @Test
    void whoDiedBeforeItWasTakenGetsNothing() {
        Request request = deliver(Difficulty.MEDIUM, "\"minecraft:pumpkin_pie\": 1");
        stage.afterlife.died(bert, stage.now());
        assertEquals(RequestState.FREE, request.state());
        assertEquals(2, stage.requests.requests.errand(request).need(request).orElseThrow().count());
        take(stage.player, request);
        assertEquals(2, bag.countItem(Items.PUMPKIN_PIE));
        assertEquals("drop.return", said(answer(request, Answer.GIVE_UP).words()));
        answer(request, Answer.SURE);
        assertEquals("given_up", request.ending());
        assertEquals(0, bag.countItem(Items.PUMPKIN_PIE));
    }

    @Test
    void whoHadTheirsAndIsBroughtBackHadAPartInIt() {
        Request request = take(stage.player, deliver(Difficulty.MEDIUM, "\"minecraft:bread\": 1"));
        give(stage.player, request, bert);
        stage.afterlife.died(bert, stage.now());
        stage.citizens.remove(bert);
        ICitizenData zoe = stage.newcomer(bert.getId(), "Zoe");
        stage.sweep();
        assertEquals(Set.of(cora.getId(), dora.getId()), errand("deliver").needed(request));
        ICitizenData back = stage.resurrected(40, "Bert");
        give(stage.player, request, cora);
        give(stage.player, request, dora);
        assertEquals(RequestState.DONE, request.state());
        answer(request, Answer.SHOWN);
        assertEquals(1, stage.requests.memory.count(back, stage.player.getUUID(), RequestKind.DELIVER));
        assertEquals(0, stage.requests.memory.count(zoe, stage.player.getUUID(), RequestKind.DELIVER));
    }

    @Test
    void withNobodyLeftOfThreeItIsOff() {
        Request request = take(stage.player, deliver(Difficulty.MEDIUM, "\"minecraft:bread\": 1"));
        stage.afterlife.died(bert, stage.now());
        stage.afterlife.died(cora, stage.now());
        assertEquals(RequestState.TAKEN, request.state());
        stage.afterlife.died(dora, stage.now());
        assertEquals("needed_gone", request.ending());
    }

    @Test
    void onlyItsTakerCarriesIt() {
        Request request = take(sam, deliver(Difficulty.EASY, "\"minecraft:bread\": 1"));
        assertEquals(1, sams.countItem(Items.BREAD));
        put(Items.BREAD, 1);
        answer(request, Answer.TAKE);
        assertEquals(1, bag.countItem(Items.BREAD), "the second gets nothing");
        assertTrue(give(stage.player, request, bert).closes());
        assertEquals(1, bag.countItem(Items.BREAD));
        give(sam, request, bert);
        assertEquals(RequestState.DONE, request.state());
        assertTrue(give(sam, request, bert).closes());
    }

    @Test
    void whoSleepsGetsTheirsInTheMorning() {
        Request request = take(stage.player, deliver(Difficulty.EASY, "\"minecraft:bread\": 1"));
        stage.asleep.add(bert.getId());
        assertTrue(give(stage.player, request, bert).closes());
        assertEquals(1, bag.countItem(Items.BREAD));
        stage.asleep.clear();
        give(stage.player, request, bert);
        assertEquals(RequestState.DONE, request.state());
    }

    // Bring me this

    @Test
    void whatIsBroughtIsHandedOverAtOnce() {
        Request request = bring("\"minecraft:lantern\": 6");
        assertTrue(said(sees(stage.player, anna).words()).startsWith("offer.bring"));
        assertEquals(Need.THING, sees(stage.player, anna).need().orElseThrow().key());
        assertEquals(6, sees(stage.player, anna).need().orElseThrow().count());
        assertTrue(said(answer(request, Answer.TAKE).words()).startsWith("agreed.bring"));
        put(Items.LANTERN, 5);
        assertEquals(new Progress.Goods(Items.LANTERN, 5, 6), progress(request).goods().orElseThrow());
        assertEquals(Mark.TAKEN, sees(stage.player, anna).mark());
        answer(request, Answer.HAND_OVER);
        assertEquals(5, bag.countItem(Items.LANTERN), "all or nothing");
        stage.requestsShown.clear();
        put(Items.LANTERN, 3);
        assertTrue(stage.requestsShown.contains(anna.getId()));
        assertEquals(new Progress.Goods(Items.LANTERN, 6, 6), progress(request).goods().orElseThrow());
        assertEquals(List.of(Answer.HAND_OVER, Answer.STILL), sees(stage.player, anna).answers());
        assertTrue(said(answer(request, Answer.HAND_OVER).words()).startsWith("thanks.bring"));
        assertEquals(2, bag.countItem(Items.LANTERN), "no more than asked for");
        assertEquals(RequestState.HANDED_IN, request.state());
        assertEquals(8, rapport(stage.player));
        assertTrue(answer(request, Answer.HAND_OVER).closes());
        assertEquals(2, bag.countItem(Items.LANTERN));
        assertEquals(8, rapport(stage.player));
        assertEquals(new Progress.Goods(Items.LANTERN, 6, 6), progress(request).goods().orElseThrow());
    }

    @Test
    void itOutlivesARestart() {
        Request request = take(stage.player, bring("\"minecraft:lantern\": 6"));
        put(Items.LANTERN, 6);
        request = restart(request);
        stage.requests.days.refresh();
        assertEquals(Mark.READY, sees(stage.player, anna).mark());
        answer(request, Answer.HAND_OVER);
        assertEquals(RequestState.HANDED_IN, restart(request).state());
        assertEquals(0, bag.countItem(Items.LANTERN));
    }

    @Test
    void twoPlayersCantHandItInTwice() {
        Request request = take(sam, bring("\"minecraft:lantern\": 6"));
        put(Items.LANTERN, 6);
        sams.add(new ItemStack(Items.LANTERN, 6));
        answer(request, Answer.HAND_OVER);
        assertEquals(6, bag.countItem(Items.LANTERN));
        assertEquals(RequestState.TAKEN, request.state());
        stage.requests.talk.answer(sam, request.id(), Answer.HAND_OVER);
        assertEquals(RequestState.HANDED_IN, request.state());
        answer(request, Answer.HAND_OVER);
        assertEquals(6, bag.countItem(Items.LANTERN));
        assertEquals(0, sams.countItem(Items.LANTERN));
    }

    @Test
    void theirOwnOnesAreTakenLastAndWhatIsWornNever() {
        Request request = take(stage.player, bring("\"minecraft:iron_helmet\": 1"));
        bag.armor.set(3, new ItemStack(Items.IRON_HELMET));
        stage.requests.days.refresh();
        assertEquals(Mark.TAKEN, sees(stage.player, anna).mark(), "not off the player's head");
        ItemStack named = new ItemStack(Items.IRON_HELMET);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Lucky"));
        bag.items.set(0, enchanted(Items.IRON_HELMET));
        bag.items.set(1, named);
        bag.offhand.set(0, new ItemStack(Items.IRON_HELMET));
        stage.requests.days.refresh();
        answer(request, Answer.HAND_OVER);
        assertEquals(RequestState.HANDED_IN, request.state());
        assertTrue(bag.offhand.getFirst().isEmpty());
        assertTrue(!bag.items.get(0).isEmpty() && !bag.items.get(1).isEmpty() && !bag.armor.get(3).isEmpty());
    }

    @Test
    void anEnchantedOneWillDo() {
        Request request = take(stage.player, bring("\"minecraft:iron_pickaxe\": 1"));
        bag.add(enchanted(Items.IRON_PICKAXE));
        stage.requests.days.refresh();
        answer(request, Answer.HAND_OVER);
        assertEquals(RequestState.HANDED_IN, request.state());
    }

    @Test
    void whatIsMoreThanHalfWornWontDo() {
        Request request = take(stage.player, bring("\"minecraft:iron_pickaxe\": 1"));
        bag.add(worn(Items.IRON_PICKAXE, 126));
        stage.requests.days.refresh();
        assertEquals("worn", said(sees(stage.player, anna).words()));
        assertEquals(List.of(Answer.STILL, Answer.GIVE_UP), sees(stage.player, anna).answers());
        answer(request, Answer.HAND_OVER);
        assertEquals(1, bag.countItem(Items.IRON_PICKAXE));
        bag.add(worn(Items.IRON_PICKAXE, 125));
        stage.requests.days.refresh();
        answer(request, Answer.HAND_OVER);
        assertEquals(RequestState.HANDED_IN, request.state());
        assertEquals(1, bag.countItem(Items.IRON_PICKAXE));
    }

    @Test
    void givingItUpTakesNothing() {
        Request request = take(stage.player, bring("\"minecraft:lantern\": 6"));
        put(Items.LANTERN, 3);
        assertEquals("drop.ask", said(answer(request, Answer.GIVE_UP).words()));
        assertEquals("drop.done", said(answer(request, Answer.SURE).words()));
        assertEquals("given_up", request.ending());
        assertEquals(3, bag.countItem(Items.LANTERN));
    }

    @Test
    void thingsOfModsThatArentThereAreNeverAsked() {
        only("\"nosuchmod:pie\": 1", "\"nosuchmod:pie\": 1");
        friends(bert, cora, dora);
        assertFalse(errand("bring").possible(anna, Difficulty.EASY));
        assertFalse(errand("deliver").possible(anna, Difficulty.EASY));
        only("\"nosuchmod:pie\": 1, \"minecraft:bread\": 1", "\"nosuchmod:pie\": 1, \"minecraft:lantern\": 6");
        for (int i = 0; i < 30; i++) {
            Request request = stage.requests.requests.ask(anna, errand(i % 2 == 0 ? "bring" : "deliver"), Difficulty.EASY).orElseThrow();
            assertEquals(Set.of(i % 2 == 0 ? Items.LANTERN : Items.BREAD), errand(request.kind()).things(request));
            stage.requests.requests.close(request, "test");
        }
    }

    @Test
    void theNethersThingsAreAskedOnlyOfWhoHasBeenThere() {
        only("\"minecraft:bread\": 1", "\"minecraft:quartz\": 16");
        assertFalse(errand("bring").possible(anna, Difficulty.HARD));
        UUID stranger = new UUID(0, 5);
        stage.beenToNether.add(stranger);
        assertFalse(errand("bring").possible(anna, Difficulty.HARD));
        stage.beenToNether.add(sam.getUUID());
        assertTrue(errand("bring").possible(anna, Difficulty.HARD));
        stage.member(sam.getUUID(), IPermissions.NEUTRAL_RANK_ID);
        assertFalse(errand("bring").possible(anna, Difficulty.HARD), "a stranger to the colony now");
    }

    @Test
    void nobodyAsksForWhatTheyDislike() {
        for (Taste taste : List.of(Taste.DISLIKE, Taste.HATE)) {
            String item = stage.gifts.set(anna).items().get(taste).getFirst();
            only("\"minecraft:bread\": 1", "\"" + item + "\": 1");
            assertFalse(errand("bring").possible(anna, Difficulty.EASY), item);
        }
    }

    @Test
    void whatNobodyBroughtIsntAskedForTwoWeeks() {
        Request request = bring("\"minecraft:lantern\": 6");
        for (int i = 0; i < 30 && request.state() == RequestState.FREE; i++) {
            stage.nextDay();
        }
        assertEquals("untaken", request.ending());
        restart(request);
        assertFalse(errand("bring").possible(bert, Difficulty.EASY), "nor does a neighbor");
        for (int i = 0; i < 13; i++) {
            stage.nextDay();
        }
        assertFalse(errand("bring").possible(bert, Difficulty.EASY));
        stage.nextDay();
        assertTrue(errand("bring").possible(bert, Difficulty.EASY));

        Request second = take(stage.player, stage.requests.requests.ask(bert, errand("bring"), Difficulty.EASY).orElseThrow());
        stage.requests.requests.fail(second);
        assertFalse(errand("bring").possible(cora, Difficulty.EASY), "nor after a failure");
    }

    @Test
    void aRefusedOrDroppedOneCanBeAskedForAgain() {
        answer(bring("\"minecraft:lantern\": 6"), Answer.DECLINE);
        assertTrue(errand("bring").possible(bert, Difficulty.EASY));
        Request request = take(stage.player, stage.requests.requests.ask(bert, errand("bring"), Difficulty.EASY).orElseThrow());
        answer(request, Answer.GIVE_UP);
        answer(request, Answer.SURE);
        assertTrue(errand("bring").possible(cora, Difficulty.EASY));
    }

    /** By the job as a rule, by the character for a third where it has a list, and by neither for whoever has no trade. */
    @Test
    void whatIsAskedIsByJobAndCharacter() {
        stage.job(anna, "miner");
        var lists = stage.requestThings.bring();
        assertEquals(Set.of("job", "character"), sources(Difficulty.EASY, lists).keySet());
        double share = sources(Difficulty.EASY, lists).get("character") / 600.0;
        assertTrue(share > 0.2 && share < 0.45, "" + share);
        assertEquals(Set.of("job"), sources(Difficulty.HARD, lists).keySet());
        stage.job(anna, null);
        assertEquals(Set.of("anyone", "character"), sources(Difficulty.EASY, lists).keySet());
        assertEquals(Set.of("anyone"), sources(Difficulty.HARD, lists).keySet());
    }

    private Map<String, Integer> sources(Difficulty difficulty, RequestThings.Bring lists) {
        Dice.use(new java.util.Random(5));
        Map<String, Integer> sources = new HashMap<>();
        for (int i = 0; i < 600; i++) {
            Request request = stage.requests.requests.ask(anna, errand("bring"), difficulty).orElseThrow();
            String id = BuiltInRegistries.ITEM.getKey(errand("bring").things(request).iterator().next()).toString();
            int count = errand("bring").need(request).orElseThrow().count();
            var thing = new RequestThings.Thing(id, count);
            var ofJob = Optional.ofNullable(anna.getJob()).map(job -> lists.jobs().get("miner").byDifficulty().get(difficulty)).orElse(List.of());
            sources.merge(ofJob.contains(thing) ? "job" : lists.characters().get("optimist").byDifficulty().getOrDefault(difficulty, List.of()).contains(thing)
                    ? "character" : lists.anyone().byDifficulty().get(difficulty).contains(thing) ? "anyone" : "nowhere", 1, Integer::sum);
            stage.requests.requests.close(request, "test");
        }
        return sources;
    }

    @Test
    void theRewardIsNeverWhatWasAskedFor() {
        for (String kind : List.of("bring", "deliver")) {
            friends(bert, cora, dora);
            for (String job : List.of("miner", "baker", "blacksmith", "enchanter")) {
                stage.job(anna, job);
                for (int i = 0; i < 60; i++) {
                    Request request = stage.requests.requests.ask(anna, errand(kind), Difficulty.EASY).orElseThrow();
                    String asked = BuiltInRegistries.ITEM.getKey(errand(kind).things(request).iterator().next()).toString();
                    assertFalse(request.reward().toString().contains("\"" + asked + "\""), request.reward().toString());
                    stage.requests.requests.close(request, "test");
                }
            }
        }
    }

    @Test
    void thingsThatDontStackAreBroughtOneByOne() {
        Request request = bring("\"minecraft:iron_pickaxe\": 2");
        assertEquals(2, sees(stage.player, anna).need().orElseThrow().count());
        take(stage.player, request);
        bag.add(new ItemStack(Items.IRON_PICKAXE));
        bag.add(new ItemStack(Items.IRON_PICKAXE));
        answer(request, Answer.HAND_OVER);
        assertEquals(RequestState.HANDED_IN, request.state());
        assertEquals(0, IntStream.range(0, 36).filter(slot -> bag.getItem(slot).is(Items.IRON_PICKAXE)).count());
    }
}
