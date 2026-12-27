package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.mojang.authlib.GameProfile;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.ColonyDeleted;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.HolidayItem;
import me.bytefox.hearthvalley.calendar.HolidayNote;
import me.bytefox.hearthvalley.calendar.BouquetNotes;
import me.bytefox.hearthvalley.calendar.CalendarData;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.gifts.GiftMenu;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The Flower Festival's bouquet as a thing the mayor has with them, loses and keeps. */
class BouquetScenariosTest {
    private Stage stage;
    private Inventory pockets;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage(IntStream.rangeClosed(1, 5).mapToObj(i -> "Colonist " + i).toArray(String[]::new));
        stage.calendar.set(stage.colony, 0, 6);
        pockets = stage.inventory(stage.player.getUUID());
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private ICitizenData who(int id) {
        return stage.citizens.stream().filter(citizen -> citizen.getId() == id).findFirst().orElseThrow();
    }

    private List<String> options(int id) {
        return stage.talk.options(who(id), stage.player.getUUID());
    }

    private String say(int id, String option) {
        return stage.talk.answer(stage.player, who(id), option).occasion();
    }

    private String note(int id, String option) {
        return stage.talk.answer(stage.player, who(id), option).note().getString();
    }

    private void take(int from, int to) {
        assertEquals("holiday.flowers.send.stranger", say(from, "bouquet.for:" + to + ":stranger:Colonist " + to));
    }

    private static List<ItemStack> bouquets(Inventory pockets) {
        return IntStream.range(0, pockets.getContainerSize()).mapToObj(pockets::getItem).filter(stack -> HolidayItem.read(stack).isPresent()).toList();
    }

    /** Whom the bouquets in the player's inventory are for. */
    private List<String> carried() {
        return bouquets(pockets).stream().map(stack -> HolidayItem.read(stack).orElseThrow().name("to")).toList();
    }

    /** The player puts what they carry in a chest. */
    private ItemStack putAway() {
        ItemStack stack = bouquets(pockets).getFirst();
        IntStream.range(0, pockets.getContainerSize()).filter(slot -> pockets.getItem(slot) == stack).forEach(slot -> pockets.setItem(slot, ItemStack.EMPTY));
        return stack;
    }

    private MayorBook.Festivity page() {
        return stage.calendarPages.page(stage.colony, stage.player.getUUID()).festivity();
    }

    private List<String> pagePeople() {
        return page().people().stream().map(MayorBook.Somebody::name).toList();
    }

    private String rung() {
        stage.chat.clear();
        stage.morning.bell(stage.colony);
        return stage.chat.getLast();
    }

    private static String words(String key, Object... args) {
        return Component.translatable("hearthvalley." + key, args).getString();
    }

    private void restart(java.util.function.Consumer<CompoundTag> change) {
        CompoundTag tag = stage.calendarData.save(new CompoundTag(), null);
        change.accept(tag);
        stage.calendar.attach(CalendarData.factory().deserializer().apply(tag, null));
    }

    /** Bouquets as they were saved before they were things: without an id. */
    private static void withoutIds(CompoundTag tag) {
        for (String key : List.copyOf(tag.getAllKeys())) {
            if (key.equals("bouquets")) {
                CompoundTag bouquets = tag.getCompound(key);
                bouquets.getAllKeys().forEach(player -> bouquets.getCompound(player).remove("id"));
            } else if (tag.get(key) instanceof CompoundTag inner) {
                withoutIds(inner);
            } else if (tag.get(key) instanceof net.minecraft.nbt.ListTag list) {
                list.forEach(one -> {
                    if (one instanceof CompoundTag inner) {
                        withoutIds(inner);
                    }
                });
            }
        }
    }

