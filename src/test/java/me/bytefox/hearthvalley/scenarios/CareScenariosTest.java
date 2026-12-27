package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.mojang.authlib.GameProfile;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.ColonistCared;
import me.bytefox.hearthvalley.api.event.ColonyDeleted;
import me.bytefox.hearthvalley.care.Care;
import me.bytefox.hearthvalley.care.CareData;
import me.bytefox.hearthvalley.care.CareTable;
import me.bytefox.hearthvalley.care.Help;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.content.ContentLibrary;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Looking after a mayor who came through trouble: back in the colony and calm, one friend near helps with what matters
 * most, poison, then wounds, then hunger; with nothing urgent, the nearest gives an effect by their job after a fight
 * with monsters. Not a friend, too far, asleep, sick, behind a wall, too soon or switched off: nothing.
 */
class CareScenariosTest {
    private static final CareTable TABLE = CareTable.parse(ContentLibrary.bundled(CareTable.FILE));
    private static final long SECOND = 20;
    private static final long MINUTE = 60 * SECOND;
    private static final long DAY = 24000;

    private Stage stage;
    private UUID alex;
    /** Who stands how far from the player, in blocks. */
    private final List<Care.Near> near = new ArrayList<>();
    /** What was done: "who:kind". */
    private final List<String> done = new ArrayList<>();
    private final List<Help> helps = new ArrayList<>();
    private final List<ColonistCared> cared = new ArrayList<>();
    private boolean on = true;
    /** Kinds of help and effects with nothing to do for now. */
    private final Set<String> useless = new HashSet<>();
    private Care care;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Tim Abbott", "Ann Abbott", "Rob Mills", "Kim Lee");
        alex = stage.player.getUUID();
        care = care();
        care.attach(new CareData());
        care.follow(stage.afterlife);
        stage.events.on(ColonistCared.class, cared::add);
        is(stage.player, 20, 20);
    }

    private Care care() {
        return new Care(() -> TABLE, stage.friendship, stage.feed, stage.speech, stage.events, () -> on, stage::now,
                (colony, player) -> List.copyOf(near), (player, helper, help) -> {
                    if (useless.contains(help.kind()) || help.effect() != null && useless.contains(help.effect().id())) {
                        return false;
                    }
                    done.add(helper.getName() + ":" + help.kind());
                    helps.add(help);
                    return true;
                });
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    /** The player has this much health of 20 and food of 20. */
    private static void is(ServerPlayer player, float health, int food) {
        when(player.getMaxHealth()).thenReturn(20f);
        when(player.getHealth()).thenReturn(health);
        when(player.getFoodData().getFoodLevel()).thenReturn(food);
    }

    private void poisoned(boolean poisoned) {
        when(stage.player.hasEffect(MobEffects.POISON)).thenReturn(poisoned);
    }

    /** The player came home badly hurt, and it has been calm for a while. */
    private void wounded() {
        is(stage.player, 6, 20);
        care.hurt(stage.player, Care.Blow.OTHER, 14);
        calm();
    }

    /** The player came out of a fight with monsters well enough. */
    private void fought() {
        is(stage.player, 14, 20);
        care.hurt(stage.player, Care.Blow.MONSTER, 6);
        calm();
    }

    private void calm() {
        stage.skipTime(TABLE.calmTicks());
    }

    private ICitizenData friend(int index, String job, double distance) {
        ICitizenData citizen = stage.citizens.get(index);
        stage.job(citizen, job);
        stage.friendship.change(citizen, alex, 30);
        near.add(new Care.Near(citizen, distance));
        return citizen;
    }

    // When a friend helps

    /** What they said of the help, once they have said what the new friendship means to them. */
    private List<String> helped() {
        return stage.spoken.stream().filter(line -> !line.startsWith("hearthvalley.line.milestone.")).toList();
    }

    /** What the first line of help is about: {@code care.heal}. */
    private String said() throws InterruptedException {
        assertTrue(stage.runUntil(() -> !helped().isEmpty(), java.time.Duration.ofSeconds(10)));
        String[] key = helped().get(0).split("\\.");
        return key[2] + "." + key[3];
    }

    @Test
    void aBandageHasWordsOfItsOwn() throws InterruptedException {
        friend(0, "miner", 3);
        wounded();
        care.check(stage.player);
        assertEquals(List.of("Tim Abbott:bandage"), done);
        assertEquals("care.bandage", said());
    }

    @Test
    void aCureHasWordsOfItsOwn() throws InterruptedException {
        friend(0, "healer", 3);
        poisoned(true);
        wounded();
        care.check(stage.player);
        assertEquals(List.of("Tim Abbott:cure"), done);
        assertEquals("care.cure", said());
    }

    @Test
    void anEffectAfterAFightHasWordsOfItsOwn() throws InterruptedException {
        friend(0, "miner", 3);
        is(stage.player, 20, 20);
        care.hurt(stage.player, Care.Blow.MONSTER, 6);
        calm();
        care.check(stage.player);
        assertEquals(List.of("Tim Abbott:boost"), done);
        assertEquals("care.boost", said());
    }

    @Test
    void aFriendNearbyHelpsAndTheVillageHears() throws InterruptedException {
        friend(0, "healer", 3);
        wounded();
        care.check(stage.player);
        assertTrue(stage.runUntil(() -> stage.chat.stream().anyMatch(line -> line.startsWith("<Tim Abbott> ")),
                java.time.Duration.ofSeconds(10)), "says something as they help: " + stage.chat);
        assertEquals(List.of("Tim Abbott:heal"), done);
        assertEquals(List.of("heal"), cared.stream().map(ColonistCared::kind).toList());
        assertTrue(stage.feed.recent(Stage.COLONY, 1).stream().anyMatch(entry -> entry.kind().equals("care")
                && entry.names().equals(List.of("Tim Abbott", "Alex"))), "the village hears of it");
    }

    @Test
    void everyKindOfHelpComesWithWords() throws InterruptedException {
        int said = 0;
        for (String kind : List.of("bandage", "cure", "boost")) {
            near.clear();
            done.clear();
            friend(0, kind.equals("cure") ? "druid" : "miner", 3);
            poisoned(kind.equals("cure"));
            if (kind.equals("boost")) {
                fought();
            } else {
                wounded();
            }
            care.check(stage.player);
            assertEquals(List.of("Tim Abbott:" + kind), done);
            int before = said;
            assertTrue(stage.runUntil(() -> helped().size() > before, java.time.Duration.ofSeconds(10)), kind + " in silence");
            said = helped().size();
            stage.skipTime(3 * DAY);
        }
        assertTrue(helped().stream().allMatch(line -> line.startsWith("hearthvalley.line.care.")), stage.spoken.toString());
    }

    @Test
    void aWoundIsRememberedForThreeMinutes() {
        wounded();
        is(stage.player, 17, 20);
        stage.skipTime(3 * MINUTE - TABLE.calmTicks() - 1);
        friend(0, "miner", 3);
        care.check(stage.player);
        assertEquals(List.of("Tim Abbott:bandage"), done, "on the way home a fed player had healed a lot");
    }

    @Test
    void thenItIsForgotten() {
        wounded();
        is(stage.player, 17, 20);
        stage.skipTime(3 * MINUTE - TABLE.calmTicks());
        friend(0, "miner", 3);
        care.check(stage.player);
        assertTrue(cared.isEmpty());
    }

    @Test
    void onceWellAgainNobodyBandages() {
        friend(0, "miner", 3);
        wounded();
        is(stage.player, 20, 20);
        care.check(stage.player);
        assertTrue(cared.isEmpty());
    }

    @Test
    void halfTheirHealthIsNoTrouble() {
        friend(0, "healer", 3);
        is(stage.player, 10, 5);
        care.hurt(stage.player, Care.Blow.OTHER, 10);
        calm();
        care.check(stage.player);
        assertTrue(cared.isEmpty(), "nor is hunger alone");
    }

    @Test
    void notInTheMiddleOfAFight() {
        friend(0, "healer", 3);
        wounded();
        care.hurt(stage.player, Care.Blow.MONSTER, 1);
        care.check(stage.player);
        assertTrue(done.isEmpty(), "just hit");
        calm();
        care.check(stage.player);
        assertEquals(List.of("Tim Abbott:heal"), done, "the fight is over");
    }

    @Test
    void poisonAndHungerDontPutHelpOff() {
        friend(0, "druid", 3);
        wounded();
        poisoned(true);
        care.hurt(stage.player, Care.Blow.LINGERING, 1);
        care.check(stage.player);
        assertEquals(List.of("Tim Abbott:cure"), done, "while the poison is still at work");
    }

    @Test
    void norDoTheyMakeAFight() {
        friend(0, "miner", 3);
        fought();
        is(stage.player, 20, 20);
        for (int i = 0; i < 180; i++) {
            care.hurt(stage.player, Care.Blow.LINGERING, 1);
            stage.skipTime(SECOND);
        }
        care.check(stage.player);
        assertTrue(cared.isEmpty(), "three minutes after the last blow the fight is forgotten");
    }

    @Test
    void duringARaidNobodyHelpsAndTheTimeStandsStill() {
        friend(0, "miner", 3);
        wounded();
        when(stage.colony.getRaiderManager().isRaided()).thenReturn(true);
        for (int i = 0; i < 600; i++) {
            care.check(stage.player);
            is(stage.player, 15, 20);
            stage.skipTime(SECOND);
        }
        assertTrue(cared.isEmpty());
        when(stage.colony.getRaiderManager().isRaided()).thenReturn(false);
        stage.skipTime(3 * MINUTE - 2 * SECOND);
        care.check(stage.player);
        assertEquals(List.of("Tim Abbott:bandage"), done, "three minutes from the end of the raid");
    }

    @Test
    void aPlayerWhoDiedIsNotHelped() {
        friend(0, "miner", 3);
        wounded();
        when(stage.player.isDeadOrDying()).thenReturn(true);
        care.check(stage.player);
        when(stage.player.isDeadOrDying()).thenReturn(false);
        is(stage.player, 19, 20);
        care.check(stage.player);
        assertTrue(cared.isEmpty(), "the trouble died with them");
    }

    // Who helps

    @Test
    void onlyAFriendHelps() {
        ICitizenData tim = friend(0, "healer", 3);
        stage.friendship.change(tim, alex, -20);
        wounded();
        care.check(stage.player);
        assertTrue(cared.isEmpty());
    }

    @Test
    void notOutsideTheColony() {
        friend(0, "healer", 3);
        wounded();
        stage.playerAway(true);
        care.check(stage.player);
        assertTrue(cared.isEmpty());
        stage.playerAway(false);
        care.check(stage.player);
        assertEquals(1, done.size(), "the wound came home with them");
    }

    @Test
    void notFromFarAwayAsleepSickNorThroughAWall() {
        friend(0, "healer", TABLE.radius() + 0.1);
        when(friend(1, "cook", 2).isAsleep()).thenReturn(true);
        when(friend(2, "miner", 2).getCitizenDiseaseHandler().isSick()).thenReturn(true);
        ICitizenData kim = friend(3, "baker", 2);
        near.set(3, new Care.Near(kim, 2, () -> false));
        wounded();
        care.check(stage.player);
        assertTrue(cared.isEmpty(), cared.toString());
    }

    @Test
    void theBestAtItComesThoughOthersAreNearer() {
        friend(0, "builder", 1);
        friend(1, "alchemist", 5);
        friend(2, "healer", TABLE.radius());
        wounded();
        care.check(stage.player);
        assertEquals(List.of("Rob Mills:heal"), done);
        assertEquals(4, helps.get(0).hearts());
    }

    @Test
    void ofEqualsTheCloserFriendThenTheNearer() {
        friend(0, "builder", 1);
        ICitizenData ann = friend(1, "miner", 6);
        friend(2, "miner", 5);
        stage.friendship.change(ann, alex, 10);
        wounded();
        care.check(stage.player);
        stage.friendship.change(ann, alex, -10);
        stage.skipTime(TABLE.playerWait());
        wounded();
        care.check(stage.player);
        assertEquals(List.of("Ann Abbott:bandage", "Tim Abbott:bandage"), done);
    }

    // With what

    @Test
    void poisonComesFirstThenWoundsThenHungerThenAnEffect() {
        friend(0, "knight", 1);
        friend(1, "cook", 2);
        friend(2, "alchemist", 3);
        friend(3, "druid", 7);
        care.hurt(stage.player, Care.Blow.MONSTER, 14);
        calm();
        is(stage.player, 6, 4);
        poisoned(true);
        List<String> order = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            care.check(stage.player);
            order.add(done.get(done.size() - 1));
            stage.skipTime(3 * DAY);
            care.hurt(stage.player, Care.Blow.MONSTER, 6);
            calm();
            if (i == 0) {
                poisoned(false);
            } else {
                is(stage.player, 20, i == 1 ? 4 : 20);
            }
        }
        assertEquals("alchemist", stage.citizens.get(2).getJob().getJobRegistryEntry().getKey().getPath());
        assertEquals(List.of("Rob Mills:cure", "Rob Mills:potion", "Ann Abbott:food", "Tim Abbott:boost"), order);
    }

    @Test
    void aHealerCuresEverythingAndHealsAtOnce() {
        friend(0, "druid", 1);
        friend(1, "healer", 7);
        wounded();
        poisoned(true);
        care.check(stage.player);
        assertEquals(List.of("Ann Abbott:cure"), done);
        assertTrue(helps.get(0).everything());
        assertEquals(4, helps.get(0).hearts());
    }

    @Test
    void withNobodyToCureThePoisonAFriendBandages() {
        friend(0, "miner", 3);
        wounded();
        poisoned(true);
        care.check(stage.player);
        assertEquals(List.of("Tim Abbott:bandage"), done);
    }

    @ParameterizedTest
    @CsvSource({"healer,heal,4", "alchemist,potion,2", "cook,bandage,1", "blacksmith,bandage,1", "florist,bandage,1", "student,bandage,1",
            ",bandage,1"})
    void anyGrownUpDressesAWound(String job, String kind, int hearts) {
        friend(0, job, 3);
        wounded();
        care.check(stage.player);
        assertEquals(List.of("Tim Abbott:" + kind), done);
        assertEquals(hearts, helps.get(0).hearts());
    }

    @Test
    void aChildHasOnlyWords() {
        when(friend(0, null, 3).isChild()).thenReturn(true);
        wounded();
        care.check(stage.player);
        assertTrue(done.isEmpty());
        assertEquals("sympathy", cared.get(0).kind());
    }

    // An effect after a fight

    @Test
    void afterAFightTheNearestWhoHasSomethingGivesIt() {
        friend(0, "stonemason", 1);
        friend(1, "miner", 3);
        friend(2, "knight", 4);
        fought();
        care.check(stage.player);
        assertEquals(List.of("Ann Abbott:boost"), done);
        assertEquals(new CareTable.Effect("minecraft:haste", 1), helps.get(0).effect());
        assertEquals(5, helps.get(0).minutes());
    }

    @Test
    void forAnEffectThePlayerHasToComeUpToThem() {
        friend(0, "miner", TABLE.effectRadius() + 0.1);
        fought();
        care.check(stage.player);
        assertTrue(done.isEmpty());
        near.set(0, new Care.Near(stage.citizens.get(0), TABLE.effectRadius()));
        care.check(stage.player);
        assertEquals(List.of("Tim Abbott:boost"), done, "the kind words before it cost nothing");
    }

    @Test
    void ifItWouldDoNoGoodTheNextFriendGivesTheirs() {
        friend(0, "miner", 1);
        friend(1, "knight", 3);
        useless.add("minecraft:haste");
        fought();
        care.check(stage.player);
        assertEquals(List.of("Ann Abbott:boost"), done);
        stage.skipTime(TABLE.playerWait());
        useless.clear();
        fought();
        care.check(stage.player);
        assertEquals("Tim Abbott:boost", done.get(1), "it wasn't the miner's turn spent");
    }

    @Test
    void aFallADuelOrAScratchGivesNone() {
        friend(0, "miner", 3);
        is(stage.player, 12, 20);
        care.hurt(stage.player, Care.Blow.OTHER, 8);
        care.hurt(stage.player, Care.Blow.MONSTER, 5.9f);
        calm();
        care.check(stage.player);
        assertTrue(cared.isEmpty(), cared.toString());
    }

    @Test
    void norWhileTheyAreBadlyHurtOrPoisoned() {
        friend(0, "miner", 3);
        useless.add("bandage");
        fought();
        is(stage.player, 9, 20);
        care.check(stage.player);
        is(stage.player, 14, 20);
        poisoned(true);
        care.check(stage.player);
        assertTrue(done.isEmpty());
    }

    @Test
    void aHungryPlayerIsFedByWhoeverCanAndElseGetsTheEffect() {
        friend(0, "miner", 1);
        friend(1, "farmer", 7);
        fought();
        is(stage.player, 20, TABLE.foodLevel());
        care.check(stage.player);
        assertEquals(List.of("Ann Abbott:food"), done);
        stage.skipTime(TABLE.playerWait());
        fought();
        is(stage.player, 20, TABLE.foodLevel());
        care.check(stage.player);
        assertEquals("Tim Abbott:boost", done.get(1), "the farmer rests, hunger is no hindrance");
    }

    @Test
    void aSmithMendsArmourAndWithNothingToMendGivesStrength() {
        friend(0, "blacksmith", 3);
        fought();
        care.check(stage.player);
        useless.add("repair");
        stage.skipTime(3 * DAY);
        fought();
        care.check(stage.player);
        assertEquals(List.of("Tim Abbott:repair", "Tim Abbott:boost"), done);
        assertEquals("minecraft:strength", helps.get(1).effect().id());
    }

    // The waits

    @Test
    void thePlayerIsLookedAfterOnceInAWhile() {
        friend(0, "healer", 3);
        friend(1, "cook", 4);
        wounded();
        care.check(stage.player);
        care.check(stage.player);
        assertEquals(List.of("Tim Abbott:heal"), done, "once");
        stage.skipTime(TABLE.playerWait());
        care.check(stage.player);
        assertEquals(List.of("Tim Abbott:heal", "Ann Abbott:bandage"), done, "later, whoever hasn't helped lately");
    }

    @Test
    void aColonistHelpsOnceInTwoDaysWhateverTheJob() {
        friend(0, "alchemist", 3);
        wounded();
        care.check(stage.player);
        stage.skipTime(2 * DAY - 1);
        care.check(stage.player);
        assertEquals(1, done.size());
        stage.skipTime(1);
        care.check(stage.player);
        assertEquals(2, done.size());
    }

    @Test
    void helpClosesTheTrouble() {
        friend(0, "miner", 3);
        friend(1, "knight", 3);
        fought();
        care.check(stage.player);
        // A raid keeps what is remembered, but not what has been helped with.
        when(stage.colony.getRaiderManager().isRaided()).thenReturn(true);
        for (int i = 0; i < 16; i++) {
            care.check(stage.player);
            stage.skipTime(MINUTE);
        }
        when(stage.colony.getRaiderManager().isRaided()).thenReturn(false);
        care.check(stage.player);
        assertEquals(1, done.size(), "the old fight doesn't count twice");
    }

    @Test
    void twoMayorsAreBothHelpedByTheSameFriend() {
        ServerPlayer kate = mock(ServerPlayer.class, org.mockito.Mockito.RETURNS_DEEP_STUBS);
        UUID id = UUID.randomUUID();
        when(kate.getUUID()).thenReturn(id);
        when(kate.getGameProfile()).thenReturn(new GameProfile(id, "Kate"));
        when(kate.level()).thenReturn(stage.level());
        when(kate.serverLevel()).thenReturn(stage.level());
        when(kate.blockPosition()).thenReturn(net.minecraft.core.BlockPos.ZERO);
        stage.friendship.change(friend(0, "healer", 3), id, 30);
        wounded();
        is(kate, 6, 20);
        care.check(stage.player);
        care.check(kate);
        assertEquals(List.of(alex, id), cared.stream().map(ColonistCared::player).toList());
        assertEquals(2, done.size());
    }

    @Test
    void kindWordsDontTakeThePlaceOfHelp() {
        friend(0, "stonemason", 1);
        fought();
        care.check(stage.player);
        assertEquals("sympathy", cared.get(0).kind());
        friend(1, "knight", 3);
        care.check(stage.player);
        assertEquals(List.of("Ann Abbott:boost"), done, "the knight came a moment later");
    }

    @Test
    void kindWordsComeOnceInAWhileToo() {
        friend(0, "stonemason", 1);
        friend(1, "sawmill", 2);
        friend(2, "teacher", 3);
        fought();
        care.check(stage.player);
        care.check(stage.player);
        assertEquals(1, cared.size(), "not one after another");
        stage.skipTime(TABLE.playerWait());
        fought();
        care.check(stage.player);
        assertEquals(List.of("Tim Abbott", "Ann Abbott"), cared.stream().map(c -> c.citizen().getName()).toList(), "each once in two days");
    }

    @Test
    void afterHelpNobodyAddsKindWords() {
        friend(0, "healer", 3);
        when(friend(1, null, 1).isChild()).thenReturn(true);
        wounded();
        care.check(stage.player);
        care.check(stage.player);
        assertEquals(List.of("heal"), cared.stream().map(ColonistCared::kind).toList());
    }

    // The world

    /** The server saves, stops and starts again with this care. */
    private void restart(CareData[] file) {
        CompoundTag saved = file[0].save(new CompoundTag(), RegistryAccess.EMPTY);
        care.clear();
        file[0] = CareData.factory().deserializer().apply(saved, RegistryAccess.EMPTY);
        care = care();
        care.attach(file[0]);
    }

    @Test
    void aMonthOfFightsWithARestartEveryMinuteGivesNoMoreThanTheWaitsAllow() {
        for (int i = 0; i < 4; i++) {
            friend(i, "miner", 1);
        }
        CareData[] file = {new CareData()};
        care.attach(file[0]);
        long end = stage.now() + 30 * DAY;
        while (stage.now() < end) {
            is(stage.player, 14, 20);
            care.hurt(stage.player, Care.Blow.MONSTER, 6);
            calm();
            care.check(stage.player);
            restart(file);
            stage.skipTime(MINUTE - TABLE.calmTicks());
        }
        assertTrue(done.size() > 30 && done.size() <= 40, done.size() + " times, once in fifteen minutes at most");
    }

    @Test
    void anOldWorldWithoutTheFileHasNoWaits() {
        friend(0, "miner", 1);
        care.attach(CareData.factory().constructor().get());
        fought();
        care.check(stage.player);
        assertEquals(1, done.size());
    }

    @Test
    void theRestComesBackWithTheColonistAndGoesWithTheColony() {
        CareData data = new CareData();
        care.attach(data);
        ICitizenData tim = friend(0, "miner", 1);
        fought();
        care.check(stage.player);
        stage.events.post(new CitizenCameBack(Citizens.key(tim), Citizens.key(stage.citizens.get(1)), stage.citizens.get(1)));
        String saved = data.save(new CompoundTag(), RegistryAccess.EMPTY).toString();
        assertTrue(saved.contains(Citizens.key(stage.citizens.get(1)) + ":" + alex), saved);
        stage.events.post(new ColonyDeleted(Stage.COLONY));
        saved = data.save(new CompoundTag(), RegistryAccess.EMPTY).toString();
        assertTrue(!saved.contains(Citizens.key(stage.citizens.get(1))), saved);
    }

    // Guards, the switch, the debug commands

    @Test
    void aGuardWhoIsAFriendGoesForTheAttacker() {
        ICitizenData tim = friend(0, "knight", 20);
        ICitizenData ann = stage.citizens.get(1);
        stage.job(ann, "ranger");
        near.add(new Care.Near(ann, 10));
        friend(2, "cook", 2);
        friend(3, "knight", TABLE.guardRadius() + 1);
        assertEquals(List.of(tim), care.defenders(stage.player), "a friend, a guard and near enough");
    }

    @Test
    void switchedOffNobodyStepsIn() {
        friend(0, "healer", 3);
        friend(1, "knight", 5);
        on = false;
        wounded();
        care.check(stage.player);
        assertTrue(cared.isEmpty());
        assertTrue(care.defenders(stage.player).isEmpty());
        on = true;
        is(stage.player, 19, 20);
        care.check(stage.player);
        assertTrue(cared.isEmpty(), "what happened meanwhile isn't remembered");
    }

    @ParameterizedTest
    @CsvSource({"healer,heal", "alchemist,potion", "baker,food", "blacksmith,repair", "miner,boost", "florist,bandage"})
    void theDebugHelpSkipsTheWaitButNotTheJob(String job, String kind) {
        ICitizenData tim = friend(0, job, 30);
        assertEquals(kind, care.help(stage.player, tim));
        assertEquals(kind, care.help(stage.player, tim), "no wait for the debug");
    }

    @Test
    void theDebugResetForgetsTheWaits() {
        friend(0, "miner", 3);
        fought();
        care.check(stage.player);
        care.reset();
        fought();
        care.check(stage.player);
        assertEquals(2, done.size());
        assertTrue(care.status(stage.player).contains("next help in 900 s; colonists resting: 1"), care.status(stage.player));
    }
}
