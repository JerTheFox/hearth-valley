package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.gifts.GiftService;
import me.bytefox.hearthvalley.talk.TalkMenu;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Talking through the menu: answers from what is really so with the colonist, a little friendship a day. */
class TalkMenuScenariosTest {
    private Stage stage;
    private ICitizenData darcy;
    private UUID alex;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey", "Rylee Gray");
        darcy = stage.citizens.get(0);
        alex = stage.player.getUUID();
        stage.personalities.setArchetype(darcy, "grumbler");
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private String choose(String option) {
        return stage.talk.answer(stage.player, darcy, option).occasion();
    }

    @Test
    void openingTheMenuAndLeavingIsntATalk() {
        assertEquals("greet", stage.talk.open(stage.player, darcy).occasion());
        assertEquals("bye", choose("bye"));
        assertEquals(0, stage.friendship.rapport(darcy, alex));
        assertEquals(-1, stage.friendship.lastContact(darcy), "nor a visit");
        choose("how");
        choose("work");
        assertEquals(2, stage.friendship.rapport(darcy, alex), "one talk a day counts");
    }

    @Test
    void howTheyAreIsWhatIsReallySo() {
        assertEquals("how", choose("how"));
        when(darcy.getSaturation()).thenReturn(2.0);
        assertEquals("how.hungry", choose("how"));
        when(darcy.getCitizenDiseaseHandler().isSick()).thenReturn(true);
        assertEquals("how.sick", choose("how"), "illness comes before hunger");
    }

    @Test
    void aColonistInMourningNamesWhoTheyMourn() {
        when(darcy.getCitizenMournHandler().isMourning()).thenReturn(true);
        when(darcy.getCitizenMournHandler().getDeceasedCitizens()).thenReturn(java.util.Set.of("Ann Lowe"));
        TalkMenu.Answer answer = stage.talk.answer(stage.player, darcy, "how");
        assertEquals("how.mourning", answer.occasion());
        assertEquals(List.of("Ann Lowe"), List.of(answer.args()));
    }

    @Test
    void howWorkIsGoing() {
        assertEquals("work.none", choose("work"), "a jobless colonist");
        when(darcy.isChild()).thenReturn(true);
        assertEquals("work.child", choose("work"));
    }

    @Test
    void onceADayTheyTellSomethingTheyLikeAndThePlayerLearnsIt() {
        stage.job(darcy, "miner");
        stage.friendship.change(darcy, alex, 25);
        TalkMenu.Answer told = stage.talk.answer(stage.player, darcy, "likes");
        assertTrue(told.occasion().equals("likes.love") || told.occasion().equals("likes.like"), told.occasion());
        assertEquals(1, stage.gifts.known(darcy, alex).size(), "the player didn't learn it");
        assertEquals("likes.again", choose("likes"));
    }

    @Test
    void aStrangerTellsOneThingAFriendMoreACloseFriendAll() {
        stage.job(darcy, "miner");
        int all = stage.gifts.likes(darcy).size();
        assertTrue(all > 3, "a miner likes " + all + " things");
        choose("likes");
        assertEquals("likes.later", choose("likes"), "told to come back tomorrow, though tomorrow won't change a thing");
        stage.passDays(1);
        assertEquals("likes.later", choose("likes"), "a stranger told a second thing");
        assertEquals(1, stage.gifts.known(darcy, alex).size());
        stage.friendship.change(darcy, alex, 25 - stage.friendship.rapport(darcy, alex));
        stage.passDays(1);
        assertTrue(choose("likes").startsWith("likes.l"), "a friend tells a second thing");
        assertEquals(2, stage.gifts.known(darcy, alex).size());
        stage.friendship.change(darcy, alex, 65 - stage.friendship.rapport(darcy, alex));
        for (int day = 0; day < all + 2; day++) {
            stage.passDays(1);
            choose("likes");
        }
        assertTrue(stage.gifts.tellLike(darcy, alex).isEmpty(), "a close friend tells everything");
        stage.passDays(1);
        assertTrue(choose("likes").matches("likes\\.(hate|dislike|all)"), "everything they like is told");
    }

