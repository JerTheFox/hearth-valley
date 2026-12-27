package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.mojang.authlib.GameProfile;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.CalendarData;
import me.bytefox.hearthvalley.calendar.HolidayBase;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.network.TalkMenuChoice;
import me.bytefox.hearthvalley.network.TalkMenuState;
import me.bytefox.hearthvalley.talk.TalkMenu;
import me.bytefox.hearthvalley.talk.TalkMenuHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SuspiciousStewEffects;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The Harvest Festival: a mayor treats a colonist to food from their hand, who shares it with a neighbor nearby. */
class HarvestDayScenariosTest {
    private static final String BREAD = "harvest:item.minecraft.bread";
    private Stage stage;
    private UUID alex;
    private final Map<Integer, BlockPos> places = new HashMap<>();
    /** The calendar as it was loaded last; null before the first restart. */
    private CalendarData saved;

    /** A colony of so many on the morning of the festival, all strangers, a block apart; the mayor has bread in hand. */
    private void village(int people) throws Exception {
        stage = new Stage(IntStream.rangeClosed(1, people).mapToObj(i -> "Colonist " + i).toArray(String[]::new));
        alex = stage.player.getUUID();
        IntStream.rangeClosed(1, people).forEach(id -> stand(id, id));
        stage.calendar.set(stage.colony, 2, 11);
        hold(new ItemStack(Items.BREAD, 16));
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private ICitizenData who(int id) {
        return stage.citizens.stream().filter(citizen -> citizen.getId() == id).findFirst().orElseThrow();
    }

    /** The colonist stands this many blocks along. */
    private void stand(int id, int x) {
        if (places.put(id, new BlockPos(x, 0, 0)) == null) {
            AbstractEntityCitizen body = mock(AbstractEntityCitizen.class);
            when(body.isAlive()).thenReturn(true);
            when(body.blockPosition()).thenAnswer(invocation -> places.get(id));
            when(who(id).getEntity()).thenReturn(Optional.of(body));
        }
    }

    private Inventory pockets() {
        return stage.inventory(alex);
    }

    private void hold(ItemStack stack) {
        pockets().setItem(pockets().selected, stack);
    }

    private List<String> options(int id) {
        return harvest(stage.talk.options(who(id), alex));
    }

    private static List<String> harvest(List<String> options) {
        return options.stream().filter(option -> option.startsWith("harvest")).toList();
    }

    private List<String> choices(int id) {
        return stage.talk.choices(who(id), alex, BREAD);
    }

    /** The mayor treats the first, who shares with the other; the occasion of what they say, "" if it can't be done. */
    private String treat(int id, int with) {
        return stage.talk.answer(stage.player, who(id), "harvest.with:" + with + ":stranger:Colonist " + with).occasion();
    }

    private MayorBook.Calendar page() {
        return stage.calendarPages.page(stage.colony, alex);
    }

    private String state() {
        return page().festivity().state();
    }

    private int rapport(int one, int other) {
        return stage.bonds.rapport(who(one), who(other));
    }

    private void relation(int one, int other, int rapport) {
        stage.bonds.nudge(who(one), who(other), rapport - rapport(one, other));
    }

    /** The world is saved and loaded again. */
    private void restart() {
        saved = CalendarData.factory().deserializer().apply((saved == null ? stage.calendarData : saved).save(new CompoundTag(), null), null);
        stage.calendar.attach(saved);
    }

    private ServerPlayer officer() {
        ServerPlayer second = mock(ServerPlayer.class);
        UUID id = UUID.randomUUID();
        when(second.getUUID()).thenReturn(id);
        when(second.getGameProfile()).thenReturn(new GameProfile(id, "Sam"));
        stage.member(id, IPermissions.OFFICER_RANK_ID);
        stage.inventory(id).setItem(0, new ItemStack(Items.BREAD, 16));
        return second;
    }

    @Test
    void oneTreatIsOnePieceForTwo() throws Exception {
        village(4);
        assertEquals("choose", state());
        assertEquals(List.of(BREAD), options(1));
        assertEquals("harvest.share", treat(1, 3).replace("holiday.", "").replace(".stranger", ""));
        assertEquals(15, pockets().getSelected().getCount(), "one piece");
        assertEquals(10, rapport(1, 3));
        assertEquals(2, stage.friendship.rapport(who(1), alex));
        assertEquals(0, stage.friendship.rapport(who(3), alex), "only whoever was treated");
        assertEquals("one", state());
        assertEquals(List.of(new MayorBook.Past(1, "harvest", "harvest.shared", List.of("Colonist 1", "Colonist 3", "Alex"))), page().past());
        assertTrue(stage.feed.recent(Stage.COLONY, 1).stream().anyMatch(entry -> entry.kind().equals("holiday.harvest.shared")));
    }

    @Test
    void threeTreatsEachWithSomeoneNew() throws Exception {
        village(5);
        treat(1, 2);
        assertEquals(List.of("harvest.already"), options(1));
        assertEquals("", treat(1, 3), "treated already");
        assertEquals("holiday.harvest.share.stranger", treat(3, 2), "a neighbor may share again");
        assertEquals("two", state());
        assertEquals("holiday.harvest.share.stranger", treat(2, 4), "and be treated themselves");
        assertEquals("three", state());
        IntStream.rangeClosed(1, 5).forEach(id -> assertEquals(List.of(), options(id)));
        assertEquals("", treat(4, 5));
        assertEquals(13, pockets().getSelected().getCount());
        assertEquals(3, page().past().size());
    }

    @Test
    void howTheyGetAlongIsSaidAndHeard() throws Exception {
        village(5);
        relation(1, 2, -10);
        relation(1, 3, 9);
        relation(1, 4, 10);
        relation(1, 5, 30);
        assertEquals(List.of("harvest.with:2:quarrel:Colonist 2", "harvest.with:3:stranger:Colonist 3", "harvest.with:4:warm:Colonist 4",
                "harvest.with:5:friends:Colonist 5"), choices(1));
        for (Map.Entry<Integer, String> one : Map.of(2, "quarrel", 3, "stranger", 4, "warm", 5, "warm").entrySet()) {
            stage.calendar.resetFestival(stage.colony);
            assertEquals("holiday.harvest.share." + one.getValue(), treat(1, one.getKey()));
        }
        assertEquals(List.of(0, 19, 20, 40), List.of(rapport(1, 2), rapport(1, 3), rapport(1, 4), rapport(1, 5)));
    }

    @Test
    void newFriendsAreInTheFeedOnce() throws Exception {
        village(2);
        relation(1, 2, 25);
        treat(1, 2);
        assertEquals(List.of("bond.friends"), stage.feed.recent(Stage.COLONY, 1).stream().map(entry -> entry.kind())
                .filter(kind -> kind.startsWith("bond.") || kind.startsWith("holiday.harvest.")).toList());
        assertEquals("harvest.shared", page().past().getFirst().event());
    }

    @Test
    void theNearestFiveWithinTwelveBlocks() throws Exception {
        village(9);
        stand(1, 0);
        stand(2, 12);
        stand(3, -13);
        stand(4, 9);
        stand(5, 8);
        stand(6, -7);
        stand(7, 6);
        stand(8, 5);
        stand(9, 100);
        assertEquals(List.of("8", "7", "6", "5", "4"), choices(1).stream().map(choice -> choice.split(":")[1]).toList());
        assertEquals("", treat(1, 3), "too far");
        assertEquals("holiday.harvest.share.stranger", treat(1, 2), "near enough, only not among the first five");
    }

    @Test
    void whoCannotTakePart() throws Exception {
        village(6);
        when(who(2).isChild()).thenReturn(true);
        when(who(3).getCitizenDiseaseHandler().isSick()).thenReturn(true);
        when(who(4).isAsleep()).thenReturn(true);
        stage.faraway.add(5);
        assertEquals(List.of("harvest.with:6:stranger:Colonist 6"), choices(1));
        for (int id : new int[] {2, 3, 4, 5}) {
            assertEquals(List.of(), options(id), "no button: " + id);
            assertEquals("", treat(1, id));
            assertEquals("", treat(id, 1));
        }
        assertEquals("", treat(1, 1));
        assertEquals("", treat(1, 99));
        for (String broken : List.of("harvest.with:", "harvest.with:x", "harvest.food", "harvest.nobody:x", "harvest.already", BREAD, "harvest:")) {
            assertEquals("", stage.talk.answer(stage.player, who(1), broken).occasion(), broken);
        }
        assertEquals(16, pockets().getSelected().getCount());
        assertEquals("choose", state());
    }

    @Test
    void withoutFoodOrNeighborsTheButtonSaysWhy() throws Exception {
        village(2);
        hold(ItemStack.EMPTY);
        assertEquals(List.of("harvest.food"), options(1));
        assertEquals("", treat(1, 2));
        hold(new ItemStack(Items.BREAD));
        stand(2, 40);
        assertEquals(List.of("harvest.nobody:item.minecraft.bread"), options(1));
        assertEquals(List.of(), choices(1));
        stand(2, 2);
        assertEquals("holiday.harvest.share.stranger", treat(1, 2));
        assertTrue(pockets().getSelected().isEmpty(), "the last piece");
        assertEquals(List.of("harvest.food"), options(2));
        hold(new ItemStack(Items.BREAD));
        assertEquals(List.of("harvest.nobody:item.minecraft.bread"), options(2), "the two have shared today");
    }

    @Test
    void theOtherHandWillDo() throws Exception {
        village(2);
        hold(new ItemStack(Items.IRON_SWORD));
        pockets().offhand.set(0, new ItemStack(Items.APPLE, 2));
        assertEquals(List.of("harvest:item.minecraft.apple"), options(1));
        treat(1, 2);
        assertEquals(1, pockets().offhand.getFirst().getCount());
        assertEquals(1, pockets().getSelected().getCount());
    }

    private boolean treats(ItemStack stack) {
        hold(stack);
        return options(1).getFirst().startsWith("harvest:");
    }

    /** By what the thing itself says, whichever mod it is from. */
    @Test
    void anyHarmlessFoodEatenFromTheHand() throws Exception {
        village(2);
        for (Item good : List.of(Items.BREAD, Items.CARROT, Items.GOLDEN_APPLE, Items.HONEY_BOTTLE, Items.MUSHROOM_STEW, Items.BEEF, Items.SWEET_BERRIES)) {
            assertTrue(treats(new ItemStack(good)), good.toString());
        }
        for (Item bad : List.of(Items.CAKE, Items.ROTTEN_FLESH, Items.SPIDER_EYE, Items.PUFFERFISH, Items.POISONOUS_POTATO, Items.WHEAT, Items.POTION,
                Items.MILK_BUCKET)) {
            assertFalse(treats(new ItemStack(bad)), bad.toString());
        }
        ItemStack modded = new ItemStack(Items.PAPER);
        modded.set(DataComponents.FOOD, new FoodProperties.Builder().nutrition(4).build());
        assertTrue(treats(modded));
        modded.set(DataComponents.FOOD, new FoodProperties.Builder().nutrition(4).effect(() -> new MobEffectInstance(MobEffects.POISON, 100), 0.1F).build());
        assertFalse(treats(modded));
        ItemStack stew = new ItemStack(Items.SUSPICIOUS_STEW);
        stew.set(DataComponents.SUSPICIOUS_STEW_EFFECTS, new SuspiciousStewEffects(List.of(new SuspiciousStewEffects.Entry(MobEffects.WITHER, 100))));
        assertFalse(treats(stew));
        stew.set(DataComponents.SUSPICIOUS_STEW_EFFECTS, new SuspiciousStewEffects(List.of(new SuspiciousStewEffects.Entry(MobEffects.SATURATION, 7))));
        assertTrue(treats(stew));
    }

    @Test
    void theDishStaysWithTheMayor() throws Exception {
        village(5);
        hold(new ItemStack(Items.MUSHROOM_STEW));
        treat(1, 2);
        assertEquals(1, pockets().countItem(Items.BOWL));
        assertEquals(0, pockets().countItem(Items.MUSHROOM_STEW));
        pockets().clearContent();
        hold(new ItemStack(Items.HONEY_BOTTLE, 3));
        treat(2, 3);
        assertEquals(2, pockets().getSelected().getCount());
        assertEquals(1, pockets().countItem(Items.GLASS_BOTTLE));
        pockets().clearContent();
        ItemStack modded = new ItemStack(Items.PAPER);
        modded.set(DataComponents.FOOD, new FoodProperties.Builder().nutrition(4).usingConvertsTo(Items.FLOWER_POT).build());
        hold(modded);
        treat(3, 4);
        assertEquals(1, pockets().countItem(Items.FLOWER_POT));
    }

    /** The week's gifts and the first five of the day are for gifts; the two more for a gift of food stay. */
    @Test
    void aTreatIsNoGift() throws Exception {
        village(3);
        int left = stage.holidays.treatsLeft(stage.colony, alex);
        treat(1, 2);
        assertEquals(0, stage.gifts.countedThisWeek(who(1), alex));
        assertEquals(0, stage.gifts.nextGiftIn(who(1), alex));
        assertEquals(left, stage.holidays.treatsLeft(stage.colony, alex));
        assertEquals(Map.of(), stage.gifts.known(who(1), alex), "nothing is learned of their tastes");
        ItemStack bread = new ItemStack(Items.BREAD);
        assertTrue(stage.holidays.favoured(who(1), alex, bread));
        stage.gifts.gave(who(1), alex, Map.of(bread, 1));
        assertTrue(stage.friendship.rapport(who(1), alex) >= 4, "a gift of food on the day is worth two more still");
    }

    @Test
    void twoMayorsHaveThreeTreatsEachButAPairGrowsCloserOnce() throws Exception {
        village(4);
        ServerPlayer second = officer();
        treat(1, 2);
        assertEquals("", stage.talk.answer(second, who(1), "harvest.with:2:stranger:Colonist 2").occasion());
        assertEquals("", stage.talk.answer(second, who(2), "harvest.with:1:stranger:Colonist 1").occasion(), "the other way round neither");
        assertEquals(List.of("harvest.with:3:stranger:Colonist 3", "harvest.with:4:stranger:Colonist 4"), stage.talk.choices(who(1), second.getUUID(), BREAD));
        assertEquals("choose", stage.calendarPages.page(stage.colony, second.getUUID()).festivity().state());
        assertEquals("holiday.harvest.share.stranger", stage.talk.answer(second, who(1), "harvest.with:3:stranger:Colonist 3").occasion());
        assertEquals(10, rapport(1, 2));
        assertEquals(2, stage.friendship.rapport(who(1), second.getUUID()));
        assertEquals("one", state());
        assertEquals("one", stage.calendarPages.page(stage.colony, second.getUUID()).festivity().state());
        assertEquals(15, stage.inventory(second.getUUID()).getSelected().getCount());
    }

    @Test
    void aFriendOfTheColonyOnlyLooksOn() throws Exception {
        village(3);
        stage.rank(IPermissions.FRIEND_RANK_ID);
        assertEquals(List.of(), options(1));
        assertEquals("", treat(1, 2));
        assertEquals("guest", state());
    }

    @Test
    void itLastsThroughARestartAndEndsWithTheDay() throws Exception {
        village(4);
        treat(1, 2);
        restart();
        assertEquals("one", state());
        assertEquals(List.of("harvest.already"), options(1));
        assertEquals("", treat(2, 1));
        treat(2, 3);
        restart();
        assertEquals("two", state());
        // The menu was open as the day ended.
        stage.calendar.next(stage.colony);
        assertEquals("", treat(3, 4));
        assertEquals(List.of(), options(3));
        assertNull(page().festivity());
        assertEquals(14, pockets().getSelected().getCount());
        assertEquals(2, page().past().size(), "what was done stays");
        assertEquals(10, rapport(1, 2));
    }

    /** A save from before there were treats: what it kept of another holiday is in nobody's way. */
    @Test
    void aSaveFromBeforeHasItsTreatsToo() throws Exception {
        village(5);
        try (var in = getClass().getResourceAsStream("/world-festivals/flowers.snbt")) {
            stage.calendar.attach(CalendarData.factory().deserializer().apply(net.minecraft.nbt.TagParser.parseTag(
                    new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)), null));
        }
        stage.calendar.set(stage.colony, 2, 11);
        assertEquals("choose", state());
        treat(1, 2);
        assertEquals("one", state());
    }

