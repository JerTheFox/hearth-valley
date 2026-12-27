package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.content.ContentLibrary;
import me.bytefox.hearthvalley.requests.Answer;
import me.bytefox.hearthvalley.requests.Difficulty;
import me.bytefox.hearthvalley.requests.Payment;
import me.bytefox.hearthvalley.requests.Request;
import me.bytefox.hearthvalley.requests.RequestData;
import me.bytefox.hearthvalley.requests.RequestState;
import me.bytefox.hearthvalley.requests.RequestTable;
import me.bytefox.hearthvalley.requests.TradeRewards.Promised;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What colonists give for a request: promised when they ask, given once when it is handed in (decision-61). */
class RequestRewardScenariosTest {
    private static final Map<String, Item> COINS = Map.of("numismatics:spur", Items.IRON_NUGGET, "numismatics:bevel", Items.GOLD_NUGGET,
            "numismatics:sprocket", Items.COPPER_INGOT, "numismatics:cog", Items.IRON_INGOT);

    private Stage stage;
    private ICitizenData anna;
    private Inventory pockets;
    /** The saved requests as the server has them now. */
    private RequestData data;
    /** What lies at the player's feet, and who may pick it up. */
    private final List<ItemStack> lying = new ArrayList<>();
    private final List<UUID> whose = new ArrayList<>();
    private final List<String> overTheBar = new ArrayList<>();

    @BeforeEach
    void open() throws ReflectiveOperationException {
        stage = new Stage("Anna", "Bert", "Cora");
        anna = stage.citizens.get(0);
        stage.job(anna, "miner");
        data = stage.requestData;
        pockets = new Inventory(stage.player);
        when(stage.player.getInventory()).thenReturn(pockets);
        when(stage.player.hasInfiniteMaterials()).thenReturn(false);
        when(stage.player.drop(any(ItemStack.class), anyBoolean())).thenAnswer(call -> {
            lying.add(call.<ItemStack>getArgument(0).copy());
            ItemEntity thing = mock(ItemEntity.class);
            doAnswer(target -> whose.add(target.getArgument(0))).when(thing).setTarget(any());
            return thing;
        });
        doAnswer(call -> overTheBar.add(call.getArgument(0).toString())).when(stage.player).displayClientMessage(any(Component.class), eq(true));
        Dice.use(new Random(7));
    }

    @AfterEach
    void close() {
        Dice.use(null);
        stage.close();
    }

    private Request ask(Difficulty difficulty) {
        return stage.requests.requests.ask(anna, stage.requests.errands.get("practice"), difficulty).orElseThrow();
    }

    /** Asks until the reward is with a thing or without. */
    private Request ask(Difficulty difficulty, boolean thing) {
        for (int i = 0; i < 200; i++) {
            Request request = ask(difficulty);
            if (promised(request).whose().isPresent() == thing) {
                return request;
            }
            stage.requests.requests.close(request, "test");
        }
        throw new AssertionError("never " + (thing ? "with" : "without") + " a thing");
    }

    private Promised promised(Request request) {
        return stage.requests.rewards.promised(request);
    }

    private void handIn(Request request) {
        stage.requests.talk.answer(stage.player, request.id(), Answer.TAKE);
        stage.requests.requests.done(request);
        stage.requests.talk.answer(stage.player, request.id(), Answer.SHOWN);
        assertEquals(RequestState.HANDED_IN, request.state());
    }

    private int carried() {
        return IntStream.range(0, pockets.getContainerSize()).map(slot -> pockets.getItem(slot).getCount()).sum();
    }

