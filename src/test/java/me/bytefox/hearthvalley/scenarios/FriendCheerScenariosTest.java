package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.api.event.ColonistCared;
import me.bytefox.hearthvalley.calendar.Salutes;
import me.bytefox.hearthvalley.care.Care;
import me.bytefox.hearthvalley.care.CareData;
import me.bytefox.hearthvalley.care.CareTable;
import me.bytefox.hearthvalley.care.FriendCheer;
import me.bytefox.hearthvalley.care.Help;
import me.bytefox.hearthvalley.content.ContentLibrary;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A close friend now and then gives the mayor an effect just because: after their first talk of the day, once the menu
 * closes, by one roll of the dice a day.
 */
class FriendCheerScenariosTest {
    private static final CareTable TABLE = CareTable.parse(ContentLibrary.bundled(CareTable.FILE));

    private Stage stage;
    private UUID alex;
    private final List<String> done = new ArrayList<>();
    private final List<Help> helps = new ArrayList<>();
    private final List<ColonistCared> cared = new ArrayList<>();
    /** Effects the player has already. */
    private final Set<String> has = new HashSet<>();
    private boolean on = true;
    private CareData data = new CareData();
    private FriendCheer cheer;
    private int rolls;
    private List<ServerPlayer> online;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Tim Abbott", "Ann Abbott", "Rob Mills", "Kim Lee");
        alex = stage.player.getUUID();
        cheer = new FriendCheer(() -> TABLE, stage.friendship, stage.speech, stage.events, () -> on, stage::day, new Care.Hands() {
            @Override
            public boolean help(ServerPlayer player, ICitizenData helper, Help help) {
                done.add(helper.getName() + ":" + help.effect().id());
                helps.add(help);
                return true;
            }

            @Override
            public boolean takes(ServerPlayer player, CareTable.Effect effect) {
                return !has.contains(effect.id());
            }
        });
        cheer.attach(data);
        online = List.of(stage.player);
        stage.events.on(ColonistCared.class, cared::add);
        roll(0);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    /** One in three: 0 is luck, 1 and 2 aren't. */
    private void roll(int result) {
        Dice.use(new Random() {
            @Override
            public int nextInt(int bound) {
                if (bound == TABLE.cheer().oneIn()) {
                    rolls++;
                    return result;
                }
                return 0;
            }
        });
    }

    private ICitizenData friend(int index, String job, int friendship) {
        ICitizenData citizen = stage.citizens.get(index);
        stage.job(citizen, job);
        stage.friendship.change(citizen, alex, friendship);
        return citizen;
    }

    private void talk(ICitizenData citizen) {
        stage.friendship.talked(citizen, alex);
        cheer.closed(stage.player);
    }

    /** The game goes on this long with the player's menu open or closed. */
    private void goOn(int ticks, boolean menuOpen) throws InterruptedException {
        for (int i = 0; i < ticks; i++) {
            stage.runTicks(1);
            cheer.tick(stage.server().getTickCount(), online, player -> menuOpen || stage.celebrations.underway());
        }
    }

    @Test
    void theyWaitUntilTheMenuHasBeenClosedForAMoment() throws InterruptedException {
        stage.friendship.talked(friend(0, "miner", 80), alex);
        goOn(400, true);
        assertTrue(done.isEmpty(), "the menu is still open, however long");
        goOn(10, false);
        assertTrue(done.isEmpty(), "a holiday's thanks come first");
        goOn(30, false);
        assertEquals(1, done.size());
        goOn(100, false);
        assertEquals(1, done.size());
    }

    @Test
    void whatTheyAreSayingAlreadyIsSaidFirst() throws InterruptedException {
        ICitizenData tim = friend(0, "miner", 80);
        goOn(400, false);
        assertEquals(1, stage.chat.size(), "what the new friendship means to them");
        stage.chat.clear();
        stage.spoken.clear();
        stage.friendship.talked(tim, alex);
        stage.speech.say(tim, alex, "gift.love");
        goOn(30, false);
        assertTrue(done.isEmpty(), "they are thanking for a gift");
        assertTrue(stage.chat.isEmpty(), "still typing");
        goOn(400, false);
        assertEquals(2, stage.chat.size(), "the thanks weren't cut short: " + stage.chat);
        assertTrue(stage.spoken.get(0).startsWith("hearthvalley.line.gift.love."), stage.spoken.get(0));
        assertTrue(stage.spoken.get(1).startsWith("hearthvalley.line.care.cheer."), "words of its own: " + stage.spoken.get(1));
        assertEquals(1, done.size());
    }

    @Test
    void aHolidaysCelebrationIsOverFirst() throws InterruptedException {
        ICitizenData tim = friend(0, "miner", 80);
        goOn(400, false);
        stage.friendship.talked(tim, alex);
        boolean[] over = {false};
        Salutes.salute(stage.celebrations, tim, () -> over[0] = true);
        assertTrue(stage.celebrations.underway());
        goOn(60, false);
        assertTrue(done.isEmpty() && !over[0], "the salute goes on");
        goOn(60, false);
        assertTrue(over[0]);
        assertEquals(1, done.size());
        assertTrue(!stage.celebrations.underway());
    }