    /** A part of the day that can't be read counts for nothing, and the day goes on. */
    @Test
    void whatCannotBeReadIsLeftOut() throws Exception {
        village(3);
        CompoundTag broken = new CompoundTag();
        CompoundTag treats = new CompoundTag();
        treats.put("nobody", new net.minecraft.nbt.ListTag());
        broken.put("treats", treats);
        HolidayBase.keep(stage.calendar, stage.colony, "harvest", 1, broken);
        assertEquals("choose", state());
        treat(1, 2);
        assertEquals("one", state());
    }

    @Test
    void aNewNumberIsFollowedAndAFreedOneIsNotTakenForTheDead() throws Exception {
        village(4);
        treat(1, 2);
        ICitizenData one = who(1);
        String before = Citizens.key(one);
        when(one.getId()).thenReturn(9);
        stage.events.post(new CitizenCameBack(before, Citizens.key(one), one));
        assertEquals(List.of("harvest.already"), options(9));
        stage.afterlife.died(one, stage.now());
        stage.citizens.remove(one);
        stage.newcomer(9, "Rowan Ellis");
        places.remove(9);
        stand(9, 3);
        stage.afterlife.sweep(stage.colony, stage.now());
        assertEquals("one", state(), "the treat stays counted");
        assertEquals(List.of(BREAD), options(9));
    }

