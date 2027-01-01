package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.content.ContentLibrary;
import me.bytefox.hearthvalley.friendship.Happening;
import me.bytefox.hearthvalley.letters.LetterData;
import me.bytefox.hearthvalley.personality.Archetypes;
import me.bytefox.hearthvalley.voice.LineBook;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * What friends send: three special presents from a best friend, each once and signed; one from everyone who has just become
 * a friend; something after their character or for what happened to them; and nothing that can't be read is lost.
 */
class PresentScenariosTest {
    private static final List<String> EVENTS = List.of("level", "child", "well", "built", "tournament", "raid", "help");

    private Stage stage;
    private ICitizenData darcy;
    private ICitizenData casey;
    private UUID alex;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey", "Mia Kerr");
        darcy = stage.citizens.get(0);
        casey = stage.citizens.get(1);
        alex = stage.player.getUUID();
        stage.calendar.next(stage.colony);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private List<LetterData.Letter> letters() {
        return stage.letters.of(alex);
    }

    private ItemStack present(int letter) {
        return stage.letters.present(letters().get(letter));
    }

    private String item(LetterData.Letter letter) {
        ItemStack stack = stage.letters.present(letter);
        return stack.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private void days(int days) {
        for (int day = 0; day < days; day++) {
            stage.calendar.next(stage.colony);
        }
    }

    /** Reads every letter and takes what's in it, so friends go on writing. */
    private void emptyTheBox() {
        letters().forEach(letter -> {
            stage.letters.read(alex, letter.id());
            stage.letters.take(stage.player, letter.id());
        });
        stage.letters.clearRead(alex, Stage.COLONY);
    }

    @Test
    void aBestFriendGivesThreeSpecialPresentsInOrderAndEachOnce() {
        stage.job(darcy, "swineherder");
        stage.friendship.change(darcy, alex, 90);
        stage.dice(0);
        List<String> special = new java.util.ArrayList<>();
        List<Integer> when = new java.util.ArrayList<>();
        for (int day = 0; day < 90; day++) {
            stage.calendar.next(stage.colony);
            for (LetterData.Letter letter : letters()) {
                if (letter.key().contains("gift_special") || letter.key().contains("gift_rare")) {
                    special.add(item(letter));
                    when.add(letter.calendarDay());
                }
            }
            emptyTheBox();
        }
        assertEquals(List.of("minecraft:pink_banner", "minecraft:saddle", "minecraft:snout_armor_trim_smithing_template"), special);
        assertTrue(when.get(1) - when.get(0) >= 14 && when.get(2) - when.get(1) >= 14, "two weeks between them: " + when);
    }

    @Test
    void theBuildingDoesNotChooseTheSpecialPresent() {
        stage.job(darcy, "swineherder");
        var hut = org.mockito.Mockito.mock(com.minecolonies.api.colony.buildings.IBuilding.class);
        when(hut.getBuildingLevel()).thenReturn(5);
        when(darcy.getWorkBuilding()).thenReturn(hut);
        stage.friendship.change(darcy, alex, 90);
        stage.dice(0);
        days(1);
        assertEquals("minecraft:pink_banner", item(letters().get(0)));
    }

    @Test
    void theNextSpecialPresentFollowsTheColonistThroughANewTradeADeathAndASave() {
        stage.job(darcy, "swineherder");
        stage.letters.writeNow(darcy, alex, "special");
        assertEquals("minecraft:pink_banner", item(letters().get(0)));
        stage.job(darcy, "cook");
        stage.letters.writeNow(darcy, alex, "special");
        assertEquals("minecraft:book", item(letters().get(0)), "the cook's second");
        ICitizenData back = stage.newcomer(9, "Darcy Abbott");
        stage.job(back, "cook");
        stage.events.post(new CitizenCameBack(Citizens.key(darcy), Citizens.key(back), back));
        stage.letters.attach(LetterData.factory().deserializer().apply(stage.letterData.save(new CompoundTag(), null), null));
        stage.letters.writeNow(back, alex, "special");
        assertEquals("minecraft:music_disc_wait", item(letters().get(0)));
        stage.letters.writeNow(back, alex, "special");
        assertEquals("", item(letters().get(0)), "there is no fourth");
    }

    private static String key(Component line) {
        return ((TranslatableContents) line.getContents()).getKey();
    }

    @Test
    void aSpecialPresentSaysWhoItIsFrom() {
        stage.job(darcy, "swineherder");
        stage.letters.writeNow(darcy, alex, "special");
        ItemStack banner = present(0);
        List<Component> lines = banner.get(DataComponents.LORE).lines();
        assertEquals(List.of("hearthvalley.present.from", "hearthvalley.book.village.date"), lines.stream().map(PresentScenariosTest::key).toList());
        Object[] from = ((TranslatableContents) lines.get(0).getContents()).getArgs();
        assertEquals("Darcy Abbott", from[0] instanceof Component name ? name.getString() : from[0]);
        assertEquals("com.minecolonies.job.swineherder", key((Component) from[1]));
        assertEquals("hearthvalley.present.banner", key(banner.get(DataComponents.CUSTOM_NAME)));
        stage.letters.writeNow(darcy, alex, "special");
        assertFalse(present(0).has(DataComponents.CUSTOM_NAME), "a saddle keeps its name");
        stage.letters.writeNow(darcy, alex, "good");
        assertTrue(present(0).get(DataComponents.LORE).lines().isEmpty(), "only the special ones are signed");
    }

    @Test
    void aSpecialPresentIsRareAndTheOthersStayAsTheyAre() {
        stage.job(darcy, "swineherder");
        for (int number = 1; number <= 3; number++) {
            stage.letters.writeNow(darcy, alex, "special_" + number);
            assertEquals(Rarity.RARE, present(0).getRarity(), item(letters().get(0)));
        }
        stage.letters.writeNow(darcy, alex, "good");
        assertFalse(present(0).getComponentsPatch().toString().contains("rarity"), "" + present(0).getComponentsPatch());
    }

    @Test
    void theCouriersCompassPointsToTheTownHall() {
        BlockPos hall = new BlockPos(100, 70, -40);
        when(stage.colony.getServerBuildingManager().getTownHall().getPosition()).thenReturn(hall);
        stage.job(darcy, "deliveryman");
        stage.letters.writeNow(darcy, alex, "special_2");
        ItemStack compass = present(0);
        var points = compass.get(DataComponents.LODESTONE_TRACKER);
        assertEquals(hall, points.target().orElseThrow().pos());
        assertFalse(points.tracked(), "no lodestone is needed there");
        assertEquals("hearthvalley.present.compass", key(compass.get(DataComponents.LORE).lines().get(0)));
        stage.job(darcy, "deliveryman");
        when(stage.colony.getServerBuildingManager().getTownHall()).thenReturn(null);
        when(stage.colony.getCenter()).thenReturn(new BlockPos(1, 2, 3));
        stage.letters.writeNow(darcy, alex, "special_2");
        assertEquals(new BlockPos(1, 2, 3), present(0).get(DataComponents.LODESTONE_TRACKER).target().orElseThrow().pos());
    }

    @Test
    void aNewFriendSendsOneGoodPresentOnTheNextDay() {
        stage.job(darcy, "baker");
        stage.dice(0.9);
        stage.friendship.change(darcy, alex, 19);
        days(1);
        assertTrue(letters().isEmpty(), "not a friend yet");
        stage.friendship.change(darcy, alex, 1);
        days(1);
        assertEquals(1, letters().size());
        assertEquals("minecolonies:lembas_scone", item(letters().get(0)), "a good one, whatever the bakery's level");
        assertTrue(letters().get(0).key().startsWith("hearthvalley.line.letter.gift_first."), letters().get(0).key());
        days(5);
        stage.friendship.change(darcy, alex, -10);
        stage.friendship.change(darcy, alex, 12);
        days(5);
        assertEquals(1, letters().size(), "once ever");
    }

    @Test
    void newFriendsPresentsComeOneADayBesidesTheWeeksTwoLetters() {
        stage.dice(0);
        for (ICitizenData citizen : stage.citizens) {
            stage.friendship.change(citizen, alex, 20);
        }
        ICitizenData best = stage.newcomer(4, "Ada Moss");
        stage.friendship.change(best, alex, 90);
        days(1);
        assertEquals(2, letters().size(), "the best friend's letter and one first present");
        days(1);
        assertEquals(4, letters().size());
        days(1);
        assertEquals(5, letters().size(), "the week's two are out, the third friend's present isn't one of them");
        days(3);
        assertEquals(5, letters().size());
        assertEquals(3, letters().stream().filter(letter -> !letter.author().equals("Ada Moss")).map(LetterData.Letter::author).distinct().count());
    }

    @Test
    void aFriendOfBeforeSendsNoFirstPresent() {
        stage.dice(0.9);
        stage.friendship.change(darcy, alex, 25);
        // The world as an older version left it: they are friends, and nothing waits.
        stage.letters.attach(new LetterData());
        days(2);
        stage.friendship.change(darcy, alex, 20);
        days(2);
        stage.friendship.change(darcy, alex, -30);
        stage.friendship.change(darcy, alex, 10);
        days(2);
        assertTrue(letters().isEmpty(), "" + letters());
    }

    @Test
    void aBoxOfTheFormatBeforeStaysAsItWas() throws Exception {
        CompoundTag old = net.minecraft.nbt.TagParser.parseTag("{formatVersion: 2, next: 8, players: {\"" + alex + "\": [{id: 7, colony: \""
                + Stage.COLONY + "\", author: \"Darcy Abbott\", key: \"hearthvalley.line.letter.gift_special.quiet.1\", holiday: \"\","
                + " present: \"{count: 1, id: \\\"minecraft:bow\\\"}\", day: 1, read: 1b, taken: 0b}]}, special: {\"" + alex + "\": {\""
                + Stage.COLONY + "\": 1}}, written: {}}");
        LetterData data = LetterData.factory().deserializer().apply(old, null);
        stage.letters.attach(data);
        assertEquals("minecraft:bow", item(letters().get(0)));
        assertTrue(LineBook.bundled().has("letter.gift_special.quiet"), "and has its words");
        stage.job(darcy, "swineherder");
        stage.friendship.change(darcy, alex, 90);
        stage.dice(0);
        days(1);
        assertFalse(letters().get(0).key().contains("gift_special"), "the pause since the last one goes on");
        stage.letters.writeNow(darcy, alex, "special");
        assertEquals("minecraft:pink_banner", item(letters().get(0)), "the bow isn't one of the three");
        assertTrue(stage.letters.take(stage.player, 7));
        assertEquals(3, data.save(new CompoundTag(), null).getInt("formatVersion"));
    }

    @Test
    void aFirstPresentWaitsForThePileToBeReadAndForAQuarrelToPass() {
        stage.dice(0.9);
        for (int i = 0; i < 10; i++) {
            stage.letters.writeNow(casey, alex, "none");
        }
        stage.friendship.change(darcy, alex, 20);
        days(2);
        assertEquals(10, letters().size());
        letters().forEach(letter -> stage.letters.read(alex, letter.id()));
        stage.friendship.change(darcy, alex, -40);
        days(2);
        assertTrue(letters().stream().noneMatch(letter -> letter.author().equals("Darcy Abbott")), "not from one who is hurt");
        stage.friendship.change(darcy, alex, 40);
        days(2);
        assertEquals(1, letters().stream().filter(letter -> letter.author().equals("Darcy Abbott")).count());
    }

    @Test
    void withLettersSwitchedOffAFirstPresentWaits() {
        stage.letters.on(() -> false);
        stage.dice(0.9);
        stage.friendship.change(darcy, alex, 20);
        days(2);
        assertTrue(letters().isEmpty());
        stage.letters.on(() -> true);
        days(1);
        assertEquals(1, letters().size());
    }

    @Test
    void aChildSendsTheirTreasuresAndNoSpecialPresents() {
        when(darcy.isChild()).thenReturn(true);
        // A grown-up who is a child all at once is somebody else, whom nobody knows yet.
        stage.chronicle.look(stage.colony);
        stage.friendship.change(darcy, alex, 90);
        stage.dice(0);
        days(1);
        assertEquals("minecraft:dandelion", item(letters().get(0)));
        assertEquals(6, present(0).getCount(), "a best friend's three twice over");
        assertTrue(letters().get(0).key().contains("letter.gift.child."), letters().get(0).key());
        assertEquals(0, stage.letterData.save(new CompoundTag(), null).getCompound("specials").size());
    }

    /** What the newest letter is about and in whose voice: {@code gift_event.raid.quiet}. */
    private String said() {
        return letters().get(0).key().replaceFirst("hearthvalley\\.line\\.letter\\.", "").replaceFirst("\\.\\d+(\\.f)?$", "");
    }

    private String sent(ICitizenData citizen, String tier) {
        stage.letters.writeNow(citizen, alex, tier);
        assertFalse(present(0).isEmpty(), tier + " came empty");
        return said();
    }

    @Test
    void everyKindOfPresentHasWordsOfItsOwnInTheWritersVoice() {
        stage.dice(0);
        for (var character : Archetypes.parse(ContentLibrary.bundled(Archetypes.FILE))) {
            String who = character.id();
            stage.letters.attach(new LetterData());
            stage.personalities.setArchetype(darcy, who);
            stage.job(darcy, "baker");
            assertEquals("gift_first." + who, sent(darcy, "first"));
            assertEquals("gift." + who, sent(darcy, "common"));
            assertEquals("gift." + who, sent(darcy, "good"));
            assertEquals("gift_special." + who, sent(darcy, "special"));
            assertEquals("gift_rare." + who, sent(darcy, "special"));
            assertEquals("gift_rare." + who, sent(darcy, "special"));
            for (String event : EVENTS) {
                assertEquals("gift_event." + event + "." + character.family(), sent(darcy, "event_" + event));
            }
            stage.personalities.setArchetype(casey, who);
            assertEquals("gift_own." + who, sent(casey, "common"), "without a trade");
        }
    }

    @Test
    void aChildWritesOfAPresentAsAChild() {
        when(darcy.isChild()).thenReturn(true);
        for (var character : Archetypes.parse(ContentLibrary.bundled(Archetypes.FILE))) {
            stage.personalities.setArchetype(darcy, character.id());
            assertEquals("gift_first.child", sent(darcy, "first"));
            assertEquals("gift.child", sent(darcy, "common"));
            assertEquals("gift_event.well.child", sent(darcy, "event_well"));
            for (String event : EVENTS) {
                // Their trade has no good present for a level: there is no trade.
                if (!event.equals("well") && !event.equals("level")) {
                    assertEquals("gift.child", sent(darcy, "event_" + event), event);
                }
            }
            for (String tier : List.of("special", "special_1", "special_2", "special_3", "event_level")) {
                stage.letters.writeNow(darcy, alex, tier);
                assertEquals("note.child", said(), tier);
                assertTrue(present(0).isEmpty(), tier);
            }
        }
    }

    @Test
    void oneWithoutATradeSendsWhatTheirCharacterWould() {
        stage.personalities.setArchetype(darcy, "joker");
        stage.friendship.change(darcy, alex, 65);
        stage.dice(0);
        days(1);
        assertEquals("minecraft:slime_ball", item(letters().get(0)));
    }

    @Test
    void someOfTheCommonPresentsAreAfterTheCharacter() {
        stage.personalities.setArchetype(darcy, "joker");
        stage.job(darcy, "baker");
        Dice.use(new java.util.Random(11));
        int own = 0;
        for (int i = 0; i < 1000; i++) {
            stage.letters.writeNow(darcy, alex, "common");
            own += List.of("minecraft:slime_ball", "minecraft:jack_o_lantern").contains(item(letters().get(0))) ? 1 : 0;
        }
        assertEquals(0.3, own / 1000.0, 0.05);
    }

    @Test
    void whatHappenedOfLateBringsAPresentOnce() {
        stage.job(darcy, "baker");
        List<Happening> lately = new java.util.ArrayList<>(List.of(new Happening("raid", 12), new Happening("work", 12)));
        stage.letters.lately((citizen, player) -> citizen == darcy && player.equals(alex) ? lately : List.of());
        stage.dice(0);
        stage.letters.writeNow(darcy, alex, "common");
        assertEquals("minecraft:golden_carrot", item(letters().get(0)));
        stage.letters.writeNow(darcy, alex, "common");
        assertEquals("minecraft:cookie", item(letters().get(0)), "the raid has had its present");
        lately.set(0, new Happening("raid", 15));
        stage.letters.writeNow(darcy, alex, "common");
        assertEquals("minecraft:golden_carrot", item(letters().get(0)), "another raid");
        lately.set(0, new Happening("level", 16));
        stage.letters.writeNow(darcy, alex, "common");
        assertEquals("minecraft:cake", item(letters().get(0)), "a new level: a good present of the trade");
        lately.set(0, new Happening("fair", 17));
        stage.letters.writeNow(darcy, alex, "common");
        assertEquals("minecraft:cookie", item(letters().get(0)), "the fair's winner sends nothing for it");
    }

    @Test
    void whatThePlayerCouldThankForComesWithAPresentForAWeek() {
        stage.job(darcy, "baker");
        stage.dice(0);
        stage.occasions.happened(darcy, "raid");
        // Thanked for already: the present comes all the same.
        stage.occasions.thanked(darcy, alex);
        stage.letters.writeNow(darcy, alex, "common");
        assertEquals("minecraft:golden_carrot", item(letters().get(0)));
        stage.letters.writeNow(darcy, alex, "common");
        assertEquals("minecraft:cookie", item(letters().get(0)), "one present for it");
        stage.occasions.happened(darcy, "child");
        for (int day = 0; day < 7; day++) {
            stage.nextDay();
        }
        stage.letters.writeNow(darcy, alex, "common");
        assertEquals("minecraft:cookie", item(letters().get(0)), "a week later it's no news");
    }

    @Test
    void helpBringsAPresentOnlyToTheOneHelped() {
        stage.job(darcy, "baker");
        stage.dice(0);
        stage.occasions.helped(darcy, UUID.randomUUID());
        stage.letters.writeNow(darcy, alex, "common");
        assertEquals("minecraft:cookie", item(letters().get(0)));
        stage.occasions.helped(darcy, alex);
        stage.letters.writeNow(darcy, alex, "common");
        assertEquals("minecraft:potion", item(letters().get(0)));
    }

    @Test
    void theCraftspersonOfTheYearSendsNothingForTheTitle() {
        stage.job(darcy, "baker");
        stage.dice(0);
        stage.occasions.happened(darcy, "fair");
        stage.letters.writeNow(darcy, alex, "common");
        assertEquals("minecraft:cookie", item(letters().get(0)));
    }

    @Test
    void eachHolidayHasItsOwnPresentTheDayAfter() {
        stage.job(darcy, "baker");
        stage.friendship.change(darcy, alex, 65);
        stage.dice(0);
        java.util.Map<String, String> came = new java.util.TreeMap<>();
        for (var holiday : stage.calendarTable.holidays()) {
            stage.letters.attach(new LetterData());
            stage.letters.on(() -> false);
            stage.calendar.set(stage.colony, holiday.season(), holiday.day() - 1 < 1 ? 1 : holiday.day());
            stage.letters.on(() -> true);
            stage.calendar.next(stage.colony);
            letters().stream().filter(letter -> letter.holiday().equals(holiday.id())).findFirst()
                    .ifPresent(letter -> came.put(holiday.id(), item(letter)));
        }
        // Founding Day is kept from the second year on: LetterScenariosTest has it.
        assertEquals(java.util.Map.of("flowers", "minecraft:pink_petals", "fair", "minecraft:cookie", "tournament", "minecraft:target",
                "harvest", "minecraft:pumpkin_pie", "gift_exchange", "minecraft:red_candle"), came);
    }

    @Test
    void aHolidaysPresentCanBeAModsWhenTheModIsThere() {
        Dice.use(new java.util.Random(5));
        assertEquals(java.util.Set.of("minecraft:pumpkin_pie", "minecolonies:plain_cheesecake"), harvest());
        stage.presentMods.add("farmersdelight");
        assertTrue(harvest().contains("farmersdelight:apple_cider"));
    }

    /** All that comes after the Harvest Festival. */
    private java.util.Set<String> harvest() {
        java.util.Set<String> came = new java.util.TreeSet<>();
        for (int i = 0; i < 100; i++) {
            stage.letters.writeNow(darcy, alex, "holiday_harvest");
            Component name = present(0).get(DataComponents.ITEM_NAME);
            came.add(present(0).is(net.minecraft.world.item.Items.PAPER) ? name.getString() : item(letters().get(0)));
        }
        return came;
    }

    @Test
    void theDebugCommandSendsAnyTierAndShowsTheLists() {
        stage.job(darcy, "mechanic");
        stage.dice(0);
        stage.letters.writeNow(darcy, alex, "mod");
        assertTrue(present(0).isEmpty(), "no mods, nothing of theirs");
        stage.presentMods.add("create");
        stage.letters.writeNow(darcy, alex, "mod");
        assertEquals(net.minecraft.world.item.Items.PAPER, present(0).getItem());
        stage.letters.writeNow(darcy, alex, "event_raid");
        assertEquals("minecraft:golden_carrot", item(letters().get(0)));
        stage.letters.writeNow(darcy, alex, "special_2");
        List<String> shown = stage.letters.presentsOf(darcy, alex);
        assertEquals("special presents given 2 of 3", shown.get(0));
        assertEquals(7, shown.size(), "" + shown);
        assertTrue(shown.get(3).startsWith("mechanic/special_1: ") && shown.get(3).endsWith("33%"), shown.get(3));
    }

    @Test
    void aPresentThatCannotBeReadStaysInTheLetter() {
        CompoundTag saved = new CompoundTag();
        stage.letters.writeNow(darcy, alex, "common");
        stage.letterData.save(saved, null);
        CompoundTag letter = saved.getCompound("players").getList(alex.toString(), 10).getCompound(0);
        String whole = letter.getString("present");
        letter.putString("present", "{count: 1, id: \"goneaway:lamp\"}");
        stage.letters.attach(LetterData.factory().deserializer().apply(saved, null));
        org.mockito.Mockito.clearInvocations(stage.player);
        int id = letters().get(0).id();
        assertFalse(stage.letters.take(stage.player, id));
        assertFalse(letters().get(0).taken());
        verify(stage.player.getInventory(), never()).add(any(ItemStack.class));
        var said = org.mockito.ArgumentCaptor.forClass(Component.class);
        verify(stage.player).displayClientMessage(said.capture(), eq(false));
        assertEquals("hearthvalley.letters.unreadable", key(said.getValue()));
        stage.letters.read(alex, id);
        assertEquals(0, stage.letters.clearRead(alex, Stage.COLONY), "and isn't thrown away");
        // The mod is back.
        letter.putString("present", whole);
        stage.letters.attach(LetterData.factory().deserializer().apply(saved, null));
        assertTrue(stage.letters.take(stage.player, id));
    }

    @Test
    void withNoRoomInCreativeModeThePresentLiesAtTheFeet() {
        when(stage.player.hasInfiniteMaterials()).thenReturn(true);
        when(stage.player.getInventory().getFreeSlot()).thenReturn(-1);
        when(stage.player.getInventory().getSlotWithRemainingSpace(any())).thenReturn(-1);
        when(stage.player.getInventory().add(any(ItemStack.class))).thenReturn(true);
        var lying = org.mockito.Mockito.mock(net.minecraft.world.entity.item.ItemEntity.class);
        when(stage.player.drop(any(ItemStack.class), eq(false))).thenReturn(lying);
        stage.letters.writeNow(darcy, alex, "common");
        assertTrue(stage.letters.take(stage.player, letters().get(0).id()));
        verify(stage.player).drop(any(ItemStack.class), eq(false));
        verify(lying).setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
    }

    @Test
    void whatDoesNotFitOnAStartedStackInCreativeModeLiesAtTheFeetToo() {
        stage.letters.writeNow(darcy, alex, "event_raid");
        ItemStack present = stage.letters.present(letters().get(0));
        assertTrue(present.getCount() > 1, present.toString());
        var pockets = new net.minecraft.world.entity.player.Inventory(stage.player);
        java.util.stream.IntStream.range(0, 36).forEach(slot -> pockets.setItem(slot, new ItemStack(net.minecraft.world.item.Items.DIRT, 64)));
        pockets.setItem(5, present.copyWithCount(present.getMaxStackSize() - 1));
        when(stage.player.getInventory()).thenReturn(pockets);
        when(stage.player.hasInfiniteMaterials()).thenReturn(true);
        var lying = org.mockito.ArgumentCaptor.forClass(ItemStack.class);
        assertTrue(stage.letters.take(stage.player, letters().get(0).id()));
        verify(stage.player).drop(lying.capture(), eq(false));
        assertEquals(present.getMaxStackSize() - 1 + present.getCount(), pockets.getItem(5).getCount() + lying.getValue().getCount());
    }

    @Test
    void sendingAnEarlierSpecialPresentByHandDoesNotBringTheLaterOnesAgain() {
        stage.job(darcy, "mechanic");
        stage.letters.writeNow(darcy, alex, "special_3");
        stage.letters.writeNow(darcy, alex, "special_1");
        assertTrue(stage.letters.presentsOf(darcy, alex).get(0).startsWith("special presents given 3 of 3"),
                stage.letters.presentsOf(darcy, alex).get(0));
    }

    @Test
    void aModsThingComesInAThirdOfTheSpecialPresentsAndNeverWithoutTheMod() {
        stage.job(darcy, "mechanic");
        Dice.use(new java.util.Random(3));
        assertEquals(0, clocksOfTheMod());
        stage.presentMods.add("create");
        assertEquals(1 / 3.0, clocksOfTheMod(), 0.04);
    }

    /** What part of the mechanic's first special presents is the mod's cuckoo clock. */
    private double clocksOfTheMod() {
        int mods = 0;
        for (int i = 0; i < 2000; i++) {
            stage.letters.writeNow(darcy, alex, "special_1");
            mods += present(0).getOrDefault(DataComponents.ITEM_NAME, Component.empty()).getString().equals("create:cuckoo_clock") ? 1 : 0;
        }
        return mods / 2000.0;
    }
}
