package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.buildings.workerbuildings.ITownHall;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import me.bytefox.hearthvalley.api.event.ColonistDied;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.Boxes;
import me.bytefox.hearthvalley.calendar.CalendarData;
import me.bytefox.hearthvalley.calendar.ExchangeWords;
import me.bytefox.hearthvalley.calendar.HolidayBase;
import me.bytefox.hearthvalley.calendar.HolidayItem;
import me.bytefox.hearthvalley.calendar.HolidayNote;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.gifts.Taste;
import me.bytefox.hearthvalley.letters.LetterData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** The Gift Exchange: a box hidden at somebody's home, found the next day. A present is never lost. */
class GiftExchangeScenariosTest {
    /** Everybody's home is at 100, 0, 0; the box stands beside it. */
    private static final BlockPos HOME = new BlockPos(100, 0, 0);
    private static final BlockPos AT = new BlockPos(105, 0, 0);
    private static final BlockPos AWAY = new BlockPos(0, 0, 0);
    private Stage stage;
    private UUID alex;
    private final Map<Integer, BlockPos> places = new HashMap<>();
    /** What the mayor was told over the hotbar. */
    private final List<String> hints = new ArrayList<>();
    /** Whether the mayor has a menu open. */
    private boolean reading;

    @BeforeEach
    void setUp() throws Exception {
        village(6);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private void village(int size) throws Exception {
        if (stage != null) {
            stage.close();
        }
        places.clear();
        stage = new Stage(IntStream.rangeClosed(1, size).mapToObj(i -> "Colonist " + i).toArray(String[]::new));
        alex = stage.player.getUUID();
        stage.bornToday();
        hints.clear();
        stage.celebrations.busy(player -> reading);
        doAnswer(invocation -> hints.add(invocation.<Component>getArgument(0).getString().replace("hearthvalley.box.", "")))
                .when(stage.player).displayClientMessage(any(Component.class), eq(true));
        var pockets = stage.inventory(alex);
        when(stage.player.getInventory()).thenReturn(pockets);
        IntStream.rangeClosed(1, size).forEach(id -> {
            home(id, HOME);
            stand(id, AWAY);
        });
        stage.calendar.set(stage.colony, 3, 6);
    }

    private void home(int id, BlockPos at) {
        IBuilding home = mock(IBuilding.class);
        when(home.getPosition()).thenReturn(at);
        when(who(id).getHomeBuilding()).thenReturn(home);
    }

    private ICitizenData who(int id) {
        return stage.citizens.stream().filter(one -> one.getId() == id).findFirst().orElseThrow();
    }

    private void stand(int id, BlockPos at) {
        if (places.put(id, at) == null) {
            AbstractEntityCitizen body = mock(AbstractEntityCitizen.class);
            when(body.isAlive()).thenReturn(true);
            when(body.blockPosition()).thenAnswer(invocation -> places.get(id));
            when(who(id).getEntity()).thenReturn(Optional.of(body));
        }
    }

    private ServerPlayer other(String name) {
        ServerPlayer other = mock(ServerPlayer.class);
        UUID id = UUID.randomUUID();
        when(other.getUUID()).thenReturn(id);
        when(other.getGameProfile()).thenReturn(new com.mojang.authlib.GameProfile(id, name));
        var level = stage.level();
        when(other.level()).thenReturn(level);
        when(other.blockPosition()).thenReturn(AWAY);
        return other;
    }

    private boolean ask(int id) {
        return stage.calendarPages.ask(stage.colony, stage.player, ExchangeWords.ask(id));
    }

    private MayorBook.Festivity page() {
        return stage.exchange.page(stage.colony, alex);
    }

    private String state() {
        return page().state();
    }

    private List<HolidayNote> pockets() {
        var inventory = stage.inventory(alex);
        return IntStream.range(0, inventory.getContainerSize()).mapToObj(inventory::getItem).flatMap(stack -> HolidayItem.read(stack).stream()).toList();
    }

    private int has(net.minecraft.world.item.Item item) {
        return stage.inventory(alex).countItem(item);
    }

    /** Takes the box for them and puts it down. */
    private HolidayNote box(int id) {
        assertTrue(ask(id));
        return down(AT);
    }

    private HolidayNote down(BlockPos at) {
        HolidayNote note = pockets().getLast();
        assertEquals("", stage.boxes.place(stage.exchange, stage.level(), at, note, stage.player));
        stage.inventory(alex).clearContent();
        return note;
    }

    private String put(HolidayNote note, ItemStack stack) {
        return stage.boxes.put(stage.exchange, stage.level(), AT, note, stage.player, stack);
    }

    private String take(HolidayNote note) {
        return stage.boxes.take(stage.exchange, stage.level(), AT, note, stage.player);
    }

    /** A box for them with the thing in it. */
    private HolidayNote hide(int id, ItemStack stack) {
        HolidayNote note = box(id);
        assertEquals("", put(note, stack));
        return note;
    }

    private void restart() {
        stage.calendar.attach(CalendarData.factory().deserializer().apply(HolidayBase.save(stage.calendar), null));
        stage.exchange.clear();
    }

    private void run(int ticks) throws InterruptedException {
        for (int i = 0; i < ticks; i += 20) {
            stage.exchange.check(List.of(stage.colony));
            stage.runTicks(20);
        }
    }

    private void tomorrow() {
        stage.calendar.next(stage.colony);
    }

    private void near(BlockPos at) {
        when(stage.player.blockPosition()).thenReturn(at);
    }

    private static ItemStack thing(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)));
    }

    private ItemStack to(int id, Taste taste) {
        return thing(stage.gifts.set(who(id)).of(taste).stream().sorted().findFirst().orElseThrow());
    }

    private List<String> past() {
        return stage.calendarPages.page(stage.colony, alex).past().stream().map(one -> one.event() + " " + one.names()).toList();
    }

    private boolean open() {
        return !Boxes.kept(stage.calendar, stage.colony).contains("present");
    }

    private void dies(int id) {
        ICitizenData dead = who(id);
        stage.events.post(new ColonistDied(dead));
        stage.citizens.remove(dead);
    }

    @Test
    void theMorningTellsAndTheBookSuggestsThree() {
        assertEquals("hearthvalley.holiday.gift_exchange.chat.choose", stage.chat.getFirst());
        assertEquals("choose", state());
        List<ExchangeWords.Address> three = page().people().stream().map(one -> ExchangeWords.address(one).orElseThrow()).toList();
        assertEquals(List.of("long", "few", "chance"), three.stream().map(ExchangeWords.Address::why).toList());
        assertEquals(3, page().people().stream().map(MayorBook.Somebody::citizenId).distinct().count());
        assertEquals(100, three.getFirst().x());
        assertEquals(page(), page(), "the same all day");
        assertTrue(stage.citizens.stream().allMatch(one -> stage.exchange.options(one, alex).isEmpty()), "they never bring it up");
    }

    @Test
    void whoHadNoAttentionAndWhoHasFewFriendsComeFirst() throws Exception {
        village(6);
        stage.calendar.set(stage.colony, 3, 5);
        for (int id : List.of(1, 2, 3, 4, 5)) {
            stage.friendship.change(who(id), alex, 5);
        }
        for (int id : List.of(1, 2, 3, 4)) {
            stage.bonds.nudge(who(id), who(id % 4 + 1), 40);
        }
        stage.calendar.set(stage.colony, 3, 6);
        assertEquals(6, page().people().get(0).citizenId(), "never spoken to");
        assertEquals(5, page().people().get(1).citizenId(), "no friends");
    }

    @Test
    void aChildIsNeitherSuggestedNorAllowed() {
        when(who(1).isChild()).thenReturn(true);
        stage.calendar.resetFestival(stage.colony);
        assertFalse(page().people().stream().anyMatch(one -> one.citizenId() == 1));
        assertFalse(ask(1));
        assertFalse(ask(77));
        assertFalse(stage.calendarPages.ask(stage.colony, stage.player, "box:"));
        assertFalse(stage.calendarPages.ask(stage.colony, stage.player, "candle:1"));
    }

    @Test
    void theBookLeadsStepByStep() {
        assertTrue(ask(2));
        assertEquals("carry", state());
        assertEquals("Colonist 2", page().people().getFirst().name());
        assertEquals("hearthvalley.box.taken", stage.chat.getLast());
        assertFalse(ask(2), "it is in their hands");
        HolidayNote note = down(AT);
        assertEquals("fill", state());
        assertEquals(105, ExchangeWords.address(page().people().getFirst()).orElseThrow().x(), "where the box is");
        assertEquals("", put(note, new ItemStack(Items.APPLE, 5)));
        assertEquals("hidden", state());
        assertEquals(1, page().people().size(), "nobody else to choose");
        assertFalse(ask(3), "one a day");
        assertEquals(true, stage.boxes.blocks.get(AT));
        assertEquals(List.of(), past(), "nothing has come of it yet");
    }

    @Test
    void untilThereIsAPresentInItItCanBeForSomebodyElseAndALostOneIsReplaced() {
        assertTrue(ask(2));
        HolidayNote first = pockets().getFirst();
        assertTrue(ask(3));
        assertEquals(List.of("Colonist 3"), pockets().stream().map(note -> note.name("to")).toList());
        assertFalse(Boxes.current(stage.exchange, first, stage.level(), null), "from a chest too");
        stage.inventory(alex).clearContent();
        assertEquals("lost", state());
        assertTrue(ask(3));
        down(AT);
        assertTrue(ask(4));
        assertEquals(Map.of(), stage.boxes.blocks, "the one that stood is gone");
        assertNotEquals(first.id(), pockets().getFirst().id());
    }

    @Test
    void itStandsAtTheirHomeOrNotAtAll() {
        ask(2);
        HolidayNote note = pockets().getFirst();
        assertEquals("far", stage.boxes.place(stage.exchange, stage.level(), new BlockPos(109, 0, 0), note, stage.player));
        assertEquals("far", stage.boxes.place(stage.exchange, stage.level(), new BlockPos(100, 9, 0), note, stage.player));
        assertEquals("", stage.boxes.place(stage.exchange, stage.level(), new BlockPos(108, 0, 0), note, stage.player));
        ServerPlayer sam = other("Sam");
        stage.boxes.gone(stage.exchange, stage.level(), new BlockPos(108, 0, 0), note);
        assertEquals("another", stage.boxes.place(stage.exchange, stage.level(), AT, note, sam));
    }

    /** At the town hall for one without a home, and without a hall at the middle of the colony. */
    @Test
    void theHomelessHaveTheTownHall() {
        when(who(2).getHomeBuilding()).thenReturn(null);
        when(stage.colony.getServerBuildingManager().getTownHall()).thenReturn(null);
        when(stage.colony.getCenter()).thenReturn(new BlockPos(40, 0, 0));
        ask(2);
        HolidayNote note = pockets().getFirst();
        assertEquals("far", stage.boxes.place(stage.exchange, stage.level(), AT, note, stage.player));
        assertEquals("", stage.boxes.place(stage.exchange, stage.level(), new BlockPos(44, 0, 0), note, stage.player));
        ITownHall hall = mock(ITownHall.class);
        when(hall.getPosition()).thenReturn(new BlockPos(60, 0, 0));
        when(stage.colony.getServerBuildingManager().getTownHall()).thenReturn(hall);
        stage.boxes.gone(stage.exchange, stage.level(), new BlockPos(44, 0, 0), note);
        assertEquals("far", stage.boxes.place(stage.exchange, stage.level(), new BlockPos(44, 0, 0), note, stage.player));
        assertEquals("", stage.boxes.place(stage.exchange, stage.level(), new BlockPos(63, 0, 0), note, stage.player));
    }

    @Test
    void oneOfTheThingsGoesInAndNotUnderTheirEyes() {
        HolidayNote note = box(2);
        ItemStack apples = new ItemStack(Items.APPLE, 5);
        stand(2, new BlockPos(98, 0, 0));
        assertEquals("seen", put(note, apples));
        when(who(2).isAsleep()).thenReturn(true);
        ItemStack bag = new ItemStack(Items.BUNDLE);
        bag.set(DataComponents.BUNDLE_CONTENTS, new net.minecraft.world.item.component.BundleContents(List.of(new ItemStack(Items.APPLE))));
        assertEquals("refused", put(note, bag));
        assertEquals("refused", put(note, Bouquets.stack(note)), "a thing with a name on it");
        ServerPlayer sam = other("Sam");
        assertEquals("another", stage.boxes.put(stage.exchange, stage.level(), AT, note, sam, apples));
        assertEquals("", put(note, apples));
        assertEquals(4, apples.getCount());
        assertEquals("full", put(note, apples));
        assertEquals("another", stage.boxes.take(stage.exchange, stage.level(), AT, note, sam));
        assertEquals(4, apples.getCount());
    }

    /** What was written, enchanted or named comes back just so. */
    @Test
    void theSameDayItCanBeTakenBackWhole() {
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.set(DataComponents.CUSTOM_NAME, Component.literal("Old Friend"));
        sword.setDamageValue(7);
        HolidayNote note = hide(2, sword.copy());
        restart();
        assertEquals("", take(note));
        ItemStack back = stage.inventory(alex).getItem(0);
        assertTrue(ItemStack.isSameItemSameComponents(sword, back), back.getComponentsPatch().toString());
        assertEquals("fill", state());
        assertEquals("waits", take(note), "once");
        assertEquals(1, has(Items.DIAMOND_SWORD));
        assertEquals("", put(note, new ItemStack(Items.APPLE)));
    }

    @ParameterizedTest
    @CsvSource({"LOVE,6,love", "LIKE,4,like", "NEUTRAL,1,fine", "DISLIKE,0,miss", "HATE,0,miss"})
    void theNextDayTheyOpenItByTheirMayor(Taste taste, int warmth, String felt) throws Exception {
        ItemStack present = to(2, taste);
        HolidayNote note = hide(2, present.copy());
        stage.friendship.change(who(2), alex, 20);
        int rapport = stage.friendship.rapport(who(2), alex);
        stand(2, HOME);
        near(AT);
        run(100);
        assertFalse(open(), "not on the day itself");
        near(new BlockPos(130, 0, 0));
        tomorrow();
        stage.chat.clear();
        assertTrue(Boxes.sealed(stage.exchange, note));
        assertEquals("waits", take(note), "it is theirs now");
        run(100);
        assertFalse(open(), "the mayor isn't there");
        near(new BlockPos(117, 0, 0));
        stand(2, AWAY);
        run(100);
        assertFalse(open(), "they aren't, and nobody waits for them");
        stand(2, HOME);
        stage.exchange.check(List.of(stage.colony));
        assertTrue(open());
        assertTrue(stage.sights.contains("unwrap 2 " + present.getItem() + (warmth > 0 ? " glad" : " puzzled")), stage.sights.toString());
        assertEquals(false, stage.boxes.blocks.get(AT), "the lid is off");
        assertTrue(Boxes.current(stage.exchange, note, stage.level(), AT), "it stays while they look");
        run(400);
        assertEquals(Map.of(), stage.boxes.blocks);
        assertFalse(Boxes.current(stage.exchange, note, stage.level(), AT));
        assertEquals(rapport + warmth, stage.friendship.rapport(who(2), alex));
        assertEquals(taste, stage.gifts.known(who(2), alex).get(BuiltInRegistries.ITEM.getKey(present.getItem()).toString()), "the book knows it");
        assertEquals("hearthvalley.box.found." + felt, stage.chat.getFirst());
        assertTrue(stage.spoken.stream().anyMatch(line -> line.startsWith("hearthvalley.line.holiday.gift_exchange.found." + felt + ".")), stage.spoken.toString());
        assertTrue(stage.spoken.stream().anyMatch(line -> line.startsWith("hearthvalley.line.holiday.gift_exchange.guess.nobody.")), stage.spoken.toString());
        assertEquals(List.of("gift_exchange.found [Colonist 2, Alex, " + present.getDescriptionId() + "]"), past());
        assertEquals(List.of(), stage.warnings);
    }

    /** A gift like any other: the week's gifts stay, and a birthday doubles nothing. */
    @Test
    void itTakesNothingFromTheWeek() throws Exception {
        hide(2, to(2, Taste.LOVE));
        tomorrow();
        stage.birthdays.setToday(who(2));
        int before = stage.friendship.rapport(who(2), alex);
        stage.exchange.unwrap(stage.colony, alex);
        assertEquals(before + 6, stage.friendship.rapport(who(2), alex));
        assertEquals(0, stage.gifts.countedThisWeek(who(2), alex));
        assertEquals(0, stage.gifts.nextGiftIn(who(2), alex));
    }

    @Test
    void theyGuessByWhomTheyLike() throws Exception {
        assertEquals("nobody", guess(Map.of(), 39));
        assertEquals("nobody", guess(Map.of(3, 9), 39), "they hardly know them");
        assertEquals("neighbor", guess(Map.of(3, 10, 4, 30), 39), "before the present, not after it");
        assertEquals("mayor", guess(Map.of(3, 10, 4, 30), 40));
    }

    /** By how they get along with the neighbors and the mayor when they open it: the holiday itself brings neighbors closer. */
    private String guess(Map<Integer, Integer> neighbors, int mayor) throws Exception {
        stage.calendar.set(stage.colony, 3, 6);
        hide(2, to(2, Taste.LIKE));
        tomorrow();
        for (ICitizenData other : stage.citizens) {
            if (other.getId() != 2) {
                stage.bonds.nudge(who(2), other, neighbors.getOrDefault(other.getId(), 0) - stage.bonds.relationsOf(who(2)).getOrDefault(other.getId(), 0));
            }
        }
        stage.friendship.change(who(2), alex, mayor - stage.friendship.rapport(who(2), alex));
        stage.spoken.clear();
        stand(2, HOME);
        near(AT);
        assertTrue(stage.exchange.unwrap(stage.colony, alex));
        run(1000);
        String guess = "hearthvalley.line.holiday.gift_exchange.guess.";
        stand(2, AWAY);
        near(AWAY);
        return stage.spoken.stream().filter(line -> line.startsWith(guess)).map(line -> line.substring(guess.length()).split("\\.")[0]).findFirst().orElse("silence " + stage.spoken);
    }

    /** Once they have opened it they leave their work until all is said. */
    @Test
    void theyStayByTheBoxTheyHaveOpened() throws Exception {
        hide(2, to(2, Taste.LIKE));
        near(AT);
        tomorrow();
        stand(2, HOME);
        run(20);
        assertTrue(open());
        assertEquals(java.util.Set.of(2), stage.candles.held);
        run(200);
        assertEquals(java.util.Set.of(2), stage.candles.held);
        run(400);
        assertEquals(java.util.Set.of(), stage.candles.held);
    }

    @Test
    void whoeverIsHitByAnEnemyIsLetGo() throws Exception {
        hide(2, to(2, Taste.LIKE));
        near(AT);
        tomorrow();
        stand(2, HOME);
        stage.candles.busy.add(2);
        run(60);
        assertFalse(open(), "not now");
        stage.candles.busy.clear();
        run(20);
        assertTrue(open());
        stage.candles.busy.add(2);
        run(20);
        assertEquals(java.util.Set.of(), stage.candles.held);
    }

    @Test
    void withoutTheMayorTheyOpenItAloneWhenTheDayIsOver() throws Exception {
        hide(2, to(2, Taste.LIKE));
        int rapport = stage.friendship.rapport(who(2), alex);
        stand(2, HOME);
        tomorrow();
        assertEquals("hearthvalley.box.morning", stage.chat.getLast());
        run(200);
        tomorrow();
        assertTrue(open());
        assertEquals(Map.of(), stage.boxes.blocks);
        assertEquals(rapport + 4, stage.friendship.rapport(who(2), alex));
        assertFalse(stage.sights.toString().contains("unwrap"), "no scene");
        assertEquals(1, past().size());
        run(100);
        assertEquals(1, past().size(), "once");
    }

    @Test
    void anEmptyBoxIsGoneByTheMorning() {
        HolidayNote note = box(2);
        tomorrow();
        assertFalse(Boxes.current(stage.exchange, note, stage.level(), AT));
        assertEquals("over", put(note, new ItemStack(Items.APPLE)));
        stage.calendar.set(stage.colony, 3, 6);
        ask(2);
        HolidayNote held = pockets().getFirst();
        tomorrow();
        assertFalse(Boxes.current(stage.exchange, held, stage.level(), null));
        assertEquals("over", stage.boxes.place(stage.exchange, stage.level(), AT, held, stage.player));
        assertEquals(List.of(), past());
    }

    /** An explosion, a hopper, a command: the colony has the present, not the block. */
    @Test
    void whateverBefallsTheBoxThePresentIsFound() throws Exception {
        HolidayNote note = hide(2, to(2, Taste.LIKE));
        assertFalse(stage.boxes.gone(stage.exchange, stage.level(), AT, note), "nothing is left of a full one");
        tomorrow();
        stand(2, HOME);
        near(AT);
        stage.exchange.check(List.of(stage.colony));
        assertTrue(open());
        assertEquals(1, past().size());
        run(400);
        assertEquals(Map.of(), stage.boxes.blocks, "it doesn't come back");
    }

    @Test
    void anEmptyOneBrokenGoesOnAsAnItem() {
        HolidayNote note = box(2);
        assertTrue(stage.boxes.gone(stage.exchange, stage.level(), AT, note));
        assertTrue(Boxes.current(stage.exchange, note, stage.level(), null));
        assertEquals("", stage.boxes.place(stage.exchange, stage.level(), AT, note, stage.player));
        assertFalse(Boxes.current(stage.exchange, note, stage.level(), null), "a copy of one that stands doesn't count");
        assertFalse(Boxes.current(stage.exchange, note, stage.level(), HOME));
        assertTrue(Boxes.current(stage.exchange, note, stage.level(), AT));
    }

    @Test
    void aHomeTornDownChangesNothing() {
        hide(2, to(2, Taste.LIKE));
        when(who(2).getHomeBuilding()).thenReturn(null);
        tomorrow();
        stand(2, AT);
        near(AT);
        stage.exchange.check(List.of(stage.colony));
        assertTrue(open());
    }

    @Test
    void aRestartLosesNothing() throws Exception {
        ask(2);
        restart();
        assertEquals("carry", state());
        HolidayNote note = down(AT);
        restart();
        assertEquals("fill", state());
        put(note, to(2, Taste.LIKE));
        restart();
        assertEquals("hidden", state());
        tomorrow();
        restart();
        stand(2, HOME);
        near(AT);
        stage.exchange.check(List.of(stage.colony));
        assertTrue(open());
        // In the middle of it: it has been given, the box goes.
        restart();
        assertFalse(Boxes.current(stage.exchange, note, stage.level(), AT));
        run(400);
        assertEquals(1, past().size());
    }

    @Test
    void theOneItWasForDiesAndItComesBack() {
        hide(2, new ItemStack(Items.DIAMOND));
        dies(2);
        assertEquals(1, has(Items.DIAMOND));
        assertEquals(Map.of(), stage.boxes.blocks);
        assertEquals("hearthvalley.box.back", stage.chat.getLast());
        assertEquals("choose", state(), "another can have it");
        stage.exchange.check(List.of(stage.colony));
        assertEquals(1, has(Items.DIAMOND), "once");
    }

    /** They left, or were taken out of the colony without dying. */
    @Test
    void theOneItWasForIsGoneAndItComesBack() {
        hide(2, new ItemStack(Items.DIAMOND));
        stage.citizens.remove(who(2));
        tomorrow();
        stage.exchange.check(List.of(stage.colony));
        assertEquals(1, has(Items.DIAMOND));
        assertEquals(List.of(), past());
    }

    @Test
    void ifTheMayorIsNotInTheGameItComesWithALetter() {
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.setDamageValue(7);
        hide(2, sword);
        stage.offline = true;
        dies(2);
        LetterData.Letter letter = stage.letters.of(alex).getFirst();
        assertEquals("hearthvalley.letters.back", letter.key());
        assertEquals("", letter.author());
        assertEquals("Colonist 2", letter.holiday(), "whom it was for");
        stage.offline = false;
        assertTrue(stage.letters.take(stage.player, letter.id()));
        assertFalse(stage.letters.take(stage.player, letter.id()));
        assertEquals(List.of(), stage.boxes.dropped);
    }

    /** The letter that brings it back isn't the day's own present. */
    @Test
    void theDaysOwnLetterComesAllTheSame() {
        stage.friendship.change(who(3), alex, 60);
        hide(2, new ItemStack(Items.DIAMOND));
        stage.offline = true;
        dies(2);
        stage.offline = false;
        stage.letters.of(alex);
        stage.calendar.set(stage.colony, 3, 6);
        assertTrue(stage.letters.of(alex).stream().anyMatch(letter -> letter.key().contains("letter.gift_exchange.")), stage.letters.of(alex).toString());
    }

    @Test
    void aBookComesBackWithALetterHoweverMuchIsWrittenInIt() {
        ItemStack book = new ItemStack(Items.WRITABLE_BOOK);
        book.set(DataComponents.WRITABLE_BOOK_CONTENT, new net.minecraft.world.item.component.WritableBookContent(
                IntStream.range(0, 40).mapToObj(i -> net.minecraft.server.network.Filterable.passThrough("ы".repeat(1000))).toList()));
        hide(2, book.copy());
        restart();
        stage.offline = true;
        dies(2);
        assertEquals(List.of(), stage.boxes.dropped);
        assertTrue(ItemStack.isSameItemSameComponents(book, stage.letters.present(stage.letters.of(alex).getFirst())));
    }

    @Test
    void withFullPocketsItLiesAtTheirFeet() {
        HolidayNote note = hide(2, new ItemStack(Items.DIAMOND));
        var inventory = stage.inventory(alex);
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            inventory.setItem(slot, new ItemStack(Items.DIRT, 64));
        }
        assertEquals("", take(note));
        verify(stage.player).drop(argThat(stack -> stack.is(Items.DIAMOND)), anyBoolean());
        assertEquals("", put(note, new ItemStack(Items.EMERALD)));
        dies(2);
        verify(inventory.player).drop(argThat(stack -> stack.is(Items.EMERALD)), anyBoolean());
    }

    @Test
    void twoMayorsMayThinkOfTheSameOne() throws Exception {
        ServerPlayer sam = other("Sam");
        stage.member(sam.getUUID(), IPermissions.OFFICER_RANK_ID);
        hide(2, to(2, Taste.LIKE));
        assertEquals("choose", stage.exchange.page(stage.colony, sam.getUUID()).state());
        assertTrue(stage.exchange.ask(stage.colony, sam, ExchangeWords.ask(2)));
        var inventory = stage.inventory(sam.getUUID());
        HolidayNote note = IntStream.range(0, inventory.getContainerSize()).mapToObj(inventory::getItem).flatMap(stack -> HolidayItem.read(stack).stream()).findFirst().orElseThrow();
        BlockPos beside = new BlockPos(103, 0, 0);
        assertEquals("", stage.boxes.place(stage.exchange, stage.level(), beside, note, sam));
        assertEquals("", stage.boxes.put(stage.exchange, stage.level(), beside, note, sam, to(2, Taste.LOVE)));
        assertEquals(2, stage.boxes.blocks.size());
        tomorrow();
        stand(2, HOME);
        near(AT);
        run(400);
        assertEquals(List.of(beside), List.copyOf(stage.boxes.blocks.keySet()), "Sam isn't there: theirs waits");
        tomorrow();
        assertEquals(2, past().size());
        assertTrue(stage.friendship.rapport(who(2), sam.getUUID()) >= 6);
    }

    /** Both mayors are there: the second box is opened when the first is done with, whether they were by or had to come. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void twoBoxesAreOpenedOneAfterTheOther(boolean by) throws Exception {
        ServerPlayer sam = other("Sam");
        stage.member(sam.getUUID(), IPermissions.OFFICER_RANK_ID);
        when(sam.blockPosition()).thenReturn(AT);
        stage.others.add(sam);
        hide(2, to(2, Taste.LIKE));
        assertTrue(stage.exchange.ask(stage.colony, sam, ExchangeWords.ask(2)));
        var inventory = stage.inventory(sam.getUUID());
        HolidayNote note = IntStream.range(0, inventory.getContainerSize()).mapToObj(inventory::getItem).flatMap(stack -> HolidayItem.read(stack).stream()).findFirst().orElseThrow();
        BlockPos beside = new BlockPos(103, 0, 0);
        assertEquals("", stage.boxes.place(stage.exchange, stage.level(), beside, note, sam));
        assertEquals("", stage.boxes.put(stage.exchange, stage.level(), beside, note, sam, to(2, Taste.LOVE)));
        tomorrow();
        near(AT);
        if (by) {
            stand(2, HOME);
        }
        run(200);
        assertEquals(1, past().size());
        assertEquals(java.util.Set.of(2), stage.candles.held);
        run(140);
        assertEquals(1, past().size(), "still busy with the first");
        run(1060);
        assertEquals(2, past().size());
        assertEquals(java.util.Set.of(), stage.candles.held);
    }

    @Test
    void aFriendOfTheColonySeesWhatTheMayorsDo() {
        stage.rank(IPermissions.FRIEND_RANK_ID);
        assertEquals("guest", state());
        assertEquals(List.of(), page().people());
        assertFalse(ask(2));
    }

    @Test
    void aMayorNoLongerInOfficeIsStillTheOneWhoGave() {
        hide(2, to(2, Taste.LOVE));
        stage.rank(IPermissions.FRIEND_RANK_ID);
        int rapport = stage.friendship.rapport(who(2), alex);
        tomorrow();
        tomorrow();
        assertEquals(rapport + 6, stage.friendship.rapport(who(2), alex));
    }

    /** By commands or a table of holidays: the day starts anew, another comes at once, the holidays are switched off. */
    @Test
    void howeverTheDayEndsNothingIsLost() {
        hide(2, new ItemStack(Items.DIAMOND));
        stage.calendar.resetFestival(stage.colony);
        assertEquals(1, has(Items.DIAMOND), "the same day anew");
        stage.inventory(alex).clearContent();
        hide(2, new ItemStack(Items.DIAMOND));
        stage.calendar.set(stage.colony, 3, 6);
        assertEquals(1, has(Items.DIAMOND));
        stage.inventory(alex).clearContent();
        hide(2, new ItemStack(Items.DIAMOND));
        stage.calendar.set(stage.colony, 1, 1);
        assertEquals("fair", stage.holidays.today(stage.colony).orElseThrow().id());
        assertEquals(0, has(Items.DIAMOND));
        assertEquals(1, past().stream().filter(one -> one.contains("gift_exchange.found")).count(), past().toString());
        assertEquals(Map.of(), stage.boxes.blocks);
        stage.calendar.set(stage.colony, 3, 6);
        hide(3, new ItemStack(Items.DIAMOND));
        stage.calendar.festive(() -> false);
        tomorrow();
        tomorrow();
        assertTrue(open());
        assertEquals(2, past().stream().filter(one -> one.contains("gift_exchange.found")).count());
    }

    /** Set by a command to a day before the exchange, over and over: opened once, not there again when the day comes back. */
    @Test
    void whicheverWayTheDaysAreTurnedThePresentIsThereOnce() throws Exception {
        for (int[] day : new int[][] {{3, 5}, {3, 7}, {3, 8}, {2, 6}, {0, 2}}) {
            village(6);
            HolidayNote note = hide(2, new ItemStack(Items.DIAMOND));
            stage.calendar.set(stage.colony, day[0], day[1]);
            run(40);
            for (int[] then : new int[][] {{3, 6}, {3, 7}, {3, 6}, {3, 8}}) {
                stage.calendar.set(stage.colony, then[0], then[1]);
                run(40);
            }
            String when = day[0] + " " + day[1];
            assertEquals(1, has(Items.DIAMOND) + found(), when);
            assertTrue(open(), when);
            assertEquals(Map.of(), stage.boxes.blocks, when);
            assertFalse(Boxes.current(stage.exchange, note, stage.level(), AT), when);
        }
    }

    /** How many presents were found, told to the mayor each time: the past forgets a day set anew. */
    private int found() {
        return (int) stage.chat.stream().filter(line -> line.startsWith("hearthvalley.box.found.")).count();
    }

    /** Back and forth on the day itself, by the festival's own reset and by the calendar. */
    @Test
    void aDayStartedAnewGivesItBackEachTimeOnce() {
        for (int i = 0; i < 3; i++) {
            hide(2, new ItemStack(Items.DIAMOND));
            assertTrue(stage.calendar.resetFestival(stage.colony));
            assertEquals(1, has(Items.DIAMOND));
            assertTrue(stage.calendar.resetFestival(stage.colony));
            assertEquals(1, has(Items.DIAMOND));
            assertEquals(0, found());
            stage.inventory(alex).clearContent();
        }
        hide(2, new ItemStack(Items.DIAMOND));
        tomorrow();
        stage.calendar.resetFestival(stage.colony);
        assertFalse(open(), "not a day to start anew");
        tomorrow();
        assertEquals(1, found());
    }

    /** The colony went while the mod wasn't there to hear, or its world is an older copy: the box doesn't stand locked for good. */
    @Test
    void aBoxTheColonyKnowsNothingOfIsNotLeftLocked() {
        HolidayNote note = hide(2, new ItemStack(Items.DIAMOND));
        CalendarData before = CalendarData.factory().deserializer().apply(HolidayBase.save(stage.calendar), null);
        tomorrow();
        assertTrue(Boxes.sealed(stage.exchange, note));
        stage.colonies.remove(stage.colony);
        assertTrue(Boxes.current(stage.exchange, note, stage.level(), AT));
        assertFalse(Boxes.sealed(stage.exchange, note));
        assertEquals("", take(note));
        assertEquals(1, has(Items.DIAMOND));
        assertFalse(Boxes.current(stage.exchange, note, stage.level(), AT), "empty it goes");
        stage.colonies.add(stage.colony);
        stage.calendar.attach(before);
        assertTrue(Boxes.current(stage.exchange, note, stage.level(), AT));
        stage.calendar.attach(new CalendarData());
        assertFalse(Boxes.current(stage.exchange, note, stage.level(), AT), "from before the box was filled");
    }

    /** Nothing in the world is there to be asked: the place comes back only for what falls out. */
    @Test
    void aDeletedColonyGivesThePresentsBack() {
        hide(2, new ItemStack(Items.DIAMOND));
        stage.calendar.forget(ColonyKey.of(stage.colony));
        assertEquals(1, has(Items.DIAMOND));
        assertEquals(Map.of(), stage.boxes.blocks);
        stage.calendar.set(stage.colony, 3, 6);
        hide(3, new ItemStack(Items.EMERALD));
        stage.offline = true;
        stage.calendar.forget(ColonyKey.of(stage.colony));
        assertEquals(List.of(Items.EMERALD), stage.boxes.dropped.stream().map(ItemStack::getItem).toList());
    }

    /** Its mod is gone: it is neither opened nor thrown away. */
    @Test
    void aThingTheGameNoLongerKnowsIsKept() {
        HolidayNote note = hide(2, new ItemStack(Items.DIAMOND));
        CalendarData strange = CalendarData.factory().deserializer().apply(renamed(HolidayBase.save(stage.calendar)), null);
        stage.calendar.attach(strange);
        assertEquals("unreadable", take(note));
        tomorrow();
        stage.exchange.unwrap(stage.colony, alex);
        tomorrow();
        assertFalse(open());
        assertTrue(Boxes.kept(stage.calendar, stage.colony).contains("gone_mod:gem"));
        assertEquals(List.of(), past());
    }

    private static net.minecraft.nbt.CompoundTag renamed(net.minecraft.nbt.CompoundTag tag) {
        try {
            return net.minecraft.nbt.TagParser.parseTag(tag.toString().replace("minecraft:diamond", "gone_mod:gem"));
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new AssertionError(e);
        }
    }

    /** The colonist gets another number, as when they are brought back: the box is still theirs. */
    @Test
    void itFollowsThemToAnotherNumber() {
        hide(2, new ItemStack(Items.DIAMOND));
        when(who(2).getId()).thenReturn(9);
        stage.calendarMove(2, 9);
        assertEquals("hidden", state());
        assertEquals(9, page().people().getFirst().citizenId());
    }

    @Test
    void onAnyOtherDayNothingIsOffered() {
        stage.calendar.set(stage.colony, 3, 5);
        assertNull(page());
        assertFalse(ask(2));
        assertFalse(stage.exchange.take(stage.colony, stage.player, ""));
        assertFalse(stage.exchange.unwrap(stage.colony, alex));
        assertEquals("", stage.exchange.state(stage.colony, alex));
    }

    /** A present or none, everybody else stays as they were, in a hamlet and in a town. */
    @ParameterizedTest
    @ValueSource(ints = {5, 25, 100, 150})
    void itIsFairInAColonyOfAnySize(int size) throws Exception {
        village(size);
        double score = stage.cohesion.score(stage.colony).value();
        int[] before = stage.citizens.stream().mapToInt(one -> stage.friendship.rapport(one, alex)).toArray();
        assertEquals(3, page().people().size(), "three in any colony");
        hide(2, to(2, Taste.LOVE));
        tomorrow();
        tomorrow();
        assertEquals(List.of(1), IntStream.range(0, size).filter(i -> stage.friendship.rapport(stage.citizens.get(i), alex) != before[i]).boxed().toList());
        assertEquals(before[1] + 6, stage.friendship.rapport(who(2), alex));
        assertEquals(score, stage.cohesion.score(stage.colony).value(), 1e-9);
        assertEquals(List.of(), stage.warnings);
    }

    /** The next day: the box is by their home, they are at work far off, and their mayor comes to it. */
    private HolidayNote awaited() {
        HolidayNote note = hide(2, to(2, Taste.LIKE));
        near(AWAY);
        tomorrow();
        stage.chat.clear();
        hints.clear();
        near(AT);
        return note;
    }

    @Test
    void theyComeToTheBoxWhereTheirMayorWaits() throws Exception {
        stage.candles.far.put(2, 10);
        awaited();
        run(40);
        assertEquals(Set.of(), stage.candles.walked, "whoever passes by isn't waited on");
        run(60);
        assertEquals(Set.of(2), stage.candles.walked);
        assertEquals(Set.of(2), stage.candles.held, "they leave their work");
        assertEquals(List.of("coming"), hints);
        assertFalse(open(), "not from afar");
        run(200);
        assertTrue(open());
        assertTrue(stage.sights.toString().contains("unwrap 2"), stage.sights.toString());
        run(400);
        assertEquals(Set.of(), stage.candles.held);
        assertEquals(List.of("coming"), hints, "once");
        assertEquals(1, past().size());
    }

    @Test
    void whoeverWalksPastTheBoxIsNotWaitedOn() throws Exception {
        awaited();
        for (int i = 0; i < 20; i++) {
            near(new BlockPos(98 + i % 2 * 14, 0, 0));
            run(20);
        }
        assertEquals(Set.of(), stage.candles.walked);
        near(new BlockPos(114, 0, 0));
        run(200);
        assertEquals(Set.of(), stage.candles.walked, "nine blocks off");
        near(AT);
        reading = true;
        run(200);
        assertEquals(Set.of(), stage.candles.walked, "with a menu open");
        reading = false;
        run(80);
        assertTrue(open());
    }

    @ParameterizedTest
    @ValueSource(strings = {"asleep", "eating", "hungry", "sick", "busy", "mourning", "raid", "candle", "gone"})
    void theyAreNotTornFromWhatMatters(String why) throws Exception {
        awaited();
        hinder(why, true);
        run(100);
        assertFalse(open(), why);
        assertEquals(why.equals("candle") ? List.of() : List.of("busy"), hints);
        run(1300);
        assertEquals(why.equals("candle") ? List.of() : List.of("busy"), hints, "once, though they were asked again");
        assertEquals(Set.of(), stage.candles.walked);
        hinder(why, false);
        if (!why.equals("candle")) {
            run(800);
            assertFalse(open(), "asked once a minute");
        }
        run(500);
        assertTrue(open(), "later, while the mayor is still there");
        assertEquals("coming", hints.getLast());
    }

    private void hinder(String why, boolean on) {
        ICitizenData who = who(2);
        switch (why) {
            case "asleep" -> when(who.isAsleep()).thenReturn(on);
            case "hungry" -> when(who.getSaturation()).thenReturn(on ? 2.0 : 10.0);
            case "sick" -> {
                var illness = mock(com.minecolonies.api.entity.citizen.citizenhandlers.ICitizenDiseaseHandler.class);
                when(illness.isSick()).thenReturn(on);
                when(who.getCitizenDiseaseHandler()).thenReturn(illness);
            }
            case "mourning" -> {
                var mourning = mock(com.minecolonies.api.entity.citizen.citizenhandlers.ICitizenMournHandler.class);
                when(mourning.isMourning()).thenReturn(on);
                when(who.getCitizenMournHandler()).thenReturn(mourning);
            }
            case "raid" -> stage.candles.calm = !on;
            case "gone" -> when(who.getEntity()).thenReturn(Optional.empty());
            default -> {
                Set<Integer> those = why.equals("eating") ? stage.candles.eating : why.equals("candle") ? stage.candles.held : stage.candles.busy;
                if (on) {
                    those.add(2);
                } else {
                    those.remove(2);
                }
            }
        }
        if (why.equals("gone") && !on) {
            places.remove(2);
            stand(2, AWAY);
        }
    }

    /** What stops them on the way lets them go at once, and they set out again a minute later. */
    @ParameterizedTest
    @ValueSource(strings = {"busy", "eating", "raid"})
    void onTheWaySomethingElseMayComeFirst(String why) throws Exception {
        stage.candles.far.put(2, 1000);
        awaited();
        run(200);
        assertEquals(Set.of(2), stage.candles.held);
        hinder(why, true);
        run(20);
        assertEquals(Set.of(), stage.candles.held);
        assertEquals(List.of("coming", "busy"), hints);
        hinder(why, false);
        stage.candles.far.clear();
        run(1000);
        assertFalse(open(), "not before a minute is over");
        run(300);
        assertTrue(open());
    }

    @Test
    void whoeverCannotGetThereGivesUpAndTriesAgain() throws Exception {
        stage.candles.lost.add(2);
        awaited();
        run(1100);
        assertEquals(Set.of(2), stage.candles.held);
        run(200);
        assertEquals(Set.of(), stage.candles.held, "a minute on the way is enough");
        stage.candles.walked.clear();
        run(900);
        assertEquals(Set.of(), stage.candles.walked, "they work for a minute");
        stage.candles.lost.clear();
        run(300);
        assertTrue(open());
    }

    @Test
    void whoeverComesBackToTheBoxIsToldAgain() throws Exception {
        awaited();
        hinder("busy", true);
        run(100);
        near(new BlockPos(150, 0, 0));
        run(1300);
        near(AT);
        run(100);
        assertEquals(List.of("busy", "busy"), hints);
    }

    @Test
    void theMayorWhoLeavesIsNotWaitedFor() throws Exception {
        stage.candles.far.put(2, 1000);
        awaited();
        run(200);
        near(new BlockPos(120, 0, 0));
        run(40);
        assertEquals(Set.of(2), stage.candles.held, "fifteen blocks are near enough");
        near(new BlockPos(122, 0, 0));
        run(20);
        assertEquals(Set.of(), stage.candles.held);
        assertFalse(open());
        tomorrow();
        assertTrue(open(), "alone when the day is over");
        assertFalse(stage.sights.toString().contains("unwrap"));
        assertEquals(1, past().size());
    }

    /** Whoever is by the box already waits until the mayor looks up from a menu. */
    @Test
    void theyWaitByTheBoxForTheMayorToLook() throws Exception {
        stage.candles.far.put(2, 10);
        awaited();
        run(100);
        reading = true;
        run(400);
        assertFalse(open());
        assertEquals(Set.of(2), stage.candles.held);
        reading = false;
        run(20);
        assertTrue(open());
        assertTrue(stage.sights.toString().contains("unwrap 2"));
    }

    /** The day ends, or the colonist dies, with them on the way: the present is opened or comes back once, and nobody is held. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void theWayIsCutShort(boolean dies) throws Exception {
        stage.candles.far.put(2, 1000);
        awaited();
        run(200);
        if (dies) {
            dies(2);
        } else {
            tomorrow();
        }
        run(40);
        assertTrue(open());
        assertEquals(dies ? 0 : 1, past().size());
        assertEquals(Set.of(), stage.candles.held);
        run(400);
        assertEquals(dies ? 0 : 1, past().size());
    }

    @Test
    void theBookSaysTheNextDayToComeToTheBox() throws Exception {
        hide(2, to(2, Taste.LIKE));
        assertEquals("hidden", state());
        tomorrow();
        var today = stage.calendarPages.page(stage.colony, alex);
        assertEquals("", today.holiday());
        assertEquals("opens", today.festivity().state());
        assertEquals("gift_exchange", ExchangeWords.told(today));
        assertEquals("Colonist 2", today.festivity().people().getFirst().name());
        ExchangeWords.Address box = ExchangeWords.address(today.festivity().people().getFirst()).orElseThrow();
        assertEquals(new ExchangeWords.Address(box.why(), true, "", 105, 0, 0, box.dimension()), box, "where the box stands");
        assertFalse(ask(3), "no more boxes");
        near(AT);
        stand(2, HOME);
        run(100);
        assertTrue(open());
        assertNull(stage.calendarPages.page(stage.colony, alex).festivity());
        assertEquals("", ExchangeWords.told(stage.calendarPages.page(stage.colony, alex)));
        assertNull(stage.exchange.page(stage.colony, UUID.randomUUID()));
    }

    @Test
    void theDebugCommandsBringItAbout() {
        assertTrue(stage.exchange.take(stage.colony, stage.player, "colonist 4"));
        assertEquals("box for Colonist 4 taken", stage.exchange.state(stage.colony, alex));
        HolidayNote note = down(AT);
        assertEquals("box for Colonist 4 at 105, 0, 0", stage.exchange.state(stage.colony, alex));
        put(note, new ItemStack(Items.APPLE));
        assertEquals("box for Colonist 4 at 105, 0, 0 with 1 minecraft:apple", stage.exchange.state(stage.colony, alex));
        tomorrow();
        assertTrue(stage.exchange.state(stage.colony, alex).endsWith(", waits to be opened: you are away or busy"));
        near(AT);
        assertTrue(stage.exchange.state(stage.colony, alex).endsWith(", waits to be opened: they come once you have waited"));
        assertTrue(stage.exchange.unwrap(stage.colony, alex));
        assertFalse(stage.exchange.unwrap(stage.colony, alex));
    }

    /** Its mod is gone and so is the colony: a letter keeps it until the mod is back. */
    @Test
    void aThingTheGameNoLongerKnowsOutlivesTheColony() {
        hide(2, new ItemStack(Items.DIAMOND, 1));
        stage.calendar.attach(CalendarData.factory().deserializer().apply(renamed(HolidayBase.save(stage.calendar)), null));
        stage.events.post(new me.bytefox.hearthvalley.api.event.ColonyDeleted(ColonyKey.of(stage.colony)));
        var letters = stage.letters.inBook(alex, java.util.Set.of());
        assertEquals(1, letters.size());
        assertTrue(letters.get(0).present().contains("gone_mod:gem"));
        assertFalse(stage.letters.take(stage.player, letters.get(0).id()), "still unknown");
        assertEquals(1, stage.letters.inBook(alex, java.util.Set.of()).size());
        assertEquals(List.of(), stage.warnings.stream().filter(line -> line.contains("no letter")).toList());
    }

    /** What is written in a present is nobody's number, though it may look like one. */
    @Test
    void aColonistComingBackChangesNothingInThePresent() {
        ItemStack paper = new ItemStack(Items.PAPER);
        String key = ColonyKey.of(stage.colony) + ":3";
        var words = new net.minecraft.nbt.CompoundTag();
        words.putString("words", key);
        paper.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(words));
        hide(2, paper);
        stage.events.post(new me.bytefox.hearthvalley.api.event.CitizenCameBack(key, ColonyKey.of(stage.colony) + ":9", who(3)));
        assertTrue(Boxes.kept(stage.calendar, stage.colony).contains(key));
    }

    @Test
    void takingPartIsToldOnce() throws Exception {
        HolidayNote note = box(2);
        assertEquals(List.of(), stage.deeds, "an empty box is no present");
        assertEquals("", put(note, to(2, Taste.LIKE)));
        assertEquals(List.of("gift_exchange 3 " + alex), stage.deeds);
    }
}