    @Test
    void withHolidaysOffThereAreNoTreats() throws Exception {
        village(3);
        stage.calendar.festive(() -> false);
        assertEquals(List.of(), options(1));
        assertEquals("", treat(1, 2));
        assertNull(page().festivity());
    }

    @Test
    void aloneThereIsNobodyToShareWith() throws Exception {
        village(1);
        assertEquals("nobody", state());
        assertEquals(List.of("harvest.nobody:item.minecraft.bread"), options(1));
        tearDown();
        places.clear();
        village(0);
        assertEquals("nobody", state());
    }

    @Test
    void theBellTellsOfItAndNobodyElseBringsItUp() throws Exception {
        village(3);
        String bell = "hearthvalley.holiday.harvest.chat.";
        assertEquals(bell + "choose", stage.chat.getLast());
        for (int id = 1; id <= 3; id++) {
            assertEquals("greet", stage.talk.open(stage.player, who(id)).occasion());
        }
        treat(1, 2);
        stage.morning.bell(stage.colony);
        assertEquals(bell + "one", stage.chat.getLast());
    }

    @Test
    void whatTheVillageSees() throws Exception {
        village(4);
        stand(4, 60);
        boolean[] open = {true};
        stage.celebrations.busy(player -> open[0]);
        treat(1, 2);
        stage.runTicks(40);
        assertEquals(List.of("crumbs 1 minecraft:bread", "waits 2 by 1"), stage.sights, "the rest waits for the menu to close, and so does the neighbor");
        open[0] = false;
        stage.runTicks(200);
        assertEquals(List.of("crumbs 1 minecraft:bread", "waits 2 by 1", "share 1 2 minecraft:bread"), stage.sights);
        assertTrue(stage.spoken.stream().anyMatch(line -> line.contains("holiday.harvest.thanks")), stage.spoken.toString());
        treat(2, 3);
        stage.runTicks(300);
        assertEquals("share 2 3 minecraft:bread", stage.sights.getLast());
        treat(3, 1);
        stage.runTicks(300);
        assertEquals(List.of("pollen 1", "pollen 2", "pollen 3"), stage.sights.subList(stage.sights.size() - 3, stage.sights.size()), "those near, after the third");
    }

