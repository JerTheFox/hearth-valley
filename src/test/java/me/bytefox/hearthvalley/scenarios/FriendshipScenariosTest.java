package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.afterlife.Graves;
import me.bytefox.hearthvalley.api.event.FriendshipLevelReached;
import me.bytefox.hearthvalley.friendship.FriendshipData;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Friendship with a player grows with talk and praise, is marked at warm levels once, and cools without contact. */
class FriendshipScenariosTest {
    private static final UUID SAM = UUID.fromString("00000000-0000-0000-0000-000000000002");

    private Stage stage;
    private ICitizenData darcy;
    private UUID alex;
    private final List<FriendshipLevelReached> reached = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey");
        darcy = stage.citizens.get(0);
        alex = stage.player.getUUID();
        stage.events.on(FriendshipLevelReached.class, reached::add);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private int rapport() {
        return stage.friendship.rapport(darcy, alex);
    }

    @Test
    void theFirstTalkOfTheDayCountsAndTheRestDoNot() {
        stage.friendship.talked(darcy, alex);
        stage.friendship.talked(darcy, alex);
        stage.friendship.talked(darcy, alex);
        assertEquals(2, rapport());
        stage.passDays(1);
        stage.friendship.talked(darcy, alex);
        assertEquals(4, rapport());
    }

    @Test
    void thanksCountOnceAWeekForEachColonist() {
        assertTrue(stage.friendship.thanked(darcy, alex));
        assertFalse(stage.friendship.thanked(darcy, alex));
        stage.passDays(6);
        assertEquals(1, stage.friendship.thanksIn(darcy, alex));
        assertEquals(0, stage.friendship.thanksIn(stage.citizens.get(1), alex));
        assertEquals(2, rapport());
        stage.passDays(1);
        assertTrue(stage.friendship.thanked(darcy, alex));
        assertEquals(4, rapport());
    }

    @Test
    void eachPlayerHasTheirOwnFriendship() {
        stage.friendship.change(darcy, alex, 30);
        assertEquals(0, stage.friendship.rapport(darcy, SAM));
        assertEquals(0, stage.friendship.rapport(stage.citizens.get(1), alex));
    }

    @Test
    void becomingFriendsIsMarkedOnce() {
        stage.friendship.change(darcy, alex, 25);
        assertEquals(List.of("friend"), reached.stream().map(FriendshipLevelReached::level).toList());
        stage.friendship.change(darcy, alex, -10);
        stage.friendship.change(darcy, alex, 10);
        assertEquals(1, reached.size(), "the same level marked again after a dip");
        stage.friendship.change(darcy, alex, 20);
        assertEquals("good", reached.get(1).level());
    }

    @Test
    void aBigStepMarksTheLevelReachedNotEveryOneOnTheWay() {
        stage.friendship.change(darcy, alex, 85);
        assertEquals(List.of("best"), reached.stream().map(FriendshipLevelReached::level).toList());
    }

    @Test
    void talkAloneNeverMakesMoreThanAGoodFriend() {
        for (int day = 0; day < 60; day++) {
            stage.friendship.talked(darcy, alex);
            stage.passDays(1);
        }
        assertEquals(40, rapport());
    }

    @Test
    void aFriendshipCoolsAfterAWeekButKeepsItsLevel() {
        stage.friendship.change(darcy, alex, 75);
        stage.passDays(7);
        assertEquals(75, rapport());
        stage.passDays(1);
        assertEquals(74, rapport());
        stage.passDays(100);
        assertEquals(60, rapport(), "a close friend stays one");
    }

    @Test
    void aGrudgeFadesByItselfUnlessThereIsANewReason() {
        stage.friendship.change(darcy, alex, -10);
        stage.passDays(1);
        assertEquals(-10, rapport());
        stage.passDays(3);
        assertEquals(-7, rapport());
        stage.friendship.change(darcy, alex, -5);
        stage.passDays(1);
        assertEquals(-12, rapport(), "a new reason: it waits again");
        stage.passDays(30);
        assertEquals(0, rapport());
    }

    @Test
    void aTalkDoesntStopAGrudgeFading() {
        stage.friendship.change(darcy, alex, -20);
        stage.passDays(1);
        for (int day = 0; day < 3; day++) {
            stage.friendship.talked(darcy, alex);
            stage.passDays(1);
        }
        assertEquals(-11, rapport(), "three talks and three quiet days");
    }

    @Test
    void lookingInWithoutAWordChangesNothing() {
        stage.talk.open(stage.player, darcy);
        stage.talk.answer(stage.player, darcy, "bye");
        assertEquals(0, rapport());
        assertEquals(-1, stage.friendship.lastContact(darcy), "it isn't a visit either");
        stage.talk.answer(stage.player, darcy, "how");
        assertEquals(2, rapport());
    }

    @Test
    void aFriendshipWaitsWhileThePlayerIsAway() {
        stage.friendship.change(darcy, alex, 50);
        stage.offline = true;
        stage.passDays(30);
        assertEquals(50, rapport(), "a holiday doesn't cool a friendship");
        stage.offline = false;
        stage.passDays(10);
        assertTrue(rapport() < 50 && rapport() >= 40, "playing and not dropping by does: " + rapport());
    }

    @Test
    void contactKeepsAFriendshipWarm() {
        stage.friendship.change(darcy, alex, 70);
        for (int day = 0; day < 10; day++) {
            stage.passDays(1);
            stage.friendship.talked(darcy, alex);
        }
        assertTrue(rapport() >= 70, "rapport " + rapport());
    }

    @Test
    void friendshipIsSavedWithTheWorld() {
        stage.friendship.change(darcy, alex, 30);
        CompoundTag saved = stage.friendshipData.save(new CompoundTag(), null);
        FriendshipData loaded = FriendshipData.factory().deserializer().apply(saved, null);
        assertEquals(30, loaded.bond(Stage.COLONY + ":1:" + alex).rapport());
    }

    @Test
    void broughtBackTheyRememberTheirFriendsAndGoneForGoodTheyAreForgotten() {
        stage.friendship.change(darcy, alex, 30);
        stage.afterlife.died(darcy, stage.now());
        stage.citizens.remove(darcy);
        ICitizenData back = stage.newcomer(12, "Darcy Abbott");
        stage.sweep();
        assertEquals(30, stage.friendship.rapport(back, alex));

        stage.afterlife.died(back, stage.now());
        stage.citizens.remove(back);
        stage.skipTime(Graves.KEEP_TICKS);
        stage.sweep();
        assertEquals(0, stage.friendshipData.bond(Stage.COLONY + ":12:" + alex).rapport());
    }
}