    @Test
    void theGiverPutsTheBouquetInTheMayorsHands() {
        take(1, 4);
        HolidayNote note = HolidayItem.read(bouquets(pockets).getFirst()).orElseThrow();
        assertEquals(1, bouquets(pockets).size());
        assertEquals(List.of("Colonist 1", "Colonist 4", Stage.COLONY.toString(), stage.player.getUUID()),
                List.of(note.name("from"), note.name("to"), note.colony(), note.mayor()));
        assertEquals(List.of(words("bouquet.from", "Colonist 1"), words("bouquet.to", "Colonist 4"),
                words("book.village.date", Component.translatable("hearthvalley.season.spring"), 6, 1)),
                BouquetNotes.words(bouquets(pockets).getFirst()).stream().map(Component::getString).toList());
        verify(pockets.player, never()).drop(any(ItemStack.class), eq(false));
    }

    @Test
    void withNoRoomItFallsAtTheirFeetInCreativeToo() {
        var lying = mock(net.minecraft.world.entity.item.ItemEntity.class);
        when(pockets.player.drop(any(ItemStack.class), eq(false))).thenReturn(lying);
        for (boolean creative : new boolean[] {false, true}) {
            when(pockets.player.hasInfiniteMaterials()).thenReturn(creative);
            IntStream.range(0, 36).forEach(slot -> pockets.setItem(slot, new ItemStack(Items.DIRT, 64)));
            var answer = stage.talk.answer(stage.player, who(creative ? 2 : 1), "bouquet.for:4:stranger:Colonist 4");
            assertEquals(words("menu.bouquet.dropped", "Colonist 4"), answer.note().getString());
            assertEquals("lost", page().state());
        }
        verify(pockets.player, org.mockito.Mockito.times(2)).drop(any(ItemStack.class), eq(false));
        verify(lying, org.mockito.Mockito.times(2)).setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
    }

    @Test
    void itIsGivenOnlyFromTheMayorsHandsAndIsGoneThen() {
        take(1, 4);
        assertEquals("holiday.flowers.meet", stage.talk.open(stage.player, who(4)).occasion());
        ItemStack bouquet = putAway();
        assertEquals("greet", stage.talk.open(stage.player, who(4)).occasion());
        assertTrue(options(4).contains("bouquet.missing:Colonist 1"));
        assertFalse(options(4).stream().anyMatch(option -> option.startsWith("bouquet.give")));
        assertEquals("", say(4, "bouquet.give:Colonist 1"), "whatever a client sends");
        assertEquals("", say(4, "bouquet.missing:Colonist 1"));
        pockets.add(bouquet);
        assertFalse(options(4).stream().anyMatch(option -> option.startsWith("bouquet.missing")));
        assertEquals("holiday.flowers.receive.stranger", say(4, "bouquet.give:Colonist 1"));
        assertEquals(List.of(), carried());
    }

    @Test
    void inTheOffHandItIsWithThemToo() {
        take(1, 4);
        pockets.setItem(Inventory.SLOT_OFFHAND, putAway());
        assertEquals("holiday.flowers.receive.stranger", say(4, "bouquet.give:Colonist 1"));
        assertTrue(pockets.getItem(Inventory.SLOT_OFFHAND).isEmpty());
    }

    @Test
    void onlyTheMayorWhoTookItCanBringIt() {
        ServerPlayer second = mock(ServerPlayer.class);
        UUID id = UUID.randomUUID();
        when(second.getUUID()).thenReturn(id);
        when(second.getGameProfile()).thenReturn(new GameProfile(id, "Sam"));
        stage.member(id, IPermissions.OFFICER_RANK_ID);
        take(1, 4);
        stage.inventory(id).add(putAway());
        assertFalse(stage.talk.options(who(4), id).stream().anyMatch(option -> option.startsWith("bouquet.give")));
        assertEquals("", stage.talk.answer(second, who(4), "bouquet.give:Colonist 1").occasion());
        // Not even with a bouquet of their own from the same colonist to the same one.
        stage.talk.answer(second, who(1), "bouquet.for:4:stranger:Colonist 4");
        assertEquals(2, bouquets(stage.inventory(id)).size());
        assertEquals("holiday.flowers.receive.stranger", stage.talk.answer(second, who(4), "bouquet.give:Colonist 1").occasion());
        assertEquals(stage.player.getUUID(), HolidayItem.read(bouquets(stage.inventory(id)).getFirst()).orElseThrow().mayor(), "theirs is gone, not mine");
    }

