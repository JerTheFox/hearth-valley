package me.bytefox.hearthvalley.scenarios;

import static me.bytefox.hearthvalley.advancements.Achievement.ALL_REQUESTS;
import static me.bytefox.hearthvalley.advancements.Achievement.ALL_SEASONS;
import static me.bytefox.hearthvalley.advancements.Achievement.BEST_FRIEND;
import static me.bytefox.hearthvalley.advancements.Achievement.BE_THERE;
import static me.bytefox.hearthvalley.advancements.Achievement.BIRTHDAY;
import static me.bytefox.hearthvalley.advancements.Achievement.BOUQUET;
import static me.bytefox.hearthvalley.advancements.Achievement.CARE;
import static me.bytefox.hearthvalley.advancements.Achievement.FAMILY;
import static me.bytefox.hearthvalley.advancements.Achievement.FIRST_FRIEND;
import static me.bytefox.hearthvalley.advancements.Achievement.FIRST_TALK;
import static me.bytefox.hearthvalley.advancements.Achievement.FRIEND_LETTER;
import static me.bytefox.hearthvalley.advancements.Achievement.LEARN_TASTE;
import static me.bytefox.hearthvalley.advancements.Achievement.LOVED_GIFT;
import static me.bytefox.hearthvalley.advancements.Achievement.MAKE_PEACE;
import static me.bytefox.hearthvalley.advancements.Achievement.ROOT;
import static me.bytefox.hearthvalley.advancements.Achievement.TAKE_REQUEST;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.permissions.IPermissions;
import me.bytefox.hearthvalley.advancements.Achievement;
import me.bytefox.hearthvalley.advancements.Achievements;
import me.bytefox.hearthvalley.api.event.ColonistCared;
import me.bytefox.hearthvalley.api.event.ColonistDied;
import me.bytefox.hearthvalley.api.event.MayorBookHandedOver;
import me.bytefox.hearthvalley.api.event.RequestDone;
import me.bytefox.hearthvalley.api.event.RequestHandedIn;
import me.bytefox.hearthvalley.book.HandoverData;
import me.bytefox.hearthvalley.calendar.CalendarData;
import me.bytefox.hearthvalley.calendar.HolidayBase;
import me.bytefox.hearthvalley.feed.FeedData;
import me.bytefox.hearthvalley.friendship.FriendshipData;
import me.bytefox.hearthvalley.gifts.GiftData;
import me.bytefox.hearthvalley.gifts.Taste;
import me.bytefox.hearthvalley.letters.LetterData;
import me.bytefox.hearthvalley.requests.Answer;
import me.bytefox.hearthvalley.requests.Difficulty;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.saveddata.SavedData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Who gets the mod's advancements and for what, by the game's own files and progress (HV-90). */
class AchievementScenariosTest {
    @TempDir
    private Path world;
    private Stage stage;
    private GameAdvancements game;
    private ServerPlayer alex;
    private ServerPlayer sam;
    private ICitizenData tom;
    private ICitizenData ann;

    @BeforeEach
    void setUp() throws Exception {
        colony("Tom Abbott", "Ann Abbott", "Kim Lee");
    }

    private void colony(String... names) throws Exception {
        if (stage != null) {
            stage.close();
        }
        stage = new Stage(names);
        game = new GameAdvancements(stage, world);
        alex = stage.player;
        sam = game.another("Sam");
        tom = stage.citizens.get(0);
        ann = stage.citizens.get(1);
    }

    @AfterEach
    void tearDown() {
        List<String> warnings = List.copyOf(stage.warnings);
        stage.close();
        assertEquals(List.of(), warnings);
    }

    /** The player has these and no others. */
    private void has(ServerPlayer player, Achievement... these) {
        assertEquals(List.of(these), game.of(player));
    }

    private String say(ICitizenData citizen, String option) {
        return stage.talk.answer(alex, citizen, option).occasion();
    }

    private void seen(int times) {
        for (int i = 0; i < times; i++) {
            stage.achievements.check(stage.colonies);
        }
    }

    private void handedIn(ServerPlayer player, String kind) {
        stage.events.post(new RequestHandedIn(tom, UUID.randomUUID(), kind, "easy", player.getUUID()));
    }

    // For what

    @Test
    void theBookIsForWhoeverWasHandedIt() {
        stage.events.post(new MayorBookHandedOver(tom, alex.getUUID()));
        has(alex, ROOT);
        has(sam);
        assertEquals(List.of("Alex root"), game.told);
    }

    @Test
    void theFirstTalkCountsOnce() {
        say(tom, "how");
        has(alex, FIRST_TALK);
        stage.passDays(1);
        say(tom, "how");
        say(ann, "how");
        assertEquals(List.of("Alex first_talk"), game.told, "told once");
        has(sam);
    }