    @Test
    void whoLeavesTheGameIsNotCheeredOnTheirReturn() throws InterruptedException {
        stage.friendship.talked(friend(0, "miner", 80), alex);
        online = List.of();
        goOn(20, false);
        online = List.of(stage.player);
        goOn(100, false);
        assertTrue(done.isEmpty());
        assertEquals(0, rolls);
    }

    @Test
    void aCloseFriendCheersOnceTheMenuCloses() {
        ICitizenData tim = friend(0, "farmer", 60);
        stage.friendship.talked(tim, alex);
        assertTrue(done.isEmpty(), "not while the player still reads");
        cheer.closed(stage.player);
        assertEquals(List.of("Tim Abbott:minecraft:absorption"), done);
        assertEquals("cheer", helps.get(0).kind());
        assertEquals(8, helps.get(0).minutes());
        assertTrue(stage.feed.recent(Stage.COLONY, 1).stream().noneMatch(entry -> entry.kind().equals("care")), "between the two of them");
        assertTrue(cared.isEmpty(), "nothing to thank for");
        cheer.closed(stage.player);
        assertEquals(1, done.size());
    }

    @Test
    void onlyACloseFriendWithSomethingToGive() {
        talk(friend(0, "miner", 50));
        talk(friend(1, "druid", 80));
        ICitizenData rob = friend(2, "miner", 80);
        when(rob.isChild()).thenReturn(true);
        talk(rob);
        assertTrue(done.isEmpty());
        assertEquals(0, rolls, "none of them took the day's roll");
        talk(friend(3, "miner", 80));
        assertEquals(1, done.size());
    }

    @Test
    void aFriendWhoseEffectIsThereAlreadyLeavesTheRollToAnother() {
        has.add("minecraft:haste");
        talk(friend(0, "miner", 80));
        talk(friend(1, "knight", 80));
        assertEquals(List.of("Ann Abbott:minecraft:resistance"), done);
    }

    @Test
    void onlyTheFirstTalkOfTheDay() {
        ICitizenData tim = friend(0, "miner", 80);
        has.add("minecraft:haste");
        talk(tim);
        has.clear();
        talk(tim);
        assertTrue(done.isEmpty());
        stage.passDays(1);
        talk(tim);
        assertEquals(1, done.size());
    }

    @Test
    void oneRollADayWhateverComesOfItAndARestartGivesNoOther() {
        roll(1);
        for (int i = 0; i < 4; i++) {
            friend(i, "miner", 80);
        }
        talk(stage.citizens.get(0));
        assertEquals(1, rolls);
        roll(0);
        talk(stage.citizens.get(1));
        cheer.attach(CareData.factory().deserializer().apply(data.save(new CompoundTag(), RegistryAccess.EMPTY), RegistryAccess.EMPTY));
        talk(stage.citizens.get(2));
        assertEquals(1, rolls);
        assertTrue(done.isEmpty());
        stage.passDays(1);
        talk(stage.citizens.get(3));
        assertEquals(1, done.size());
    }

    @Test
    void theSameFriendRestsThreeDays() {
        ICitizenData tim = friend(0, "miner", 90);
        List<Long> days = new ArrayList<>();
        for (int day = 0; day < 10; day++) {
            int before = done.size();
            talk(tim);
            if (done.size() > before) {
                days.add((long) day);
            }
            stage.passDays(1);
        }
        assertEquals(List.of(0L, 3L, 6L, 9L), days);
    }

    @Test
    void aTalkLeftOverFromYesterdayIsForgotten() {
        stage.friendship.talked(friend(0, "miner", 80), alex);
        stage.passDays(1);
        cheer.closed(stage.player);
        assertTrue(done.isEmpty());
        assertEquals(0, rolls);
    }

    @Test
    void aFriendWhoIsGoneByThenGivesNothing() {
        ICitizenData tim = friend(0, "miner", 80);
        stage.friendship.talked(tim, alex);
        stage.citizens.remove(tim);
        cheer.closed(stage.player);
        assertTrue(done.isEmpty());
        assertEquals(0, rolls);
    }

    @Test
    void switchedOffNobodyDoes() {
        on = false;
        talk(friend(0, "miner", 80));
        assertTrue(done.isEmpty());
        assertEquals(0, rolls);
    }

    @Test
    void theDebugCheerSkipsTheDice() {
        roll(2);
        ICitizenData tim = friend(0, "miner", 0);
        assertTrue(cheer.now(stage.player, tim));
        assertTrue(cheer.now(stage.player, tim));
        assertTrue(!cheer.now(stage.player, friend(1, "druid", 80)), "nothing to give");
        assertEquals(2, done.size());
    }
}