    @Test
    void aLostBouquetIsMadeAgainAsOftenAsItIsLost() {
        take(1, 4);
        assertFalse(options(1).contains("bouquet.lost"), "it is with them");
        assertEquals("", say(1, "bouquet.lost"));
        for (int i = 0; i < 5; i++) {
            putAway();
            assertTrue(options(1).contains("bouquet.lost"));
            assertFalse(options(2).contains("bouquet.lost"));
            assertEquals("", say(2, "bouquet.lost"));
            assertEquals("holiday.flowers.again", say(1, "bouquet.lost"));
            assertEquals(List.of("Colonist 4"), carried());
        }
        assertEquals("holiday.flowers.receive.stranger", say(4, "bouquet.give:Colonist 1"));
        assertFalse(options(1).stream().anyMatch(option -> option.startsWith("bouquet")));
        assertEquals("", say(1, "bouquet.lost"), "it was brought");
    }

    @Test
    void onlyOneOfTheCopiesCounts() {
        take(1, 4);
        ItemStack found = putAway();
        say(1, "bouquet.lost");
        pockets.add(found);
        assertEquals(2, carried().size());
        say(4, "bouquet.give:Colonist 1");
        assertEquals(1, carried().size(), "a keepsake");
        int rapport = stage.bonds.rapport(who(1), who(4));
        assertEquals("", say(4, "bouquet.give:Colonist 1"));
        assertFalse(options(4).stream().anyMatch(option -> option.startsWith("bouquet")));
        assertEquals(rapport, stage.bonds.rapport(who(1), who(4)));
        assertEquals("done", page().state());
    }

    @Test
    void anotherBouquetTakesThePlaceOfTheFirst() {
        take(1, 4);
        ItemStack chest = putAway();
        say(1, "bouquet.lost");
        pockets.add(chest.copy());
        take(2, 3);
        assertEquals(List.of("Colonist 3"), carried(), "every copy of the first is gone");
        pockets.add(chest);
        assertFalse(options(4).stream().anyMatch(option -> option.startsWith("bouquet.")));
        assertEquals("", say(4, "bouquet.give:Colonist 1"), "the one from the chest is for nobody");
        assertEquals("holiday.flowers.receive.stranger", say(3, "bouquet.give:Colonist 2"));
        assertEquals(List.of("Colonist 4"), carried());
    }

    @Test
    void theSameBouquetTakenTwiceIsOne() {
        take(1, 4);
        take(1, 4);
        assertEquals(1, carried().size());
        ItemStack chest = putAway();
        take(1, 4);
        putAway();
        pockets.add(chest);
        assertTrue(options(4).contains("bouquet.give:Colonist 1"));
    }

    @Test
    void whenTheGiverIsGoneAnotherGivesOne() {
        take(1, 4);
        putAway();
        stage.faraway.add(1);
        assertEquals("choose", page().state());
        assertTrue(options(4).contains("bouquet.missing:"), "nobody to name");
        assertEquals("", say(1, "bouquet.lost"));
        ICitizenData gone = who(1);
        stage.faraway.clear();
        stage.afterlife.died(gone, stage.now());
        stage.citizens.remove(gone);
        assertEquals("choose", page().state());
        take(2, 4);
        assertEquals("holiday.flowers.receive.stranger", say(4, "bouquet.give:Colonist 2"));
    }

