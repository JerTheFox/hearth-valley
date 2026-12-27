package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.grief.Grief;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * MineColonies gives a new colonist the lowest free id, a dead colonist's too. A stranger in a dead colonist's place
 * starts afresh: no friendship, bonds or grief of the dead. If the dead are brought back later, with another id, all of
 * it comes back with them.
 */
class IdReuseScenariosTest {
    private Stage stage;
    private ICitizenData tom;
    private ICitizenData ann;
    private UUID alex;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Tom Abbott", "Ann Abbott", "Kim Lee");
        tom = stage.citizens.get(0);
        ann = stage.citizens.get(1);
        alex = stage.player.getUUID();
        stage.friendship.change(tom, alex, 40);
        stage.bonds.nudge(tom, ann, 45);
        stage.grief.mourn(tom, stage.citizens.get(2), Grief.FAMILY_DAYS);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    /** Tom dies and a stranger comes to live in the colony with his id. */
    private ICitizenData strangerTakesTomsPlace() {
        stage.afterlife.died(tom, stage.now());
        stage.citizens.remove(tom);
        ICitizenData rowan = stage.newcomer(1, "Rowan Hale");
        stage.sweep();
        return rowan;
    }

    @Test
    void aStrangerWithADeadColonistsIdStartsAfresh() {
        ICitizenData rowan = strangerTakesTomsPlace();
        assertEquals(0, stage.friendship.rapport(rowan, alex), "Tom's friendship with the mayor");
        assertEquals(0, stage.bonds.rapport(rowan, ann), "Tom's friendship with Ann");
        assertFalse(stage.grief.grieving(rowan), "Tom's grief");
    }

    @Test
    void aStrangerWithADeadColonistsIdHasABirthdayNobodyKnows() {
        stage.calendar.next(stage.colony);
        stage.birthdays.learn(tom, alex);
        ICitizenData rowan = strangerTakesTomsPlace();
        org.junit.jupiter.api.Assertions.assertFalse(stage.birthdays.knows(rowan, alex), "Tom's birthday was known, not Rowan's");
        ICitizenData back = stage.newcomer(4, "Tom Abbott");
        stage.sweep();
        assertTrue(stage.birthdays.knows(back, alex), "Tom back knows his own day");
    }

    @Test
    void theDeadBroughtBackLaterHaveItAllAgain() {
        strangerTakesTomsPlace();
        ICitizenData back = stage.newcomer(4, "Tom Abbott");
        stage.sweep();
        assertEquals(40, stage.friendship.rapport(back, alex));
        assertEquals(45, stage.bonds.rapport(back, ann));
    }

    @Test
    void aGrownUpInADeadChildsPlaceIsNoNewsOfGrowingUp() {
        ICitizenData kim = stage.citizens.get(2);
        when(kim.isChild()).thenReturn(true);
        stage.growing.check(stage.colony);
        stage.afterlife.died(kim, stage.now());
        stage.citizens.remove(kim);
        stage.newcomer(3, "Rowan Hale");
        stage.growing.check(stage.colony);
        assertTrue(stage.feed.recent(Stage.COLONY, 1).stream().noneMatch(entry -> entry.kind().equals("grown_up")),
                "Kim didn't grow up, Rowan came grown: " + stage.feed.recent(Stage.COLONY, 1));
    }

    @Test
    void aStrangerWithADeadColonistsIdSettlesInLikeAnyNewcomer() {
        for (int day = 0; day < 30; day++) {
            stage.loneliness.since(tom);
            stage.nextDay();
        }
        assertTrue(stage.loneliness.settled(tom), "Tom has lived here for a month");
        ICitizenData rowan = strangerTakesTomsPlace();
        assertFalse(stage.loneliness.settled(rowan), "Rowan came today");
        ICitizenData back = stage.newcomer(4, "Tom Abbott");
        stage.sweep();
        assertTrue(stage.loneliness.settled(back), "Tom back is no newcomer");
    }

    @Test
    void whoIsGoneForGoodLeavesNoFirstDayBehind() {
        long first = stage.loneliness.since(tom);
        stage.afterlife.died(tom, stage.now());
        stage.citizens.remove(tom);
        for (int day = 0; day < 6; day++) {
            stage.nextDay();
            stage.sweep();
        }
        ICitizenData rowan = stage.newcomer(1, "Rowan Hale");
        assertTrue(stage.loneliness.since(rowan) > first, "Tom's first day");
    }
}
