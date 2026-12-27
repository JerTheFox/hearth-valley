package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.api.FeedEntry;
import me.bytefox.hearthvalley.api.event.ColonistGrewUp;
import me.bytefox.hearthvalley.growth.GrowingUp;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A child grows up and is the same colonist: the friendship stays, the village hears of it, and the first time a mayor
 * they were friends with as a child talks to them, they remember.
 */
class GrowingUpScenariosTest {
    private Stage stage;
    private ICitizenData kid;
    private UUID alex;
    private final List<ColonistGrewUp> grew = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Tim Abbott", "Ann Abbott");
        kid = stage.citizens.get(0);
        when(kid.isChild()).thenReturn(true);
        alex = stage.player.getUUID();
        stage.events.on(ColonistGrewUp.class, grew::add);
        stage.growing.check(stage.colony);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private void growsUp() {
        when(kid.isChild()).thenReturn(false);
        stage.growing.check(stage.colony);
    }

    @Test
    void growingUpIsNewsAndKeepsTheFriendship() {
        stage.friendship.change(kid, alex, 30);
        growsUp();
        assertEquals(1, grew.size());
        assertEquals(30, stage.friendship.rapport(kid, alex), "the same colonist");
        List<FeedEntry> feed = stage.feed.recent(Stage.COLONY, 1);
        assertEquals(1, feed.stream().filter(entry -> entry.kind().equals("grown_up") && entry.citizens().contains(kid.getId())).count());
        stage.growing.check(stage.colony);
        assertEquals(1, grew.size(), "once");
    }

    @Test
    void theyRememberAMayorWhoWasTheirFriendAsAChild() {
        stage.friendship.change(kid, alex, 30);
        growsUp();
        assertEquals("grown.greet", stage.talk.open(stage.player, kid).occasion());
        assertEquals("greet", stage.talk.open(stage.player, kid).occasion(), "only the first time");
    }

    @Test
    void aMayorTheyHardlyKnewGetsTheUsualGreeting() {
        growsUp();
        assertEquals("greet", stage.talk.open(stage.player, kid).occasion());
    }

    @Test
    void theMemoryFadesIfNobodyComesForAWhile() {
        stage.friendship.change(kid, alex, 30);
        growsUp();
        stage.passDays(GrowingUp.REMEMBER_DAYS);
        assertEquals("greet", stage.talk.open(stage.player, kid).occasion());
    }

    @Test
    void whoWasGrownWhenTheServerStartedIsntNews() {
        ICitizenData ann = stage.citizens.get(1);
        stage.growing.check(stage.colony);
        assertTrue(grew.isEmpty(), "Ann was grown all along: " + ann.getName());
    }
}