    @Test
    void theDebugCommandTellsHowItStands() throws Exception {
        village(3);
        assertEquals("treats 0 of 3", stage.harvest.state(stage.colony, alex));
        treat(1, 2);
        String state = stage.harvest.state(stage.colony, alex);
        assertEquals("treats 1 of 3: " + Citizens.key(who(1)) + " with " + Citizens.key(who(2)), state);
        stage.calendar.resetFestival(stage.colony);
        assertEquals("treats 0 of 3", stage.harvest.state(stage.colony, alex));
        assertEquals("choose", state());
    }

    /** What the menu shows after a choice that came too late: whoever is left to choose from, or the menu as it is now. */
    @Test
    void aNeighborWhoLeftMeanwhileCostsNothing() throws Exception {
        village(3);
        List<TalkMenuState> shown = new ArrayList<>();
        doAnswer(invocation -> {
            Packet<?> packet = invocation.getArgument(0);
            if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload() instanceof TalkMenuState state) {
                shown.add(state);
            }
            return null;
        }).when(stage.player.connection).send(any(Packet.class));
        TalkMenuHooks hooks = TalkMenuHooks.create(stage.talk, (citizen, player, occasion, args) -> Optional.empty(), stage.pacer);
        IPayloadContext context = mock(IPayloadContext.class);
        when(context.player()).thenReturn(stage.player);
        var body = who(1).getEntity().orElseThrow();
        when(body.getNavigation()).thenReturn(mock(com.minecolonies.core.entity.pathfinding.navigation.AbstractAdvancedPathNavigate.class));
        when(body.getLookControl()).thenReturn(mock(net.minecraft.world.entity.ai.control.LookControl.class));
        java.util.function.Consumer<String> choose = option -> hooks.choose(new TalkMenuChoice(Stage.COLONY_ID, 1, option), context);