    @Test
    void whatWasPromisedIsWhatComes() {
        Request request = ask(Difficulty.HARD);
        Promised promised = promised(request);
        assertTrue(promised.emeralds() >= 20 && promised.emeralds() <= 32, "" + promised);
        assertEquals(List.of(promised.emeralds()), promised.money().stream().map(ItemStack::getCount).toList());
        assertEquals("com.minecolonies.job.miner", key(promised.whose().orElseThrow()));
        assertEquals(0, carried(), "nothing before it is handed in");

        stage.job(anna, "baker");
        handIn(request);
        assertEquals(promised.emeralds(), pockets.countItem(Items.EMERALD));
        assertTrue(pockets.countItem(Items.AMETHYST_CLUSTER) == 2 || pockets.countItem(Items.TNT) == 2, "a miner's good present, whole: " + pockets.items);
        assertEquals(List.of(), lying);
        assertEquals(List.of(), overTheBar);
    }

    private static String key(Component words) {
        return ((net.minecraft.network.chat.contents.TranslatableContents) words.getContents()).getKey();
    }

    @Test
    void anOrdinaryThingIsHalfAPresentAndInsteadOfThePay() {
        Request request = ask(Difficulty.EASY, true);
        assertEquals(List.of(), promised(request).money());
        handIn(request);
        // The miner's list has lanterns x4 and amethyst shards x4, and it is lanterns that are asked for.
        assertEquals(2, pockets.countItem(Items.AMETHYST_SHARD));
        assertEquals(2, carried());
    }

    @Test
    void theThingAskedForNeverComesNorItsKin() {
        for (int i = 0; i < 30; i++) {
            Request request = ask(Difficulty.EASY, true);
            assertFalse(request.reward().getString("thing").contains("lantern"), "" + request.reward());
            stage.requests.requests.close(request, "test");
        }
        stage.kin.add(Items.AMETHYST_SHARD);
        for (int i = 0; i < 30; i++) {
            Request request = ask(Difficulty.EASY, true);
            assertFalse(request.reward().getString("thing").matches(".*(lantern|amethyst_shard).*"), "" + request.reward());
            stage.requests.requests.close(request, "test");
        }
    }

    @Test
    void withNothingLeftToGiveTheyPay() {
        net.minecraft.core.registries.BuiltInRegistries.ITEM.forEach(stage.kin::add);
        for (int i = 0; i < 30; i++) {
            Request request = ask(Difficulty.EASY);
            assertTrue(promised(request).emeralds() >= 3 && promised(request).whose().isEmpty(), "" + request.reward());
            stage.requests.requests.close(request, "test");
        }
    }

    @Test
    void whoHasNoTradeGivesAThingOfTheirOwn() {
        ICitizenData bert = stage.citizens.get(1);
        when(bert.getJob()).thenReturn(null);
        Request request = stage.requests.requests.ask(bert, stage.requests.errands.get("practice"), Difficulty.HARD).orElseThrow();
        assertEquals("Bert", promised(request).whose().orElseThrow().getString());
        handIn(request);
        assertTrue(carried() > pockets.countItem(Items.EMERALD));
    }

    @Test
    void withNumismaticsTheyPayInItsCoins() {
        stage.coins.putAll(COINS);
        Request request = ask(Difficulty.HARD);
        int spurs = promised(request).emeralds() * 8;
        handIn(request);
        assertEquals(0, pockets.countItem(Items.EMERALD));
        assertEquals(spurs / 64, pockets.countItem(Items.IRON_INGOT));
        assertEquals(spurs, 64 * pockets.countItem(Items.IRON_INGOT) + 16 * pockets.countItem(Items.COPPER_INGOT) + 8 * pockets.countItem(Items.GOLD_NUGGET)
                + pockets.countItem(Items.IRON_NUGGET));
    }

    @Test
    void theSettingsDontTouchWhatIsPromised() {
        Request inEmeralds = ask(Difficulty.MEDIUM);
        stage.coins.putAll(COINS);
        stage.payment = new Payment.Settings(Payment.Currency.NUMISMATICS, 100);
        int emeralds = promised(inEmeralds).emeralds();
        handIn(inEmeralds);
        assertEquals(emeralds, pockets.countItem(Items.EMERALD));

        stage.payment = Payment.Settings.DEFAULT;
        Request inCoins = ask(Difficulty.MEDIUM);
        List<String> money = promised(inCoins).money().stream().map(ItemStack::toString).toList();
        stage.payment = new Payment.Settings(Payment.Currency.EMERALD, 3);
        assertEquals(money, promised(inCoins).money().stream().map(ItemStack::toString).toList());
        stage.coins.clear();
        assertTrue(promised(inCoins).money().get(0).is(Items.EMERALD), "but there are no coins without their mod");
    }