    @Test
    void theBookAndTheBellKnowItIsNotWithThem() {
        take(1, 4);
        assertEquals("carry", page().state());
        assertEquals(List.of("Colonist 4", "Colonist 1"), pagePeople());
        assertEquals(words("holiday.flowers.chat.carry", "Colonist 4"), rung());
        putAway();
        assertEquals("lost", page().state());
        assertEquals(List.of("Colonist 1", "Colonist 4"), pagePeople(), "who makes another comes first");
        assertEquals(words("holiday.flowers.chat.lost", "Colonist 1"), rung());
        assertEquals("greet", stage.talk.open(stage.player, who(2)).occasion(), "nobody else asks");
        assertTrue(stage.flowers.state(stage.colony, stage.player.getUUID()).endsWith("not with you"));
        say(1, "bouquet.lost");
        assertTrue(stage.flowers.state(stage.colony, stage.player.getUUID()).endsWith(", with you"));
    }

    @Test
    void afterTheFestivalItIsAKeepsake() {
        take(1, 4);
        ItemStack bouquet = bouquets(pockets).getFirst();
        assertFalse(BouquetNotes.refresh(bouquet, stage.flowers::passed), "the day is on");
        stage.nextDay();
        assertTrue(BouquetNotes.refresh(bouquet, stage.flowers::passed), "the day passed, whether anybody came to the colony or not");
        assertFalse(BouquetNotes.refresh(bouquet, stage.flowers::passed), "written once");
        assertEquals(words("bouquet.over"), BouquetNotes.words(bouquet).getLast().getString());
        stage.calendar.next(stage.colony);
        assertFalse(options(4).stream().anyMatch(option -> option.startsWith("bouquet")));
        assertEquals("", say(4, "bouquet.give:Colonist 1"));
        assertEquals("", say(1, "bouquet.lost"));
        // Nor a year later.
        IntStream.range(0, 95).forEach(day -> stage.calendar.next(stage.colony));
        assertEquals("choose", page().state());
        assertFalse(options(4).contains("bouquet.give:Colonist 1"));
        assertTrue(stage.flowers.passed(HolidayItem.read(bouquet).orElseThrow()));
        assertEquals(List.of("Colonist 4"), carried());
    }

    @Test
    void aDeletedColonysBouquetIsAKeepsake() {
        take(1, 4);
        var note = HolidayItem.read(bouquets(pockets).getFirst()).orElseThrow();
        stage.events.post(new ColonyDeleted(Stage.COLONY));
        assertTrue(stage.flowers.passed(note));
        assertTrue(stage.flowers.passed(new HolidayNote(note.id(), "?", 5, 0, 6, 1, note.mayor(), java.util.Map.of())));
    }

    @Test
    void itOutlivesARestartAndANewNumber() {
        take(1, 4);
        restart(tag -> { });
        assertTrue(options(4).contains("bouquet.give:Colonist 1"));
        ICitizenData four = who(4);
        String before = Citizens.key(four);
        when(four.getId()).thenReturn(9);
        stage.events.post(new CitizenCameBack(before, Citizens.key(four), four));
        assertEquals("holiday.flowers.receive.stranger", say(9, "bouquet.give:Colonist 1"));
        assertEquals(List.of(), carried());
    }

    @Test
    void aBouquetFromBeforeTheyWereThingsIsMadeAnew() {
        take(1, 4);
        putAway();
        restart(BouquetScenariosTest::withoutIds);
        assertEquals("lost", page().state());
        assertEquals("holiday.flowers.again", say(1, "bouquet.lost"));
        assertEquals("holiday.flowers.receive.stranger", say(4, "bouquet.give:Colonist 1"));
    }

    @Test
    void itIsNoGift() {
        take(1, 4);
        assertFalse(GiftMenu.giftable(bouquets(pockets).getFirst(), RegistryAccess.EMPTY));
        assertTrue(GiftMenu.giftable(new ItemStack(Items.SADDLE), RegistryAccess.EMPTY));
        assertNotEquals("", note(1, "bouquet.for:4:stranger:Colonist 4"));
    }
}