    /** Asked every day for so long; the days something disliked was told, counted from 1. */
    private List<Integer> dislikesTold(int days) {
        List<Integer> told = new java.util.ArrayList<>();
        for (int day = 1; day <= days; day++) {
            if (choose("likes").matches("likes\\.(hate|dislike)")) {
                told.add(day);
            }
            stage.passDays(1);
            stage.friendship.change(darcy, alex, 25 - stage.friendship.rapport(darcy, alex));
        }
        return told;
    }

    @Test
    void aFriendToldAllTheFriendshipAllowsTellsWhatTheyCantStand() {
        stage.job(darcy, "miner");
        stage.friendship.change(darcy, alex, 25);
        assertEquals("birthday.tell", stage.calendar.date(Stage.COLONY).isPresent() ? choose("likes") : "birthday.tell");
        assertTrue(choose("likes").startsWith("likes.l"));
        assertEquals("likes.again", choose("likes"), "one thing a day");
        stage.passDays(1);
        assertTrue(choose("likes").startsWith("likes.l"));
        assertEquals("likes.later", choose("likes"), "told a thing today already");
        stage.passDays(1);
        TalkMenu.Answer answer = stage.talk.answer(stage.player, darcy, "likes");
        assertEquals("likes.hate", answer.occasion());
        assertEquals(1, answer.args().length);
        assertTrue(stage.gifts.known(darcy, alex).containsValue(me.bytefox.hearthvalley.gifts.Taste.HATE), "learned, for the book and the gift window");
        assertEquals("likes.later", choose("likes"));
        stage.passDays(1);
        assertEquals("likes.later", choose("likes"), "three days between two such things");
        stage.passDays(2);
        assertEquals("likes.hate", choose("likes"));
        stage.passDays(3);
        assertEquals("likes.dislike", choose("likes"));
    }

    @Test
    void allSevenTakeNineteenDays() {
        stage.job(darcy, "miner");
        stage.friendship.change(darcy, alex, 25);
        stage.gifts.tellLike(darcy, alex);
        stage.gifts.tellLike(darcy, alex);
        assertEquals(List.of(1, 4, 7, 10, 13, 16, 19), dislikesTold(25));
        assertEquals(9, stage.gifts.known(darcy, alex).size());
    }

    @Test
    void aStrangerIsToldNothingOfTheSort() {
        for (int day = 0; day < 10; day++) {
            stage.friendship.change(darcy, alex, 15 - stage.friendship.rapport(darcy, alex));
            assertTrue(choose("likes").matches("likes\\.(love|like|later)"));
            stage.passDays(1);
        }
        assertEquals("likes.later", choose("likes"));
    }

    @Test
    void aCloseFriendWhoToldAllTheyLikeStillTellsWhatTheyCantStand() {
        stage.friendship.change(darcy, alex, 65);
        while (stage.gifts.tellLike(darcy, alex).isPresent()) {
            // Everything they like is known.
        }
        assertEquals("likes.hate", choose("likes"));
        assertEquals("likes.again", choose("likes"));
        stage.passDays(1);
        assertEquals("likes.all", choose("likes"));
    }

    @Test
    void whatTheyCantStandIsSaidInTheirOwnWords() {
        var voice = new me.bytefox.hearthvalley.voice.SetLineVoice(me.bytefox.hearthvalley.voice.LineBook.bundled(), stage.personalities,
                stage.friendship, new java.util.Random(1));
        var cake = net.minecraft.world.item.Items.CAKE.getDescription();
        for (String occasion : List.of("likes.dislike", "likes.hate")) {
            var words = (net.minecraft.network.chat.contents.TranslatableContents) TalkMenu.said(voice, darcy, alex,
                    new TalkMenu.Answer(occasion, cake)).getContents();
            assertTrue(words.getKey().startsWith("hearthvalley.line." + occasion + "."), words.getKey());
            assertEquals(List.of(cake), List.of(words.getArgs()));
        }
    }