    @Test
    void whatDoesntFitLiesThereForTheirsAlone() {
        IntStream.range(0, pockets.items.size()).forEach(slot -> pockets.setItem(slot, new ItemStack(Items.DIRT, 64)));
        Request request = ask(Difficulty.HARD);
        Promised promised = promised(request);
        handIn(request);
        assertEquals(2, lying.size(), "" + lying);
        assertEquals(promised.emeralds(), lying.stream().filter(stack -> stack.is(Items.EMERALD)).mapToInt(ItemStack::getCount).sum());
        assertEquals(List.of(stage.player.getUUID(), stage.player.getUUID()), whose);
        assertEquals(1, overTheBar.size());
        assertTrue(overTheBar.get(0).contains("hearthvalley.request.reward.no_room"), overTheBar.get(0));
    }

    @Test
    void itComesOnceAndNotAgainAfterARestart() {
        Request request = ask(Difficulty.HARD);
        stage.requests.talk.answer(stage.player, request.id(), Answer.TAKE);
        stage.requests.requests.done(request);
        CompoundTag promised = request.reward().copy();
        request = restart(request);
        assertEquals(promised, request.reward());
        stage.requests.talk.answer(stage.player, request.id(), Answer.SHOWN);
        int given = carried();
        assertNotEquals(0, given);
        stage.requests.talk.answer(stage.player, request.id(), Answer.SHOWN);
        stage.requests.requests.handIn(request, stage.player);
        request = restart(request);
        stage.requests.talk.answer(stage.player, request.id(), Answer.SHOWN);
        stage.requests.requests.handIn(request, stage.player);
        assertEquals(given, carried());
    }

    private Request restart(Request request) {
        data = RequestData.factory().deserializer().apply(data.save(new CompoundTag(), RegistryAccess.EMPTY), RegistryAccess.EMPTY);
        stage.requests.requests.attach(data);
        return stage.requests.requests.get(request.id());
    }

    @Test
    void aThingOfAModThatIsGoneGivesWayToAnother() {
        Request request = ask(Difficulty.HARD);
        request.reward().putString("thing", "{id:\"gone:thing\",count:1}");
        handIn(request);
        assertTrue(carried() > pockets.countItem(Items.EMERALD), "" + pockets.items);
    }

    /** The thing was all that was promised, and there is nothing else to give: they pay, as when there was nothing from the start. */
    @Test
    void aThingThatIsGoneWithNothingInItsPlaceIsPaidFor() {
        Request request = ask(Difficulty.EASY);
        request.reward().putInt("emeralds", 0);
        request.reward().putInt("spurs", 0);
        request.reward().putString("thing", "{id:\"gone:thing\",count:1}");
        BuiltInRegistries.ITEM.forEach(stage.kin::add);
        handIn(request);
        var terms = RequestTable.parse(ContentLibrary.bundled(RequestTable.FILE)).difficulties().get(Difficulty.EASY);
        assertEquals(carried(), pockets.countItem(Items.EMERALD), "" + pockets.items);
        assertTrue(carried() >= terms.emeraldsFrom() && carried() <= terms.emeraldsTo(), "" + pockets.items);
    }

    @Test
    void aRequestOfAnOlderVersionHasNoReward() {
        Request request = ask(Difficulty.HARD);
        List.copyOf(request.reward().getAllKeys()).forEach(request.reward()::remove);
        assertEquals(List.of(), promised(request).money());
        handIn(request);
        assertEquals(0, carried());
    }
}