        choose.accept(BREAD);
        assertEquals(List.of("harvest.with:2:stranger:Colonist 2", "harvest.with:3:stranger:Colonist 3", "back"), shown.getLast().options());
        assertEquals("hearthvalley.menu.harvest.who", shown.getLast().line().getString());
        stand(2, 50);
        choose.accept("harvest.with:2:stranger:Colonist 2");
        assertEquals(List.of("harvest.with:3:stranger:Colonist 3", "back"), shown.getLast().options());
        assertEquals("hearthvalley.menu.harvest.with.who", shown.getLast().line().getString());
        when(who(3).isAsleep()).thenReturn(true);
        choose.accept("harvest.with:3:stranger:Colonist 3");
        assertEquals("hearthvalley.menu.late", shown.getLast().line().getString());
        assertEquals(List.of("harvest.nobody:item.minecraft.bread"), harvest(shown.getLast().options()));
        assertEquals(16, pockets().getSelected().getCount());
        assertEquals("choose", state());
    }

    @Test
    void aStewThatDoesHarmIsNoTreatAndAGoodOneIs() throws Exception {
        village(2);
        stage.calendar.set(stage.colony, 2, 11);
        ItemStack stew = new ItemStack(net.minecraft.world.item.Items.SUSPICIOUS_STEW);
        for (var effect : List.of(net.minecraft.world.effect.MobEffects.WITHER, net.minecraft.world.effect.MobEffects.SATURATION)) {
            stew.set(net.minecraft.core.component.DataComponents.SUSPICIOUS_STEW_EFFECTS, new net.minecraft.world.item.component.SuspiciousStewEffects(
                    List.of(new net.minecraft.world.item.component.SuspiciousStewEffects.Entry(effect, 100))));
            boolean good = effect == net.minecraft.world.effect.MobEffects.SATURATION;
            assertEquals(good, stage.holidays.favoured(stage.colony, stew));
            assertEquals(good, stage.gifts.hint(stage.citizens.get(0), stage.player.getUUID(), stew) == me.bytefox.hearthvalley.gifts.GiftService.Hint.FAVOURED,
                    "the window says the same");
        }
    }

    @Test
    void takingPartIsToldOnce() throws Exception {
        village(4);
        assertEquals(List.of(), stage.deeds);
        treat(1, 3);
        assertEquals(List.of("harvest 2 " + alex), stage.deeds);
    }
}