    @Test
    void aFriendCanBeAskedAboutTheNeighbours() {
        stage.friendship.change(darcy, alex, 25);
        stage.bonds.nudge(darcy, stage.citizens.get(1), 15);
        assertEquals(List.of("how", "work", "likes", "gift", "news", "think", "praise.none", "bye"), stage.talk.options(darcy, alex));
    }

    @Test
    void threeQuestionsAboutNeighboursADayThenTheButtonWaitsTillTomorrow() {
        ICitizenData hunter = stage.citizens.get(1);
        stage.bonds.nudge(darcy, hunter, 15);
        stage.friendship.change(darcy, alex, 25);
        for (int i = 0; i < TalkMenu.THINK_PER_DAY; i++) {
            assertTrue(stage.talk.options(darcy, alex).contains("think"), "question " + (i + 1));
            assertTrue(!choose("think:" + hunter.getId()).isEmpty());
        }
        assertTrue(stage.talk.options(darcy, alex).contains(TalkMenu.THINK_WAIT), "greyed: " + stage.talk.options(darcy, alex));
        assertTrue(!stage.talk.options(darcy, alex).contains("think"));
        assertEquals("", choose("think:" + hunter.getId()), "a fourth today gets no answer");
        stage.passDays(1);
        assertTrue(stage.talk.options(darcy, alex).contains("think"), "a new day, new questions");
    }

    @Test
    void aForgedQuestionAboutANeighbourGetsNoAnswer() {
        ICitizenData hunter = stage.citizens.get(1);
        stage.bonds.nudge(darcy, hunter, 15);
        assertEquals("", choose("think:" + hunter.getId()), "not a friend yet: the menu doesn't offer it");
        stage.friendship.change(darcy, alex, 25);
        ICitizenData rylee = stage.citizens.get(2);
        assertEquals("", choose("think:" + rylee.getId()), "someone not on their list");
        assertTrue(!choose("think:" + hunter.getId()).isEmpty(), "someone on it");
    }

    @Test
    void aFriendWhoKnowsNobodyYetHasNobodyToAskAbout() {
        stage.friendship.change(darcy, alex, 25);
        assertEquals(List.of(), stage.talk.neighbours(darcy));
        assertEquals(List.of("how", "work", "likes", "gift", "news", "praise.none", "bye"), stage.talk.options(darcy, alex));
    }

    @Test
    void theNeighboursOnOfferAreThoseTheyKnow() {
        ICitizenData hunter = stage.citizens.get(1);
        ICitizenData rylee = stage.citizens.get(2);
        ICitizenData mia = stage.newcomer(11, "Mia Abbott");
        ICitizenData leo = stage.newcomer(12, "Leo Abbott");
        stage.newcomer(10, "Zoe Abbott");
        when(darcy.getSiblings()).thenReturn(List.of(11));
        when(leo.getParents()).thenReturn(new com.minecolonies.api.util.Tuple<>("Darcy Abbott", "Sam Abbott"));
        var shop = org.mockito.Mockito.mock(com.minecolonies.api.colony.buildings.IBuilding.class);
        when(darcy.getWorkBuilding()).thenReturn(shop);
        when(hunter.getWorkBuilding()).thenReturn(shop);
        stage.bonds.nudge(darcy, rylee, -50);
        stage.bonds.nudge(darcy, stage.newcomer(13, "Ada Abbott"), 3);
        assertEquals(List.of("think:" + leo.getId() + ":" + leo.getName(), "think:" + mia.getId() + ":" + mia.getName(),
                        "think:" + rylee.getId() + ":" + rylee.getName(), "think:" + hunter.getId() + ":" + hunter.getName()),
                stage.talk.neighbours(darcy), "family first, then the ones they feel strongly about, then a coworker; not a stranger or a passing acquaintance");
    }

