package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.HolidayNote;
import me.bytefox.hearthvalley.calendar.CalendarData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What the holidays put into the talk menu and in which order, who speaks first, and that saves of both are read as they were. */
class HolidayOrderScenariosTest {
    private static final List<String> USUAL = List.of("how", "work", "likes", "gift", "news", "praise.none", "bye");

    private Stage stage;
    private UUID alex;
    private Inventory pockets;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage(IntStream.rangeClosed(1, 6).mapToObj(i -> "Colonist " + i).toArray(String[]::new));
        alex = stage.player.getUUID();
        pockets = stage.inventory(alex);
        stage.bornToday();
        stage.calendar.set(stage.colony, 0, 6);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private ICitizenData who(int id) {
        return stage.citizens.stream().filter(citizen -> citizen.getId() == id).findFirst().orElseThrow();
    }

    private void menu(int id, String... first) {
        assertEquals(java.util.stream.Stream.concat(List.of(first).stream(), USUAL.stream()).toList(), stage.talk.options(who(id), alex));
    }

    private String say(int id, String option) {
        return stage.talk.answer(stage.player, who(id), option).occasion();
    }

    private String greets(int id) {
        return stage.talk.open(stage.player, who(id)).occasion();
    }

    private static String words(String key, Object... args) {
        return Component.translatable("hearthvalley." + key, args).getString();
    }

    private void emptyPockets() {
        IntStream.range(0, pockets.getContainerSize()).forEach(slot -> pockets.setItem(slot, ItemStack.EMPTY));
    }

    private void saved(String name) throws Exception {
        try (var in = getClass().getResourceAsStream("/world-festivals/" + name + ".snbt")) {
            CompoundTag tag = TagParser.parseTag(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            CalendarData data = CalendarData.factory().deserializer().apply(tag, null);
            CompoundTag again = data.save(new CompoundTag(), null);
            // Only a title is saved another way since: it can have several holders, each for a time.
            CompoundTag honors = tag.getCompound("colonies").getCompound(Stage.COLONY.toString()).getCompound("honors");
            for (String title : java.util.Set.copyOf(honors.getAllKeys())) {
                CompoundTag one = honors.getCompound(title);
                one.putInt("days", 0);
                net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
                list.add(one);
                honors.put(title, list);
            }
            // The Night of Remembrance came since: the departed are more than names, and candles stand for them.
            tag.putInt("formatVersion", 3);
            tag.getCompound("colonies").getCompound(Stage.COLONY.toString()).put("candles", new net.minecraft.nbt.ListTag());
            tag.getCompound("colonies").getCompound(Stage.COLONY.toString()).put("spent", new net.minecraft.nbt.ListTag());
            assertEquals(tag, again, "saved again just as it was");
            stage.calendar.attach(data);
        }
    }

    private MayorBook.Calendar book() {
        return stage.calendarPages.page(stage.colony, alex);
    }

    @Test
    void aBouquetsChoicesComeBeforeTheUsualOnes() {
        menu(1, "bouquet");
        say(1, "bouquet.for:4:stranger:Colonist 4");
        menu(1, "bouquet");
        menu(4, "bouquet.give:Colonist 1", "bouquet");
        emptyPockets();
        menu(1, "bouquet.lost", "bouquet");
        menu(4, "bouquet.missing:Colonist 1", "bouquet");
        stage.birthdays.setToday(who(4));
        menu(4, "birthday", "bouquet.missing:Colonist 1", "bouquet");
        assertEquals(List.of(), stage.talk.choices(who(1), alex, "bouquet.lost"));
        assertEquals(3, stage.talk.choices(who(1), alex, "bouquet").size());
        stage.calendar.set(stage.colony, 0, 7);
        menu(1);
    }

    @Test
    void theFairsChoiceComesBeforeTheUsualOnes() {
        stage.job(who(2), "blacksmith");
        stage.calendar.set(stage.colony, 1, 1);
        menu(2, "fair.best:15");
        assertEquals("", say(2, "bouquet"), "no bouquets at the fair");
        assertEquals("praise.fair", say(2, "fair.best:15"));
        assertTrue(stage.talk.options(who(2), alex).stream().noneMatch(option -> option.startsWith("fair")));
    }

    @Test
    void theDebugLineTellsOfTheBouquet() {
        assertEquals("no bouquet", stage.flowers.state(stage.colony, alex));
        say(1, "bouquet.for:4:stranger:Colonist 4");
        assertEquals("bouquet 1@minecraft/overworld:1 -> 1@minecraft/overworld:4 stranger, with you", stage.flowers.state(stage.colony, alex));
    }

    @Test
    void anOldSaveKeepsTheBouquet() throws Exception {
        saved("flowers");
        assertEquals("lost", book().festivity().state());
        HolidayNote note = new HolidayNote(new UUID(414035730L << 32 | -117356098 & 0xFFFFFFFFL, (long) -1509250913 << 32 | 2013120926),
                Stage.COLONY.toString(), 5, 0, 6, 1, alex, java.util.Map.of("from", "Colonist 1", "to", "Colonist 4"));
        pockets.add(Bouquets.stack(note));
        assertEquals("carry", book().festivity().state());
        assertEquals("holiday.flowers.receive.stranger", say(4, "bouquet.give:Colonist 1"));
        assertEquals("flowers.met", book().past().getLast().event());
    }

    @Test
    void anOldSaveKeepsTheCraftspersonOfTheYear() throws Exception {
        saved("fair");
        assertEquals("done", book().festivity().state());
        assertEquals(List.of(new MayorBook.Title(2, "fair", 15)), book().titles());
        assertEquals(List.of("fair"), stage.talk.titles(who(2)));
        assertEquals("fair.won", book().past().getFirst().event());
        stage.morning.bell(stage.colony);
        assertEquals(words("holiday.fair.chat.done", "Colonist 2"), stage.chat.getLast());
        stage.calendar.next(stage.colony);
        assertEquals(1, book().past().size(), "the village has nothing left to choose");
    }
}
