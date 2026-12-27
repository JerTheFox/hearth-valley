package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.api.event.ColonistDied;
import me.bytefox.hearthvalley.letters.LetterData;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Letters from close friends: only close friends write, a few a week at most; the day after a holiday they write of
 * it, a baker sends bread; a present is taken once; on the Gift Exchange a present comes with no name on it.
 */
class LetterScenariosTest {
    private Stage stage;
    private ICitizenData darcy;
    private UUID alex;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey");
        darcy = stage.citizens.get(0);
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

    private String item(LetterData.Letter letter) {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stage.letters.present(letter).getItem()).toString();
    }

    @Test
    void aCloseFriendWritesAndThePlayerIsTold() {
        stage.friendship.change(darcy, alex, 65);
        stage.dice(0);
        stage.calendar.next(stage.colony);
        assertEquals(1, letters().size());
        LetterData.Letter letter = letters().get(0);
        assertEquals("Darcy Abbott", letter.author());
        assertTrue(letter.key().startsWith("hearthvalley.line.letter."), letter.key());
        assertFalse(letter.read());
        verify(stage.player, atLeastOnce()).displayClientMessage(any(Component.class), eq(false));
    }

    @Test
    void aWomansLetterKeepsHerWordsWithTheWorld() {
        stage.personalities.setArchetype(darcy, "quiet");
        org.mockito.Mockito.when(darcy.isFemale()).thenReturn(true);
        // Which of the three letters comes is chance: by these dice all of them do.
        me.bytefox.hearthvalley.Dice.use(new java.util.Random(1));
        for (int i = 0; i < 6; i++) {
            stage.letters.writeNow(darcy, alex, "none");
        }
        String hers = "hearthvalley.line.letter.note.quiet.1.f";
        assertTrue(letters().stream().anyMatch(letter -> letter.key().equals(hers)), "her letters: " + letters());
        var saved = stage.letterData.save(new net.minecraft.nbt.CompoundTag(), null);
        stage.letters.attach(LetterData.factory().deserializer().apply(saved, null));
        assertTrue(letters().stream().anyMatch(letter -> letter.key().equals(hers)), "after a restart: " + letters());
    }

    @Test
    void withLettersSwitchedOffNobodyWrites() {
        stage.letters.on(() -> false);
        stage.friendship.change(darcy, alex, 90);
        stage.dice(0);
        stage.calendar.next(stage.colony);
        assertTrue(letters().isEmpty());
    }

    @Test
    void aGoodFriendWritesSeldom() {
        stage.friendship.change(darcy, alex, 45);
        stage.dice(0.05);
        stage.calendar.next(stage.colony);
        assertTrue(letters().isEmpty(), "a roll a close friend would write on");
        stage.dice(0);
        stage.calendar.next(stage.colony);
        assertEquals(1, letters().size());
    }

    @Test
    void aGoodFriendsRareLetterAlwaysBringsAPresent() {
        stage.job(darcy, "fisherman");
        stage.friendship.change(darcy, alex, 45);
        stage.dice(0.009);
        stage.calendar.next(stage.colony);
        LetterData.Letter letter = letters().get(0);
        assertEquals("minecraft:cooked_salmon", item(letter), "the fisherman's common present");
        assertTrue(letter.key().startsWith("hearthvalley.line.letter.gift."));
    }

    @Test
    void aBestFriendSendsTwiceAsMuch() {
        stage.job(darcy, "baker");
        stage.friendship.change(darcy, alex, 90);
        stage.dice(0);
        stage.calendar.next(stage.colony);
        assertEquals("minecraft:decorated_pot", item(letters().get(0)), "first the special present");
        assertEquals(1, stage.letters.present(letters().get(0)).getCount());
        stage.calendar.next(stage.colony);
        assertEquals(16, stage.letters.present(letters().get(0)).getCount(), "then eight cookies twice over");
        stage.job(darcy, "ranger");
        stage.letters.writeNow(darcy, alex, "common");
        assertEquals(16, stage.letters.present(letters().get(0)).getCount(), "sixteen arrows are enough as they are");
    }

    @Test
    void aFriendSendsTheirFirstPresentAndDoesNotWriteAgain() {
        stage.friendship.change(darcy, alex, 25);
        stage.dice(0);
        for (int day = 0; day < 10; day++) {
            stage.calendar.next(stage.colony);
        }
        assertEquals(1, letters().size());
    }

    @Test
    void twoLettersAWeekAtMost() {
        stage.friendship.change(darcy, alex, 90);
        stage.friendship.change(stage.citizens.get(1), alex, 90);
        stage.dice(0);
        for (int day = 0; day < 7; day++) {
            stage.calendar.next(stage.colony);
        }
        assertEquals(2, letters().size());
    }

    @Test
    void theDayAfterAHolidayTheyWriteOfIt() {
        stage.friendship.change(darcy, alex, 65);
        stage.dice(0);
        stage.calendar.set(stage.colony, 2, 11);
        stage.calendar.next(stage.colony);
        LetterData.Letter latest = letters().get(0);
        assertEquals("harvest", latest.holiday());
        assertTrue(latest.key().startsWith("hearthvalley.line.letter.holiday."));
    }

    @Test
    void theLetterAfterFoundingDayBringsFireworks() {
        stage.friendship.change(darcy, alex, 65);
        stage.dice(0);
        stage.letters.on(() -> false);
        stage.calendar.set(stage.colony, 3, 24);
        stage.calendar.next(stage.colony);
        stage.letters.on(() -> true);
        stage.calendar.next(stage.colony);
        LetterData.Letter letter = letters().stream().filter(l -> l.holiday().equals("founding")).findFirst().orElseThrow();
        assertEquals("minecraft:firework_rocket", item(letter));
    }

    @Test
    void notAfterTheNightOfRemembrance() {
        stage.friendship.change(darcy, alex, 65);
        stage.events.post(new ColonistDied(stage.citizens.get(1)));
        stage.dice(0);
        stage.calendar.set(stage.colony, 2, 22);
        stage.calendar.next(stage.colony);
        assertTrue(letters().stream().allMatch(letter -> letter.holiday().isEmpty()));
    }

    @Test
    void aBakerSendsCookiesAndTheyAreTakenOnce() {
        stage.job(darcy, "baker");
        stage.friendship.change(darcy, alex, 65);
        stage.dice(0);
        stage.calendar.next(stage.colony);
        LetterData.Letter letter = letters().get(0);
        assertEquals("minecraft:cookie", item(letter));
        assertEquals(8, stage.letters.present(letter).getCount());
        assertTrue(letter.key().startsWith("hearthvalley.line.letter.gift."));
        assertTrue(stage.letters.take(stage.player, letter.id()));
        assertFalse(stage.letters.take(stage.player, letter.id()), "once");
        assertTrue(letters().get(0).taken());
    }

    @Test
    void everyJobsPresentsHaveTheirTablesAndEveryItemIsOfTheGame() throws Exception {
        assertTrue(stage.calendarTable.presents().size() > 40, "every working job");
        for (String group : new java.util.TreeSet<>(stage.calendarTable.presents().values())) {
            for (String tier : List.of("common", "good", "special_1", "special_2", "special_3")) {
                String path = "/data/hearthvalley/loot_table/letters/" + group + "/" + tier + ".json";
                try (var in = Stage.class.getResourceAsStream(path)) {
                    assertTrue(in != null, path);
                    var pools = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8))
                            .getAsJsonObject().getAsJsonArray("pools");
                    for (var entry : pools.get(0).getAsJsonObject().getAsJsonArray("entries")) {
                        String name = entry.getAsJsonObject().get("name").getAsString();
                        assertTrue(net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(net.minecraft.resources.ResourceLocation.parse(name)),
                                path + ": " + name);
                    }
                }
            }
        }
    }

    @Test
    void aBestFriendsSpecialPresentComesOnceInTwoWeeks() {
        stage.job(darcy, "fisherman");
        stage.friendship.change(darcy, alex, 90);
        stage.dice(0);
        stage.calendar.next(stage.colony);
        assertEquals("minecraft:decorated_pot", item(letters().get(0)), "the special one");
        assertTrue(letters().get(0).key().startsWith("hearthvalley.line.letter.gift_special."), "words of its own: " + letters().get(0).key());
        for (int day = 0; day < 6; day++) {
            stage.calendar.next(stage.colony);
        }
        assertTrue(letters().stream().skip(0).limit(letters().size() - 1).allMatch(letter -> !letter.key().matches(".*gift_(special|rare).*")),
                "no second special within two weeks: " + letters().stream().map(this::item).toList());
    }

    @Test
    void theGiftExchangeBringsAPresentWithNoName() {
        stage.friendship.change(darcy, alex, 45);
        stage.dice(0);
        stage.calendar.set(stage.colony, 3, 6);
        assertEquals(1, letters().size());
        LetterData.Letter letter = letters().get(0);
        assertEquals("", letter.author());
        assertEquals("minecraft:peony", item(letter), "a florist's good present when the giver's trade has nothing");
        assertTrue(letter.key().startsWith("hearthvalley.line.letter.gift_exchange."));
    }

    @Test
    void tenUnreadLettersAndFriendsWaitForTheMayorToReadThem() {
        stage.friendship.change(darcy, alex, 90);
        for (int i = 0; i < 10; i++) {
            stage.letters.writeNow(darcy, alex, "common");
        }
        stage.dice(0);
        stage.calendar.next(stage.colony);
        assertEquals(10, letters().size(), "no eleventh while ten wait");
        stage.letters.read(alex, letters().get(0).id());
        for (int day = 0; day < 8; day++) {
            stage.calendar.next(stage.colony);
        }
        assertEquals(10, letters().size(), "read, but its present is still inside");
        stage.letters.take(stage.player, letters().get(0).id());
        // A week on, past the week's two, a letter comes again.
        for (int day = 0; day < 8; day++) {
            stage.calendar.next(stage.colony);
        }
        assertEquals(11, letters().size());
    }

    @Test
    void readAndEmptyLettersBeyondTenAreThrownAway() {
        stage.friendship.change(darcy, alex, 65);
        for (int i = 0; i < 14; i++) {
            stage.letters.writeNow(darcy, alex, "none");
        }
        letters().forEach(letter -> stage.letters.read(alex, letter.id()));
        assertEquals(10, letters().size());
    }

    @Test
    void theBookCarriesTheLettersAndTheCalendar() {
        stage.friendship.change(darcy, alex, 65);
        stage.letters.writeNow(darcy, alex, "common");
        stage.birthdays.learn(darcy, alex);
        var contents = stage.book.contents(stage.player);
        assertEquals(1, contents.letters().size());
        assertEquals(1, contents.calendars().size());
        assertEquals(0, contents.calendars().get(0).date().season());
        assertTrue(contents.album().stream().filter(known -> known.name().equals("Darcy Abbott")).findFirst().orElseThrow().birthday() != null);
        assertTrue(contents.album().stream().filter(known -> known.name().equals("Hunter Casey")).findFirst().orElseThrow().birthday() == null,
                "an unknown birthday stays hidden");
        // Darcy's birthday today: first on the calendar page, today.
        stage.birthdays.setToday(darcy);
        var date = stage.calendar.date(Stage.COLONY).orElseThrow();
        stage.calendar.set(stage.colony, date.season(), date.dayOfSeason());
        var page = stage.book.contents(stage.player).calendars().get(0);
        assertEquals(new me.bytefox.hearthvalley.book.MayorBook.Birthday(stage.calendar.date(Stage.COLONY).orElseThrow().dayOfYear(),
                darcy.getId()), page.birthdays().get(0));
    }

    @Test
    void onLoginThePlayerHearsOfUnreadLetters() {
        org.mockito.Mockito.clearInvocations(stage.player);
        stage.letters.welcome(stage.player);
        verify(stage.player, org.mockito.Mockito.never()).displayClientMessage(any(Component.class), eq(false));
        stage.friendship.change(darcy, alex, 65);
        stage.letters.writeNow(darcy, alex, "common");
        stage.letters.writeNow(darcy, alex, "common");
        org.mockito.Mockito.clearInvocations(stage.player);
        stage.letters.welcome(stage.player);
        var said = org.mockito.ArgumentCaptor.forClass(Component.class);
        verify(stage.player).displayClientMessage(said.capture(), eq(false));
        var line = (net.minecraft.network.chat.contents.TranslatableContents) said.getValue().getContents();
        assertEquals("hearthvalley.letters.waiting", line.getKey());
        assertEquals(2, line.getArgs()[0]);
    }

    @Test
    void lettersFromAColonyThePlayerLeftAreNotCountedOnLogin() {
        stage.friendship.change(darcy, alex, 65);
        stage.letters.writeNow(darcy, alex, "common");
        stage.rank(com.minecolonies.api.colony.permissions.IPermissions.NEUTRAL_RANK_ID);
        org.mockito.Mockito.clearInvocations(stage.player);
        stage.letters.welcome(stage.player);
        verify(stage.player, org.mockito.Mockito.never()).displayClientMessage(any(Component.class), eq(false));
    }

    @Test
    void readLettersWithNothingToTakeCanBeThrownAway() {
        stage.friendship.change(darcy, alex, 65);
        stage.letters.writeNow(darcy, alex, "common");
        stage.letters.writeNow(darcy, alex, "common");
        stage.letters.writeNow(darcy, alex, "common");
        List<LetterData.Letter> all = letters();
        stage.letters.read(alex, all.get(0).id());
        stage.letters.take(stage.player, all.get(0).id());
        stage.letters.read(alex, all.get(1).id());
        long done = letters().stream().filter(letter -> letter.read() && letter.taken()).count();
        assertTrue(done >= 1);
        assertEquals(done, stage.letters.clearRead(alex, Stage.COLONY), "read ones with nothing left in them go");
        assertEquals(3 - done, letters().size());
        assertTrue(letters().stream().noneMatch(letter -> letter.read() && letter.taken()), "a present still in a letter keeps it");
        assertTrue(letters().stream().anyMatch(letter -> !letter.read()), "unread ones stay");
    }

    @Test
    void aDeletedColonysLettersGo() {
        stage.friendship.change(darcy, alex, 65);
        stage.letters.writeNow(darcy, alex, "common");
        stage.letters.forget(Stage.COLONY);
        assertTrue(letters().isEmpty());
    }

    /** It is the player's own: it stays in the book until they take it, whatever becomes of the colony. */
    @Test
    void whatCameBackIsStillTheirsOnceTheColonyIsGone() {
        String diamond = new ItemStack(Items.DIAMOND).save(net.minecraft.core.RegistryAccess.fromRegistryOfRegistries(net.minecraft.core.registries.BuiltInRegistries.REGISTRY)).toString();
        assertTrue(stage.letters.back(alex, Stage.COLONY, "Darcy Abbott", diamond));
        stage.letters.forget(Stage.COLONY);
        LetterData.Letter letter = stage.letters.inBook(alex, java.util.Set.of()).getFirst();
        assertTrue(stage.letters.take(stage.player, letter.id()));
        assertEquals(java.util.List.of(), stage.letters.inBook(alex, java.util.Set.of()));
        assertTrue(stage.letters.back(alex, Stage.COLONY, "Darcy Abbott", diamond));
        assertEquals(1, stage.letters.inBook(alex, java.util.Set.of(Stage.COLONY)).stream().filter(one -> !one.taken()).count());
    }

    @Test
    void throwingAwayReadLettersDoesNotBringMoreThatWeek() {
        stage.friendship.change(darcy, alex, 90);
        stage.dice(0);
        java.util.Set<Integer> came = new java.util.HashSet<>();
        for (int day = 0; day < 7; day++) {
            stage.calendar.next(stage.colony);
            letters().forEach(letter -> {
                came.add(letter.id());
                stage.letters.read(alex, letter.id());
                stage.letters.take(stage.player, letter.id());
            });
            clearRead();
            assertTrue(letters().isEmpty(), "the box is cleared every day");
        }
        assertEquals(2, came.size(), "two letters a week, whatever the mayor does with them");
        stage.calendar.next(stage.colony);
        assertEquals(1, letters().size(), "a week on, they write again");
    }

    private void clearRead() {
        stage.letters.clearRead(alex, Stage.COLONY);
    }

    @Test
    void eachColonysBestFriendSendsTheirOwnSpecialPresent() {
        List<ICitizenData> people = new java.util.ArrayList<>();
        var other = stage.another(2, net.minecraft.world.level.Level.OVERWORLD, people, "Mia Kerr");
        stage.calendar.next(other);
        stage.job(darcy, "fisherman");
        stage.job(people.get(0), "fisherman");
        stage.friendship.change(darcy, alex, 90);
        stage.friendship.change(people.get(0), alex, 90);
        stage.dice(0);
        stage.calendar.next(stage.colony);
        stage.calendar.next(other);
        assertEquals(List.of("minecraft:decorated_pot", "minecraft:decorated_pot"), letters().stream().map(this::item).toList(),
                "one colony's special present doesn't take away the other's");
    }

    /** Nobody can read or empty them there: they are no reason for friends in another colony to be silent. */
    @Test
    void lettersOutOfReachDoNotKeepFriendsElsewhereFromWriting() {
        stage.friendship.change(darcy, alex, 90);
        for (int i = 0; i < 10; i++) {
            stage.letters.writeNow(darcy, alex, "common");
        }
        List<com.minecolonies.api.colony.ICitizenData> people = new java.util.ArrayList<>();
        var other = stage.another(2, net.minecraft.world.level.Level.OVERWORLD, people, "Mia Kerr");
        stage.friendship.change(people.get(0), alex, 30);
        stage.calendar.next(other);
        assertEquals(10, letters().size(), "ten wait, and the player can get at them");
        stage.rank(com.minecolonies.api.colony.permissions.IPermissions.NEUTRAL_RANK_ID);
        stage.calendar.next(other);
        assertEquals(11, letters().size());
        assertEquals("Mia Kerr", letters().get(0).author());
    }

    @Test
    void theBookIsSentOnlyTheNameOfAThingWithAGreatDealInIt() {
        ItemStack book = new ItemStack(net.minecraft.world.item.Items.PAPER, 3);
        book.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("Memoirs"));
        book.set(net.minecraft.core.component.DataComponents.LORE, new net.minecraft.world.item.component.ItemLore(
                java.util.stream.IntStream.range(0, 200).<Component>mapToObj(i -> Component.literal("page ".repeat(50) + i)).toList()));
        String whole = book.save(net.minecraft.core.RegistryAccess.EMPTY).toString();
        assertTrue(whole.length() > 32767);
        stage.calendar.next(stage.colony);
        assertTrue(stage.letters.back(alex, Stage.COLONY, "Darcy Abbott", whole));
        LetterData.Letter letter = letters().get(0);
        ItemStack shown = me.bytefox.hearthvalley.letters.LetterPresents.read(net.minecraft.core.RegistryAccess.EMPTY, stage.letters.brief(letter));
        assertTrue(stage.letters.brief(letter).length() < 1000);
        assertEquals("Memoirs", shown.getHoverName().getString());
        assertEquals(3, shown.getCount());
        assertTrue(ItemStack.matches(book, stage.letters.present(letter)), "what is taken is whole");
        assertTrue(stage.letters.back(alex, Stage.COLONY, "Darcy Abbott", whole.replace("minecraft:paper", "gone_mod:gem")));
        String unknown = stage.letters.brief(letters().get(0));
        assertTrue(!unknown.isEmpty() && unknown.length() < 1000, "not a letter with nothing in it");
    }
}