    /** Darcy is the player's friend, and works with the neighbour: the menu offers to ask about them. */
    private void friendsWithCoworker(ICitizenData neighbour) {
        stage.friendship.change(darcy, alex, 25);
        var shop = org.mockito.Mockito.mock(com.minecolonies.api.colony.buildings.IBuilding.class);
        when(darcy.getWorkBuilding()).thenReturn(shop);
        when(neighbour.getWorkBuilding()).thenReturn(shop);
    }

    @Test
    void whatTheyThinkOfANeighbourIsHowTheyGetAlong() {
        ICitizenData hunter = stage.citizens.get(1);
        friendsWithCoworker(hunter);
        stage.dice(0.99);
        assertEquals("think.neutral", choose("think:" + hunter.getId()));
        stage.bonds.nudge(darcy, hunter, 45);
        TalkMenu.Answer answer = stage.talk.answer(stage.player, darcy, "think:" + hunter.getId());
        assertEquals("think.friends", answer.occasion());
        assertEquals(List.of("Hunter Casey"), List.of(answer.args()));
        stage.bonds.nudge(darcy, hunter, -100);
        assertEquals("think.odds", choose("think:" + hunter.getId()));
    }

    @Test
    void nowAndThenTheyLetSlipWhatTheNeighbourLikes() {
        ICitizenData hunter = stage.citizens.get(1);
        friendsWithCoworker(hunter);
        stage.job(hunter, "miner");
        stage.dice(0.0);
        TalkMenu.Answer answer = stage.talk.answer(stage.player, darcy, "think:" + hunter.getId());
        assertEquals("think.rumour", answer.occasion());
        assertEquals(1, stage.gifts.known(hunter, alex).size(), "the rumour isn't in the album");
        assertTrue(!choose("think:" + hunter.getId()).equals("think.rumour"), "a second rumour the same day");
    }

    @Test
    void theNewsIsWhatTheFeedHas() {
        assertEquals("news.none", choose("news"));
        ICitizenData hunter = stage.citizens.get(1);
        ICitizenData rylee = stage.citizens.get(2);
        stage.bonds.nudge(hunter, rylee, 45);
        TalkMenu.Answer answer = stage.talk.answer(stage.player, darcy, "news");
        assertEquals("news.bond.friends", answer.occasion());
        assertEquals(List.of("Hunter Casey", "Rylee Gray"), List.of(answer.args()));
    }

    @Test
    void inMourningTheNewsIsTheMourning() {
        TalkMenu grieving = new TalkMenu(stage.friendship, stage.gifts, stage.bonds, stage.feed, stage.personalities, stage::day,
                colony -> "grief", stage.research);
        assertEquals("news.mood.grief", grieving.answer(stage.player, darcy, "news").occasion(), "nothing else to tell");
    }

    @Test
    void joyIsToldByWhatItIsAbout() {
        TalkMenu glad = new TalkMenu(stage.friendship, stage.gifts, stage.bonds, stage.feed, stage.personalities, stage::day,
                colony -> stage.moods.leading(colony).words(), stage.research);
        stage.moods.raise(stage.colony, "birth", List.of("Little Tom"), java.util.Set.of());
        assertEquals("news.mood.joy.birth", glad.answer(stage.player, darcy, "news").occasion());
        assertEquals("bark.mood.joy.birth", stage.calendarBarks.occasion(darcy).orElseThrow());
    }

    @Test
    void theMayorIsntToldNewsAboutThemselves() {
        ICitizenData hunter = stage.citizens.get(1);
        stage.friendship.change(hunter, alex, 25);
        assertTrue(stage.feed.recent(Stage.COLONY, 1).stream().anyMatch(entry -> entry.names().contains("Alex")), "the village heard");
        assertEquals("news.none", choose("news"), "Alex knows they made friends with Hunter");
    }

