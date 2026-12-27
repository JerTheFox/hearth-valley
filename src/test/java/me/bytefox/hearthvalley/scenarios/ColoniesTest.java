package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.minecolonies.api.colony.permissions.IPermissions;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.Colonies.Role;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Colonies as the mod sees them: where the player stands and what their rank lets them do. */
class ColoniesTest {
    private Stage stage;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott");
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    @Test
    void thePlayerIsInTheColonyUntilTheyLeave() {
        assertSame(stage.colony, Colonies.at(stage.player));
        stage.playerAway(true);
        assertNull(Colonies.at(stage.player));
    }

    @Test
    void ranksBecomeRoles() {
        assertEquals(Role.OWNER, Colonies.role(stage.player, stage.colony));
        stage.rank(IPermissions.OFFICER_RANK_ID);
        assertEquals(Role.OFFICER, Colonies.role(stage.player, stage.colony));
        assertTrue(Colonies.role(stage.player, stage.colony).acts());
        stage.rank(IPermissions.FRIEND_RANK_ID);
        assertEquals(Role.FRIEND, Colonies.role(stage.player, stage.colony));
        assertFalse(Role.FRIEND.acts(), "friends only look");
        stage.rank(99);
        assertEquals(Role.OTHER, Colonies.role(stage.player, stage.colony));
    }

    @Test
    void aRankOfTheServersOwnThatMayManageTheColonyIsAnOfficers() {
        var player = stage.player.getUUID();
        stage.rank(99, true, false);
        assertEquals(Role.OFFICER, Colonies.role(stage.player, stage.colony));
        assertTrue(Colonies.mayors(stage.colony).contains(player));
        assertTrue(Colonies.member(stage.colony, player));
        stage.rank(99);
        assertFalse(Colonies.mayors(stage.colony).contains(player));
        assertFalse(Colonies.member(stage.colony, player));
        stage.rank(IPermissions.FRIEND_RANK_ID, true, false);
        assertEquals(Role.FRIEND, Colonies.role(stage.player, stage.colony), "a rank of the game's own is what it is called");
    }

    @Test
    void anEnemyIsWhoTheColonyHoldsForOne() {
        assertFalse(Colonies.hostile(stage.player, stage.colony));
        stage.rank(IPermissions.NEUTRAL_RANK_ID);
        assertFalse(Colonies.hostile(stage.player, stage.colony));
        stage.rank(IPermissions.HOSTILE_RANK_ID);
        assertTrue(Colonies.hostile(stage.player, stage.colony));
        stage.rank(99, true, true);
        assertTrue(Colonies.hostile(stage.player, stage.colony));
        assertEquals(Role.OTHER, Colonies.role(stage.player, stage.colony));
    }
}
