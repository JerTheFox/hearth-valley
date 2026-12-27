package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.afterlife.Graves;
import me.bytefox.hearthvalley.api.event.GiftGiven;
import me.bytefox.hearthvalley.api.event.GiftMissed;
import me.bytefox.hearthvalley.content.ContentLibrary;
import me.bytefox.hearthvalley.gifts.GiftService;
import me.bytefox.hearthvalley.gifts.GiftSet;
import me.bytefox.hearthvalley.gifts.GiftTastes;
import me.bytefox.hearthvalley.gifts.Taste;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A gift from the colonist's own set of tastes moves their friendship by its taste; two gifts a week count,
 * and the player learns what they think of it. Anything outside the set means nothing to them: a miss, given back,
 * remembered, and it uses up one of the week's gifts, so emptying a warehouse on someone guesses nothing.
 */
class GiftScenariosTest {
    private Stage stage;
    private ICitizenData darcy;
    private UUID alex;
    private final List<GiftGiven> given = new ArrayList<>();
    private final List<GiftMissed> missed = new ArrayList<>();

    /** The tastes table as the server has it now; a test can change it. */
    private GiftTastes table = GiftTastes.parse(ContentLibrary.bundled(GiftTastes.FILE));

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey");
        stage.tastes = () -> table;
        darcy = stage.citizens.get(0);
        alex = stage.player.getUUID();
        stage.personalities.setArchetype(darcy, "workhorse");
        stage.events.on(GiftGiven.class, given::add);
        stage.events.on(GiftMissed.class, missed::add);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    /** One of Darcy's set of this taste, the {@code n}-th. */
    private ItemStack one(Taste taste, int n) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(stage.gifts.set(darcy).of(taste).get(n))));
    }

    private Map<String, Integer> gives(ItemStack stack) {
        return stage.gifts.gave(darcy, alex, Map.of(stack, stack.getCount()));
    }

    private static String id(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private int rapport() {
        return stage.friendship.rapport(darcy, alex);
    }

    @Test
    void whatEachGiftIsWorth() {
        int before = 0;
        int week = 0;
        for (Taste taste : Taste.values()) {
            stage.passDays(7 * week++);
            before = rapport();
            gives(one(taste, 0));
            assertEquals(before + taste.warmth(), rapport(), taste.name());
        }
    }

    @Test
    void theAmountAndThePriceDontMatter() {
        ItemStack many = one(Taste.LIKE, 0);
        many.setCount(64);
        gives(many);
        assertEquals(4, rapport());
    }

    @Test
    void oneGiftADay() {
        gives(one(Taste.LIKE, 0));
        assertEquals(1, stage.gifts.nextGiftIn(darcy, alex));
        assertTrue(stage.talk.options(darcy, alex).contains("gift.tomorrow"), stage.talk.options(darcy, alex).toString());
        gives(one(Taste.LOVE, 0));
        assertEquals(4, rapport(), "a second one the same day");
        stage.passDays(1);
        assertTrue(stage.talk.options(darcy, alex).contains("gift"));
        gives(one(Taste.LOVE, 0));
        assertEquals(10, rapport());
    }

    @Test
    void theSameThingTwiceAWeekIsNoGift() {
        ItemStack loved = one(Taste.LOVE, 0);
        gives(loved);
        stage.passDays(1);
        assertEquals(GiftService.Hint.AGAIN, stage.hint(darcy, alex, id(loved)), "the window says so before it is given");
        assertFalse(me.bytefox.hearthvalley.gifts.GiftMenu.useful(GiftService.Hint.AGAIN));
        gives(loved);
        assertEquals(6, rapport());
        assertEquals(0, stage.gifts.nextGiftIn(darcy, alex), "it used up no try");
        assertEquals(GiftService.Hint.UNKNOWN, stage.hint(darcy, UUID.randomUUID(), id(loved)), "another player may give it");
        stage.passDays(6);
        assertEquals(GiftService.Hint.LOVE, stage.hint(darcy, alex, id(loved)));
        gives(loved);
        assertEquals(12, rapport(), "a week on");
    }

    @Test
    void whatWasGivenLatelyIsSavedWithTheWorld() {
        ItemStack loved = one(Taste.LOVE, 0);
        gives(loved);
        var access = net.minecraft.core.RegistryAccess.EMPTY;
        var saved = stage.giftData.save(new net.minecraft.nbt.CompoundTag(), access);
        stage.gifts.attach(me.bytefox.hearthvalley.gifts.GiftData.factory().deserializer().apply(saved, access));
        assertEquals(GiftService.Hint.AGAIN, stage.hint(darcy, alex, id(loved)));
    }

    @Test
    void somethingTheyDontMindIsAWeakPlus() {
        gives(one(Taste.NEUTRAL, 0));
        assertTrue(rapport() > 0, "a right guess, if a plain one");
        assertTrue(given.get(0).counted());
    }

    @Test
    void twoGiftsAWeekCount() {
        gives(one(Taste.NEUTRAL, 0));
        stage.passDays(1);
        gives(one(Taste.NEUTRAL, 1));
        stage.passDays(1);
        int two = rapport();
        gives(one(Taste.LOVE, 0));
        assertEquals(two, rapport(), "a third gift in a week counted");
        assertFalse(given.get(2).counted());
        stage.passDays(7);
        gives(one(Taste.LOVE, 0));
        assertTrue(rapport() > two, "a gift a week later didn't count");
    }

    @Test
    void somethingOutsideTheirSetIsAMissGivenBackAndUsesTheWeeksTry() {
        assertEquals(Map.of(), gives(new ItemStack(Items.COMMAND_BLOCK)), "not kept: the window gives it back");
        assertEquals(1, missed.size());
        assertTrue(given.isEmpty());
        assertEquals(0, rapport());
        assertTrue(stage.gifts.known(darcy, alex).isEmpty(), "a miss isn't in the album");
        stage.passDays(1);
        gives(new ItemStack(Items.STRUCTURE_VOID));
        assertTrue(stage.gifts.nextGiftIn(darcy, alex) > 0, "two misses: the week's two tries are used up");
        gives(one(Taste.LOVE, 0));
        assertEquals(0, rapport(), "a third try in a week warms nothing");
    }

    @Test
    void aMissIsRememberedAndTheWindowSaysSo() {
        assertEquals(GiftService.Hint.UNKNOWN, stage.hint(darcy, alex, "minecraft:command_block"));
        gives(new ItemStack(Items.COMMAND_BLOCK));
        assertEquals(GiftService.Hint.MISSED, stage.hint(darcy, alex, "minecraft:command_block"));
        assertEquals(GiftService.Hint.UNKNOWN, stage.hint(darcy, UUID.randomUUID(), "minecraft:command_block"), "another player's miss");
    }

    @Test
    void anOldMissDoesntCloseTheWayToANewTaste() {
        stage.job(darcy, "farmer");
        List<String> before = stage.gifts.set(darcy).all();
        stage.job(darcy, "blacksmith");
        String fresh = stage.gifts.set(darcy).of(Taste.LOVE).stream().filter(item -> !before.contains(item)).findFirst().orElseThrow();
        stage.job(darcy, "farmer");
        gives(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(fresh))));
        assertEquals(GiftService.Hint.MISSED, stage.hint(darcy, alex, fresh), "a farmer has no use for it");
        stage.job(darcy, "blacksmith");
        assertEquals(GiftService.Hint.UNKNOWN, stage.hint(darcy, alex, fresh), "it can be given, and nothing says it's loved now");
        assertTrue(stage.gifts.known(darcy, alex).isEmpty());
        stage.passDays(7);
        gives(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(fresh))));
        assertEquals(6, rapport());
        stage.passDays(7);
        assertEquals(GiftService.Hint.LOVE, stage.hint(darcy, alex, fresh), "learned with the gift");
        stage.job(darcy, "farmer");
        assertEquals(GiftService.Hint.MISSED, stage.hint(darcy, alex, fresh), "a farmer again");
    }

    @Test
    void anotherListOfOddLovesChangesNobodyLivingAndTellsNoSecrets() {
        List<ICitizenData> people = new java.util.ArrayList<>();
        for (int id = 100; id < 130; id++) {
            people.add(stage.newcomer(id, "Guest " + id));
        }
        people.forEach(someone -> when(someone.isChild()).thenReturn(true));
        Map<ICitizenData, String> odd = new java.util.HashMap<>();
        people.forEach(someone -> odd.put(someone, id(stage.gifts.oddLove(someone))));
        Map<ICitizenData, List<String>> sets = new java.util.HashMap<>();
        people.forEach(someone -> sets.put(someone, stage.gifts.set(someone).all()));
        String bundled = me.bytefox.hearthvalley.content.ContentLibrary.bundled(GiftTastes.FILE);
        GiftTastes other = GiftTastes.parse(bundled, List.of("{\"mod\": \"testmod\", \"oddLoves\": [\"minecraft:bone\", \"minecraft:bell\", \"minecraft:egg\"]}"));
        stage.tastes = () -> other;
        for (ICitizenData someone : people) {
            assertEquals(sets.get(someone), stage.gifts.set(someone).all());
            assertEquals(odd.get(someone), id(stage.gifts.oddLove(someone)));
            List<GiftService.Told> likes = stage.gifts.likes(someone);
            assertEquals(odd.get(someone), id(likes.get(likes.size() - 1).item()), "the secret comes last, as before");
            when(someone.isChild()).thenReturn(false);
            assertEquals(odd.get(someone), id(stage.gifts.oddLove(someone)), "grown up, the same");
            assertTrue(stage.gifts.set(someone).of(Taste.LOVE).contains(odd.get(someone)));
        }
    }

    @Test
    void theWindowSaysWhatThePlayerKnows() {
        ItemStack loved = one(Taste.LOVE, 0);
        assertEquals(GiftService.Hint.UNKNOWN, stage.hint(darcy, alex, id(loved)));
        gives(loved);
        stage.passDays(7);
        assertEquals(GiftService.Hint.LOVE, stage.hint(darcy, alex, id(loved)));
    }

    @Test
    void afterTwoGiftsInAWeekTheGiftButtonWaitsAndSaysHowLong() {
        assertTrue(stage.talk.options(darcy, alex).contains("gift"));
        gives(one(Taste.NEUTRAL, 0));
        stage.passDays(1);
        assertTrue(stage.talk.options(darcy, alex).contains("gift"), "one more counts this week");
        gives(one(Taste.NEUTRAL, 1));
        assertTrue(stage.talk.options(darcy, alex).contains("gift.wait:6"), stage.talk.options(darcy, alex).toString());
        stage.passDays(3);
        assertTrue(stage.talk.options(darcy, alex).contains("gift.wait:3"), stage.talk.options(darcy, alex).toString());
        stage.passDays(3);
        assertTrue(stage.talk.options(darcy, alex).contains("gift"), "a week on, a gift counts again");
    }

    @Test
    void whatIsInTheirSetTheyKeep() {
        ItemStack liked = one(Taste.LIKE, 0);
        Map<String, Integer> kept = stage.gifts.gave(darcy, alex, Map.of(liked, 1, new ItemStack(Items.COMMAND_BLOCK), 1));
        assertEquals(Map.of(id(liked), 1), kept, "the miss beside it goes back");
    }

    @Test
    void thePlayerLearnsWhatTheColonistThinksOfEachGift() {
        ItemStack loved = one(Taste.LOVE, 0);
        ItemStack disliked = one(Taste.DISLIKE, 0);
        gives(loved);
        gives(disliked);
        assertEquals(Map.of(id(loved), Taste.LOVE, id(disliked), Taste.DISLIKE), stage.gifts.known(darcy, alex));
        assertEquals(Map.of(), stage.gifts.known(darcy, UUID.randomUUID()), "another player knows nothing");
    }

    @Test
    void aSetOnceMadeStaysThoughTheTableChanges() {
        GiftSet before = stage.gifts.set(darcy);
        String edited = ContentLibrary.bundled(GiftTastes.FILE).replace("\"minecraft:golden_apple\", ", "");
        table = GiftTastes.parse(edited, List.of("{\"mod\": \"testmod\", \"everyone\": {\"love\": [\"minecraft:command_block\"]}}"));
        assertEquals(before, stage.gifts.set(darcy), "a new mod or an edited file doesn't reshuffle someone already living");
        assertTrue(stage.gifts.set(stage.citizens.get(1)).size() == 24, "a colonist seen first now gets a set from the new table");
    }

    @Test
    void aNewJobChangesOnlyTheJobsHalf() {
        stage.job(darcy, "miner");
        GiftSet miner = stage.gifts.set(darcy);
        stage.job(darcy, "farmer");
        GiftSet farmer = stage.gifts.set(darcy);
        java.util.Set<String> kept = new java.util.HashSet<>(miner.all());
        kept.retainAll(farmer.all());
        assertTrue(kept.size() >= 12 && kept.size() < 24, "their own half stays: " + kept.size());
        stage.job(darcy, "miner");
        assertEquals(miner.of(Taste.LOVE).size(), stage.gifts.set(darcy).of(Taste.LOVE).size());
    }

    @Test
    void grownUpTheyKeepWhatThePlayerKnewThatStillHolds() {
        org.mockito.Mockito.when(darcy.isChild()).thenReturn(true);
        GiftSet child = stage.gifts.set(darcy);
        child.all().forEach(item -> gives(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(item)))));
        org.mockito.Mockito.when(darcy.isChild()).thenReturn(false);
        GiftSet grown = stage.gifts.set(darcy);
        assertNotEquals(child, grown, "grown up, their character's tastes");
        long carried = grown.all().stream().filter(stage.gifts.known(darcy, alex)::containsKey).count();
        long shared = grown.all().stream().filter(child.all()::contains).count();
        assertEquals(shared, carried, "what they still like as a grown-up the player still knows");
        assertTrue(shared > 0, "something of the child stays: " + shared);
    }

    @Test
    void broughtBackTheyKeepWhatThePlayerLearnedAndGoneForGoodItIsForgotten() {
        ItemStack loved = one(Taste.LOVE, 0);
        gives(loved);
        stage.afterlife.died(darcy, stage.now());
        stage.citizens.remove(darcy);
        ICitizenData back = stage.newcomer(12, "Darcy Abbott");
        stage.sweep();
        assertEquals(Taste.LOVE, stage.gifts.known(back, alex).get(id(loved)));

        stage.afterlife.died(back, stage.now());
        stage.citizens.remove(back);
        stage.skipTime(Graves.KEEP_TICKS);
        stage.sweep();
        assertTrue(stage.gifts.known(back, alex).isEmpty());
    }

    /** Something Darcy's trade or character loves or likes that isn't in Darcy's own set. */
    private String fairGuess() {
        String job = darcy.getJob() == null ? "" : darcy.getJob().getJobRegistryEntry().getKey().getPath();
        List<String> set = stage.gifts.set(darcy).all();
        return BuiltInRegistries.ITEM.keySet().stream().map(ResourceLocation::toString)
                .filter(id -> table.fits(job, "workhorse", id) && !set.contains(id)).sorted().findFirst().orElseThrow();
    }

    private static ItemStack item(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)));
    }

    @Test
    void aFairGuessOutsideTheirSetWillDo() {
        stage.job(darcy, "farmer");
        List<String> news = new ArrayList<>();
        stage.events.on(me.bytefox.hearthvalley.api.event.TasteLearned.class, learned -> news.add(learned.toString()));
        String guess = fairGuess();
        assertEquals(Map.of(guess, 1), gives(item(guess)), "they keep it");
        assertEquals(1, rapport());
        assertTrue(missed.isEmpty());
        assertEquals(Taste.NEUTRAL, given.get(0).taste());
        assertEquals(1, stage.gifts.countedThisWeek(darcy, alex), "a gift of the week like any other");
        assertEquals(List.of(), news, "it isn't one of their tastes, so the book has no news");
        assertEquals(GiftService.Hint.AGAIN, stage.hint(darcy, alex, guess));
        stage.passDays(7);
        assertEquals(GiftService.Hint.NEUTRAL, stage.hint(darcy, alex, guess));
        assertEquals(GiftService.Hint.UNKNOWN, stage.hint(darcy, UUID.randomUUID(), guess), "another player hasn't tried");
        stage.job(darcy, "miner");
        if (!table.fits("miner", "workhorse", guess)) {
            assertEquals(GiftService.Hint.MISSED, stage.hint(darcy, alex, guess), "a miner has no use for it");
        }
    }

    @Test
    void anOldRefusalOfWhatFitsThemNowDoesntStandInTheWay() {
        stage.job(darcy, "farmer");
        String guess = fairGuess();
        GiftTastes now = table;
        // The lists of an earlier version knew nothing of it.
        table = GiftTastes.parse(ContentLibrary.bundled(GiftTastes.FILE).replace("\"" + guess + "\"", "\"minecraft:barrier\""));
        assertEquals(Map.of(), gives(item(guess)));
        assertEquals(GiftService.Hint.MISSED, stage.hint(darcy, alex, guess));
        table = now;
        stage.passDays(7);
        assertTrue(me.bytefox.hearthvalley.gifts.GiftMenu.useful(stage.hint(darcy, alex, guess)));
        gives(item(guess));
        assertEquals(1, rapport());
    }

    @Test
    void inTheirSetTheirOwnTasteDecidesWhateverTheTradeThinks() {
        stage.personalities.setArchetype(darcy, "idler");
        stage.job(darcy, "miner");
        assertTrue(table.fits("miner", "idler", "minecraft:iron_pickaxe"));
        assertEquals(java.util.Optional.of(Taste.HATE), stage.gifts.tasteNow(darcy, "minecraft:iron_pickaxe"), "a lazy miner");
        gives(new ItemStack(Items.IRON_PICKAXE));
        assertEquals(-4, rapport());
    }

    private void tellOrder(String job, String character) {
        stage.personalities.setArchetype(darcy, character);
        stage.job(darcy, job);
        List<GiftService.Told> told = stage.gifts.likes(darcy);
        List<String> ids = told.stream().map(one -> id(one.item())).toList();
        String who = job + "/" + character + ": " + ids;
        String odd = id(stage.gifts.oddLove(darcy));
        assertEquals(8, new java.util.HashSet<>(ids).size(), who);
        assertEquals(Taste.LIKE, told.get(0).taste(), who);
        assertFalse(ids.get(0).equals("minecraft:cake"), who);
        assertTrue(table.fits("", character, ids.get(0)), "first a like of their character: " + who);
        assertEquals(Taste.LOVE, told.get(1).taste(), who);
        assertTrue(table.fits(job, "", ids.get(1)), "then a love of their trade: " + who);
        assertEquals(Taste.LOVE, told.get(2).taste(), who);
        assertTrue(table.fits("", character, ids.get(2)), "then a love of their character: " + who);
        assertEquals(odd, ids.get(7), "the secret last: " + who);
        if (ids.contains("minecraft:cake")) {
            assertEquals(6, ids.indexOf("minecraft:cake"), who);
        }
    }

    @Test
    void whatTheyTellFirstSaysWhoTheyAre() {
        tellOrder("miner", "optimist");
        tellOrder("farmer", "grumbler");
        tellOrder("baker", "caring");
        tellOrder("healer", "thinker");
    }

    @Test
    void theyTellWhatTheyCantStandOnceInThreeDaysTheWorstFirst() {
        List<Taste> told = new ArrayList<>();
        for (int day = 1; day <= 19; day++) {
            stage.gifts.tellDislike(darcy, alex).ifPresent(one -> told.add(one.taste()));
            assertTrue(stage.gifts.tellDislike(darcy, alex).isEmpty(), "not twice a day");
            assertEquals((day + 2) / 3, told.size(), "on day " + day);
            stage.passDays(1);
        }
        assertEquals(List.of(Taste.HATE, Taste.HATE, Taste.DISLIKE, Taste.DISLIKE, Taste.DISLIKE, Taste.DISLIKE, Taste.DISLIKE), told);
        stage.passDays(3);
        assertTrue(stage.gifts.tellDislike(darcy, alex).isEmpty(), "that was all");
        assertTrue(stage.gifts.tellDislike(darcy, UUID.randomUUID()).isPresent(), "another player hears it for themselves");
    }

    @Test
    void theDaysBetweenOutliveARestartAndComeAlongWithTheColonist() {
        stage.gifts.tellDislike(darcy, alex);
        stage.passDays(1);
        var access = net.minecraft.core.RegistryAccess.EMPTY;
        var saved = stage.giftData.save(new net.minecraft.nbt.CompoundTag(), access);
        stage.gifts.attach(me.bytefox.hearthvalley.gifts.GiftData.factory().deserializer().apply(saved, access));
        assertEquals(2, stage.gifts.nextDislikeIn(darcy, alex));
        stage.afterlife.died(darcy, stage.now());
        stage.citizens.remove(darcy);
        ICitizenData back = stage.newcomer(12, "Darcy Abbott");
        stage.sweep();
        assertEquals(2, stage.gifts.nextDislikeIn(back, alex), "brought back, they remember");
        stage.afterlife.died(back, stage.now());
        stage.citizens.remove(back);
        stage.skipTime(Graves.KEEP_TICKS);
        stage.sweep();
        assertFalse(savedAgain().contains("12:" + alex), "gone for good, forgotten");
    }

    private String savedAgain() {
        return stage.giftData.save(new net.minecraft.nbt.CompoundTag(), net.minecraft.core.RegistryAccess.EMPTY).toString();
    }
}