    @Test
    void nobodyTellsNewsAboutThemselves() {
        ICitizenData hunter = stage.citizens.get(1);
        stage.bonds.nudge(darcy, hunter, 45);
        assertEquals("news.none", choose("news"), "Darcy's own friendship isn't news to tell");
    }

    @Test
    void villageNewsIsRememberedLonger() {
        ICitizenData hunter = stage.citizens.get(1);
        ICitizenData rylee = stage.citizens.get(2);
        stage.bonds.nudge(hunter, rylee, 45);
        stage.passDays(4);
        assertEquals("news.none", choose("news"));
        stage.research.set(stage.colony, me.bytefox.hearthvalley.research.Research.VILLAGE_NEWS, 1);
        assertEquals("news.bond.friends", choose("news"), "the research keeps news for five days");
    }

    @Test
    void oldNewsIsNoNews() {
        ICitizenData hunter = stage.citizens.get(1);
        ICitizenData rylee = stage.citizens.get(2);
        stage.bonds.nudge(hunter, rylee, 45);
        stage.passDays(5);
        assertEquals("news.none", choose("news"));
        stage.personalities.setArchetype(darcy, "gossip");
        assertEquals("news.bond.friends", choose("news"), "a gossip remembers a week back");
    }

    @Test
    void theirOddLoveComesLast() {
        stage.job(darcy, "miner");
        List<GiftService.Told> likes = stage.gifts.likes(darcy);
        net.minecraft.world.item.ItemStack odd = stage.gifts.oddLove(darcy);
        assertTrue(!odd.isEmpty(), "every colonist has an odd love");
        assertTrue(likes.get(likes.size() - 1).item().is(odd.getItem()), "told before the job's tastes: " + likes);
    }

    @Test
    void theMenuOffersTheBasicsAndGoodbye() {
        assertEquals(List.of("how", "work", "likes", "gift", "news", "praise.none", "bye"), stage.talk.options(darcy, alex));
        assertEquals("bye", choose("bye"));
        assertEquals("", choose("steal"), "an option the menu doesn't have");
    }

    @Test
    void heartsGrowWithFriendship() {
        assertEquals(0, stage.talk.halfHearts(darcy, alex));
        stage.friendship.change(darcy, alex, 25);
        assertEquals(2, stage.talk.halfHearts(darcy, alex));
        stage.friendship.change(darcy, alex, 100);
        assertEquals(10, stage.talk.halfHearts(darcy, alex));
    }

    /** The server restarts the same day: what was asked and told today still counts. */
    @Test
    void theDaysLimitsOutliveARestart() {
        ICitizenData hunter = stage.citizens.get(1);
        stage.friendship.change(darcy, alex, 25);
        stage.bonds.nudge(darcy, hunter, 45);
        var data = me.bytefox.hearthvalley.talk.TalkData.factory();
        var world = data.constructor().get();
        stage.talk.attach(world);
        for (int i = 0; i < TalkMenu.THINK_PER_DAY; i++) {
            choose("think:" + hunter.getId());
        }
        var saved = world.save(new net.minecraft.nbt.CompoundTag(), null);
        stage.talk.attach(data.constructor().get());
        assertTrue(stage.talk.options(darcy, alex).contains("think"), "another world, another day");
        stage.talk.attach(data.deserializer().apply(saved, null));
        assertEquals("", choose("think:" + hunter.getId()), "a fourth today");
        stage.afterlife.died(darcy, stage.now());
        stage.citizens.remove(darcy);
        darcy = stage.resurrected(9, "Darcy Abbott");
        assertTrue(!stage.talk.options(darcy, alex).contains("think"), "the same colonist under another number");
        stage.passDays(1);
        assertTrue(stage.talk.options(darcy, alex).contains("think"), "a new day, new questions");
    }
}
