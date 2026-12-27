package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.api.event.ColonyDeleted;
import me.bytefox.hearthvalley.grief.Grief;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * MineColonies may give a deleted colony's id to a new one: nothing the mod kept for the old colony carries over, so
 * the new colonists with the old ids start as strangers.
 */
class ColonyDeletedScenariosTest {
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
        stage.calendar.next(stage.colony);
        stage.friendship.change(tom, alex, 65);
        stage.bonds.nudge(tom, ann, 45);
        stage.grief.mourn(ann, stage.citizens.get(2), Grief.FAMILY_DAYS);
        stage.birthdays.learn(tom, alex);
        stage.letters.writeNow(tom, alex, "common");
        stage.feed.add(Stage.COLONY, "lonely", List.of(tom), List.of());
        stage.afterlife.died(stage.citizens.get(2), stage.now());
        stage.moods.raise(stage.colony, "holiday", List.of(), java.util.Set.of());
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    @Test
    void aDeletedColonyLeavesNothingBehind() {
        assertTrue(stage.friendship.rapport(tom, alex) > 0);
        assertFalse(stage.moods.describe(stage.colony).isEmpty(), "a festive colony");
        long seen = stage.loneliness.since(tom);
        stage.passDays(3);

        stage.events.post(new ColonyDeleted(Stage.COLONY));

        assertEquals(0, stage.friendship.rapport(tom, alex), "the mayor's friendship");
        assertEquals(0, stage.bonds.rapport(tom, ann), "friendships among colonists");
        assertFalse(stage.grief.grieving(ann), "grief");
        assertFalse(stage.birthdays.knows(tom, alex), "known birthdays");
        assertTrue(stage.letters.of(alex).isEmpty(), "letters");
        assertTrue(stage.feed.recent(Stage.COLONY, 30).isEmpty(), "the feed");
        assertTrue(stage.calendar.date(Stage.COLONY).isEmpty(), "the calendar");
        assertTrue(stage.loneliness.since(tom) > seen, "a newcomer, settling in again");
        assertTrue(stage.moods.describe(stage.colony).isEmpty(), "the colony's mood");
    }
}
