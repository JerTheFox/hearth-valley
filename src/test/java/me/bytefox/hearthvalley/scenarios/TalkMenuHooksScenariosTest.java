package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.Optional;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import me.bytefox.hearthvalley.network.TalkMenuChoice;
import me.bytefox.hearthvalley.network.TalkMenuClose;
import me.bytefox.hearthvalley.network.TalkMenuOpen;
import me.bytefox.hearthvalley.talk.TalkMenuHooks;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/** What the server does with what a client asks of the talk menu: a client could send anything from anywhere. */
class TalkMenuHooksScenariosTest {
    private Stage stage;
    private MockedStatic<PacketDistributor> packets;
    private TalkMenuHooks menu;
    private ICitizenData darcy;
    private final IPayloadContext context = mock(IPayloadContext.class);
    private double away = 3;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott");
        packets = mockStatic(PacketDistributor.class);
        darcy = stage.citizens.get(0);
        menu = TalkMenuHooks.create(stage.talk, (citizen, player, occasion, args) -> Optional.empty(), stage.pacer);
        when(context.player()).thenReturn(stage.player);
        AbstractEntityCitizen body = mock(AbstractEntityCitizen.class, RETURNS_DEEP_STUBS);
        when(body.isAlive()).thenReturn(true);
        when(body.distanceTo(any())).thenAnswer(invocation -> (float) away);
        when(darcy.getEntity()).thenReturn(Optional.of(body));
        when(stage.server().getPlayerList().getPlayer(stage.player.getUUID())).thenReturn(stage.player);
    }

    @AfterEach
    void tearDown() {
        packets.close();
        stage.close();
    }

    private void open() {
        menu.open(new TalkMenuOpen(Stage.COLONY_ID, 1), context);
    }

    /** Whether the colonist hears it: a talk warms them a little, once a day. */
    private boolean asks(String option) {
        stage.passDays(1);
        int before = stage.friendship.rapport(darcy, stage.player.getUUID());
        menu.choose(new TalkMenuChoice(Stage.COLONY_ID, 1, option), context);
        return stage.friendship.rapport(darcy, stage.player.getUUID()) > before;
    }

    @Test
    void fromAfarOnlyATalkAlreadyBegunGoesOn() {
        away = 15;
        assertFalse(asks("how"), "nobody began it");
        open();
        assertFalse(asks("how"), "too far to begin");
        away = 3;
        open();
        away = 15;
        assertTrue(asks("how"));
        menu.tick(stage.server());
        assertFalse(menu.talking(stage.player.getUUID()), "the colonist goes back to work");
        assertTrue(asks("work"), "the menu is still open");
        away = 30;
        assertFalse(asks("how"), "out of earshot");
        away = 15;
        menu.close(new TalkMenuClose(Stage.COLONY_ID, 1), context);
        assertFalse(asks("how"), "the menu is closed");
        away = 3;
        open();
        away = 15;
        when(stage.player.level().dimension()).thenReturn(Level.NETHER);
        assertFalse(asks("how"), "a colony of the same number in another dimension");
    }

    @Test
    void anEnemyOfTheColonyHasNobodyToTalkTo() {
        stage.rank(IPermissions.HOSTILE_RANK_ID);
        open();
        assertFalse(menu.talking(stage.player.getUUID()));
        assertFalse(asks("how"));
        stage.rank(IPermissions.NEUTRAL_RANK_ID);
        open();
        assertTrue(menu.talking(stage.player.getUUID()), "a stranger may talk");
        assertTrue(asks("how"));
        stage.rank(99, false, true);
        assertFalse(asks("how"), "an enemy from now on");
        assertEquals(java.util.List.of(), stage.warnings);
    }

    /** What the player was told over the hotbar. */
    private java.util.List<String> told() {
        var line = org.mockito.ArgumentCaptor.forClass(net.minecraft.network.chat.Component.class);
        org.mockito.Mockito.verify(stage.player, org.mockito.Mockito.atLeast(0)).displayClientMessage(line.capture(), org.mockito.ArgumentMatchers.eq(true));
        return line.getAllValues().stream().map(one -> ((net.minecraft.network.chat.contents.TranslatableContents) one.getContents()).getKey()).toList();
    }

    @Test
    void anEnemyIsToldOnceAClickWhyNobodyTalks() {
        stage.rank(IPermissions.HOSTILE_RANK_ID);
        open();
        assertEquals(java.util.List.of("hearthvalley.menu.enemy"), told());
        assertFalse(menu.talking(stage.player.getUUID()));
        packets.verifyNoInteractions();
        open();
        assertEquals(2, told().size(), "another click, another word");
        menu.choose(new TalkMenuChoice(Stage.COLONY_ID, 1, "how"), context);
        assertEquals(2, told().size(), "only a click on a colonist is answered");
    }

    @Test
    void otherRefusalsAreSilent() {
        away = 15;
        open();
        stage.rank(IPermissions.HOSTILE_RANK_ID);
        open();
        away = 3;
        menu.open(new TalkMenuOpen(Stage.COLONY_ID, 77), context);
        stage.rank(IPermissions.NEUTRAL_RANK_ID);
        open();
        assertEquals(java.util.List.of(), told());
    }
}