    @Test
    void aFriendThenABestFriend() {
        stage.friendship.change(tom, alex.getUUID(), 19);
        has(alex);
        stage.friendship.change(tom, alex.getUUID(), 1);
        has(alex, FIRST_FRIEND);
        stage.friendship.change(tom, alex.getUUID(), 59);
        has(alex, FIRST_FRIEND);
        stage.friendship.change(tom, alex.getUUID(), 1);
        has(alex, FIRST_FRIEND, BEST_FRIEND);
        has(sam);
    }

    @Test
    void whoeverBecomesABestFriendAtOnceIsAFriendToo() {
        stage.friendship.change(tom, alex.getUUID(), 100);
        has(alex, FIRST_FRIEND, BEST_FRIEND);
    }

    @Test
    void aLetterHasAName() {
        stage.calendar.next(stage.colony);
        stage.letters.back(alex.getUUID(), Stage.COLONY, "Tom Abbott", new ItemStack(net.minecraft.world.item.Items.DIAMOND)
                .save(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY)).toString());
        has(alex);
        stage.letters.writeNow(tom, alex.getUUID(), "none");
        has(alex, FRIEND_LETTER);
        has(sam);
    }

    @Test
    void helpIsMoreThanWords() {
        stage.events.post(new ColonistCared(tom, alex.getUUID(), "sympathy"));
        has(alex);
        stage.events.post(new ColonistCared(tom, alex.getUUID(), "bandage"));
        has(alex, CARE);
        stage.events.post(new ColonistCared(tom, sam.getUUID(), ColonistCared.DEFEND));
        has(sam, CARE);
    }

    /** One thing to the colonist's taste. */
    private ItemStack thing(ICitizenData citizen, Taste taste) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(stage.gifts.set(citizen).of(taste).getFirst())));
    }

    @Test
    void whatTheyThinkOfAThingAndWhatTheyLove() {
        stage.gifts.gave(tom, alex.getUUID(), Map.of(thing(tom, Taste.LIKE), 1));
        has(alex, LEARN_TASTE);
        stage.gifts.gave(tom, alex.getUUID(), Map.of(thing(tom, Taste.LOVE), 1));
        has(alex, LEARN_TASTE, LOVED_GIFT);
        has(sam);
    }

    @Test
    void aBirthdayWish() {
        stage.bornToday();
        say(tom, "birthday");
        has(alex, BIRTHDAY);
        has(sam);
    }

    @Test
    void comfortForAMourner() {
        when(ann.getPartner()).thenReturn(tom);
        when(tom.getPartner()).thenReturn(ann);
        stage.events.post(new ColonistDied(tom));
        stage.citizens.remove(tom);
        assertEquals("comfort", say(ann, "comfort"));
        assertTrue(game.of(alex).contains(BE_THERE));
        has(sam);
    }

    @Test
    void requestsByWhatIsAsked() {
        var request = stage.requests.requests.ask(tom, stage.requests.errands.get("check_on"), Difficulty.EASY).orElseThrow();
        stage.requests.talk.answer(alex, request.id(), Answer.TAKE);
        has(alex, TAKE_REQUEST);
        stage.requests.requests.done(request);
        has(alex, TAKE_REQUEST, BE_THERE);
        stage.events.post(new RequestDone(tom, UUID.randomUUID(), "deliver", "easy", alex.getUUID()));
        has(alex, TAKE_REQUEST, BE_THERE);
        stage.events.post(new RequestDone(tom, UUID.randomUUID(), "reconcile", "hard", alex.getUUID()));
        has(alex, TAKE_REQUEST, BE_THERE, MAKE_PEACE);
        has(sam);
    }

    // What is counted

    @Test
    void allFiveKindsOfRequestsAcrossARestart() {
        List.of("practice", "hunt", "check_on", "hunt", "bring").forEach(kind -> handedIn(alex, kind));
        List.of("deliver", "reconcile").forEach(kind -> handedIn(sam, kind));
        assertEquals(List.of("check_on", "bring", "hunt"), game.toward(alex, ALL_REQUESTS));
        assertEquals(List.of("deliver", "reconcile"), game.toward(sam, ALL_REQUESTS), "each player's are their own");
        game.restart(alex);
        stage.achievements.welcome(alex);
        assertEquals(List.of("check_on", "bring", "hunt"), game.toward(alex, ALL_REQUESTS));
        handedIn(alex, "deliver");
        has(alex);
        handedIn(alex, "reconcile");
        has(alex, ALL_REQUESTS);
        assertEquals(List.of("Alex all_requests"), game.told);
        has(sam);
    }

    @Test
    void aHolidayOfEachSeasonInAnyOrderAndYears() {
        stage.calendar.set(stage.colony, 2, 11);
        HolidayBase.did(stage.calendar, stage.colony, "harvest", alex.getUUID());
        HolidayBase.did(stage.calendar, stage.colony, "harvest", alex.getUUID());
        stage.calendar.set(stage.colony, 3, 6);
        HolidayBase.did(stage.calendar, stage.colony, "gift_exchange", alex.getUUID());
        assertEquals(List.of("autumn", "winter"), game.toward(alex, ALL_SEASONS));
        game.restart(alex);
        for (int day = 0; day < 24; day++) {
            stage.calendar.next(stage.colony);
        }
        assertEquals(2, stage.calendar.date(Stage.COLONY).orElseThrow().year());
        stage.calendar.set(stage.colony, 1, 1);
        HolidayBase.did(stage.calendar, stage.colony, "fair", alex.getUUID());
        has(alex);
        stage.calendar.set(stage.colony, 0, 6);
        HolidayBase.did(stage.calendar, stage.colony, "flowers", alex.getUUID());
        has(alex, ALL_SEASONS);
        has(sam);
    }

    @Test
    void theBouquetIsADeedOfSpring() {
        stage.calendar.set(stage.colony, 0, 6);
        say(tom, "bouquet.for:2:stranger:Ann Abbott");
        assertFalse(game.of(alex).contains(BOUQUET));
        String bring = stage.talk.options(ann, alex.getUUID()).stream().filter(one -> one.startsWith("bouquet")).findFirst().orElseThrow();
        say(ann, bring);
        assertTrue(game.of(alex).contains(BOUQUET));
        assertEquals(List.of("spring"), game.toward(alex, ALL_SEASONS));
        assertEquals(List.of(), game.toward(sam, ALL_SEASONS));
    }

    // Cohesion

    /** Ten friends of the player's and each other's, and requests done: cohesion of 90. */
    private void family() throws Exception {
        colony("A", "B", "C", "D", "E", "F", "G", "H", "I", "J");
        for (ICitizenData one : stage.citizens) {
            stage.friendship.change(one, alex.getUUID(), 100);
            stage.citizens.stream().filter(other -> other.getId() > one.getId()).forEach(other -> stage.bonds.nudge(one, other, 60));
        }
        assertTrue(cohesion() < Achievements.FAMILY_FROM);
        seen(1);
        assertFalse(game.of(alex).contains(FAMILY));
        for (int i = 0; i < 5; i++) {
            var request = stage.requests.requests.ask(stage.citizens.get(i), stage.requests.errands.get("practice"), Difficulty.EASY).orElseThrow();
            stage.requests.talk.answer(alex, request.id(), Answer.TAKE);
            stage.requests.requests.done(request);
            stage.requests.talk.answer(alex, request.id(), Answer.SHOWN);
        }
        assertEquals(Achievements.FAMILY_FROM, cohesion());
    }

    private int cohesion() {
        return stage.cohesion.score(stage.colony).value();
    }

    @Test
    void aColonyLikeAFamilyIsItsOwnersAndOfficers() throws Exception {
        family();
        ServerPlayer kim = game.another("Kim");
        stage.member(sam.getUUID(), IPermissions.OFFICER_RANK_ID);
        stage.member(kim.getUUID(), IPermissions.FRIEND_RANK_ID);
        seen(2);
        assertTrue(game.of(alex).contains(FAMILY));
        has(sam, FAMILY);
        has(kim);
        assertEquals(2, game.told.stream().filter(one -> one.endsWith(" family")).count());
    }

    @Test
    void whoeverWasAwayGetsItOnLoginWhileItLasts() throws Exception {
        family();
        stage.member(sam.getUUID(), IPermissions.OFFICER_RANK_ID);
        stage.others.remove(sam);
        seen(1);
        has(sam);
        stage.others.add(sam);
        stage.achievements.welcome(sam);
        seen(1);
        has(sam, FAMILY);
    }

    @Test
    void whoeverComesBackAfterItFellGetsNothing() throws Exception {
        family();
        stage.member(sam.getUUID(), IPermissions.OFFICER_RANK_ID);
        stage.others.remove(sam);
        seen(1);
        stage.friendship.change(stage.citizens.getFirst(), alex.getUUID(), -200);
        assertTrue(cohesion() < Achievements.FAMILY_FROM);
        stage.others.add(sam);
        stage.achievements.welcome(sam);
        seen(1);
        has(sam);
    }

    // Before, and while away

    private static <T extends SavedData> T old(SavedData.Factory<T> factory, String name) throws Exception {
        try (var in = AchievementScenariosTest.class.getResourceAsStream("/world-0.5.0/" + name + ".snbt")) {
            return factory.deserializer().apply(TagParser.parseTag(new String(in.readAllBytes(), StandardCharsets.UTF_8)), RegistryAccess.EMPTY);
        }
    }

    private void world050() throws Exception {
        stage.handover.attach(old(HandoverData.factory(), "handover"));
        stage.friendship.attach(old(FriendshipData.factory(), "friendship"));
        stage.gifts.attach(old(GiftData.factory(), "gifts"));
        stage.letters.attach(old(LetterData.factory(), "letters"));
        stage.calendar.attach(old(CalendarData.factory(), "calendar"));
        stage.feed.attach(old(FeedData.factory(), "feed"));
    }

    private static final Achievement[] DONE_IN_050 = {ROOT, FIRST_TALK, FIRST_FRIEND, BEST_FRIEND, FRIEND_LETTER, LEARN_TASTE, BIRTHDAY};

    @Test
    void anOldWorldCountsWhatWasDoneInOneLine() throws Exception {
        world050();
        stage.chat.clear();
        stage.achievements.welcome(alex);
        has(alex, DONE_IN_050);
        assertEquals(List.of(), game.told, "the others in the game hear nothing");
        assertEquals(1, stage.chat.size());
        assertTrue(game.rules.getBoolean(GameRules.RULE_ANNOUNCE_ADVANCEMENTS), "the server's rule is as it was");
        say(tom, "how");
        stage.events.post(new ColonistCared(tom, alex.getUUID(), "bandage"));
        assertEquals(List.of("Alex care"), game.told, "new ones are told as ever");
        game.restart(alex);
        stage.chat.clear();
        stage.achievements.welcome(alex);
        seen(1);
        assertEquals(List.of(), stage.chat, "once");
        assertEquals(1, game.told.size());
    }

    /** What a data pack took away can't be given: the one that is new is shown like any other, not counted among old ones. */
    @Test
    void theOnesADataPackTookAwayAreNotMissing() throws Exception {
        world050();
        for (Achievement had : List.of(ROOT, FIRST_FRIEND, BEST_FRIEND)) {
            stage.achievements.set(alex, had, true);
        }
        game.restartWithout(alex, FIRST_TALK, LEARN_TASTE, BIRTHDAY);
        game.told.clear();
        stage.chat.clear();
        stage.achievements.welcome(alex);
        assertEquals(List.of(), stage.chat);
        seen(1);
        assertEquals(List.of("Alex friend_letter"), game.told);
        has(alex, ROOT, FIRST_FRIEND, BEST_FRIEND, FRIEND_LETTER);
    }

    @Test
    void anOldWorldGivesEachPlayerTheirOwn() throws Exception {
        world050();
        stage.achievements.welcome(sam);
        seen(1);
        has(sam);
    }

    /** One or two are no flood: the game tells of them as always, a moment after the login. */
    @Test
    void aLetterThatCameWhileAwayIsTold() {
        stage.calendar.next(stage.colony);
        stage.offline = true;
        stage.letters.writeNow(tom, alex.getUUID(), "none");
        has(alex);
        assertEquals(List.of(), game.told);
        stage.offline = false;
        stage.chat.clear();
        stage.achievements.welcome(alex);
        has(alex);
        seen(1);
        has(alex, FRIEND_LETTER);
        assertEquals(List.of("Alex friend_letter"), game.told);
        assertEquals(List.of(), stage.chat);
    }

    @Test
    void holidaysOfThePastByTheNameInTheChronicle() {
        stage.calendar.set(stage.colony, 0, 6);
        say(tom, "bouquet.for:2:stranger:Ann Abbott");
        say(ann, stage.talk.options(ann, alex.getUUID()).stream().filter(one -> one.startsWith("bouquet")).findFirst().orElseThrow());
        // As if all that was before there were advancements: nothing was written down.
        game.joins(alex);
        has(alex);
        stage.achievements.welcome(alex);
        stage.achievements.welcome(sam);
        seen(1);
        assertTrue(game.of(alex).contains(BOUQUET));
        assertEquals(List.of("spring"), game.toward(alex, ALL_SEASONS));
        has(sam);
        assertEquals(List.of(), game.toward(sam, ALL_SEASONS));
    }

    @Test
    void helpInTheFeedCountsForWhoeverItNames() {
        stage.feed.add(Stage.COLONY, "care", List.of(tom), List.of("Alex"));
        stage.achievements.welcome(alex);
        stage.achievements.welcome(sam);
        seen(1);
        has(alex, CARE);
        has(sam);
    }
}
