package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import me.bytefox.hearthvalley.book.Handover;
import me.bytefox.hearthvalley.book.HandoverData;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A colonist walks up to a player new to the colony and hands them the mayor's book, once. */
class HandoverScenariosTest {
    private Stage stage;
    private ICitizenData darcy;
    private AbstractEntityCitizen body;
    private final List<String> given = new ArrayList<>();
    private Handover handover;
    private double distance = 10;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott");
        darcy = stage.citizens.get(0);
        body = mock(AbstractEntityCitizen.class, org.mockito.Mockito.RETURNS_DEEP_STUBS);
        when(body.isAlive()).thenReturn(true);
        when(body.distanceTo(any(ServerPlayer.class))).thenAnswer(invocation -> (float) distance);
        when(darcy.getEntity()).thenReturn(Optional.of(body));
        handover = new Handover(stage.speech, (player, colony) -> given.add(player.getGameProfile().getName()), stage.events);
        handover.attach(new HandoverData());
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private void wait(int ticks) throws InterruptedException {
        for (int i = 0; i < ticks; i++) {
            handover.tick(stage.server());
            stage.runTicks(1);
        }
    }

    @Test
    void aColonistWalksUpAndHandsTheBookOver() throws InterruptedException {
        wait(100);
        assertTrue(given.isEmpty(), "handed over from ten blocks away");
        distance = 2;
        wait(100);
        assertEquals(List.of("Alex"), given);
        assertEquals(List.of("Darcy Abbott"), stage.typing);
        assertTrue(stage.runUntil(() -> stage.spoken.stream().anyMatch(line -> line.startsWith("hearthvalley.line.book.give.")),
                java.time.Duration.ofSeconds(5)), "said: " + stage.chat);
    }

    @Test
    void afterTheirWordsThePlayerIsToldWhatTheBookIs() throws InterruptedException {
        distance = 2;
        wait(20);
        assertTrue(stage.chat.isEmpty(), "before the colonist has spoken: " + stage.chat);
        assertTrue(stage.runUntil(() -> stage.chat.size() >= 2, java.time.Duration.ofSeconds(5)), stage.chat.toString());
        assertEquals(2, stage.chat.size());
        assertTrue(stage.chat.get(0).startsWith("<Darcy Abbott> hearthvalley.line.book.give."), stage.chat.toString());
        assertTrue(stage.chat.get(1).contains("Darcy Abbott") || stage.chat.get(1).equals("hearthvalley.book.given"), stage.chat.toString());
    }

    @Test
    void ifTheColonistDiesBeforeSpeakingThePlayerIsStillTold() throws InterruptedException {
        distance = 2;
        wait(20);
        assertEquals(List.of("Alex"), given);
        when(stage.colony.getCitizenManager().getCivilian(darcy.getId())).thenReturn(null);
        assertTrue(stage.runUntil(() -> !stage.chat.isEmpty(), java.time.Duration.ofSeconds(5)));
        assertEquals(1, stage.chat.size(), stage.chat.toString());
    }

    private static HandoverData restarted(HandoverData data) {
        return HandoverData.factory().deserializer().apply(data.save(new CompoundTag(), RegistryAccess.EMPTY), RegistryAccess.EMPTY);
    }

    /** The colonist's words find nobody: what the book is, the player is told when they are back, once. */
    @Test
    void whoLeavesBeforeTheWordsIsToldWhenTheyComeBack() throws InterruptedException {
        distance = 2;
        handover.tick(stage.server());
        assertEquals(List.of("Alex"), given);
        var players = stage.server().getPlayerList();
        java.util.UUID id = stage.player.getUUID();
        when(players.getPlayer(id)).thenReturn(null);
        stage.runTicks(300);
        assertEquals(List.of(), stage.chat);
        when(players.getPlayer(id)).thenReturn(stage.player);
        handover.welcome(stage.player);
        assertEquals(1, stage.chat.size(), stage.chat.toString());
        handover.welcome(stage.player);
        wait(300);
        assertEquals(1, stage.chat.size(), stage.chat.toString());
        assertEquals(List.of("Alex"), given);
    }

    @Test
    void whoIsBackBeforeTheWordsAreSaidIsToldOnce() throws InterruptedException {
        distance = 2;
        handover.tick(stage.server());
        handover.welcome(stage.player);
        stage.runTicks(300);
        assertEquals(1, stage.chat.stream().filter(line -> !line.startsWith("<")).count(), stage.chat.toString());
    }

    @Test
    void aRestartBeforeTheWordsDoesntLoseWhatTheBookIs() throws InterruptedException {
        HandoverData data = new HandoverData();
        handover.attach(data);
        distance = 2;
        handover.tick(stage.server());
        assertTrue(stage.chat.isEmpty());
        handover = new Handover(stage.speech, (player, colony) -> given.add("again"), stage.events);
        HandoverData read = restarted(data);
        handover.attach(read);
        handover.welcome(stage.player);
        assertEquals(1, stage.chat.size(), stage.chat.toString());
        handover.attach(restarted(read));
        handover.welcome(stage.player);
        assertEquals(1, stage.chat.size(), "told once: " + stage.chat);
        handover.tick(stage.server());
        assertEquals(List.of("Alex"), given);
    }

    @Test
    void ifTheyCantReachThePlayerTheyHandItOverAnyway() throws InterruptedException {
        wait(Handover.WALK_TICKS + 100);
        assertEquals(List.of("Alex"), given);
    }

    @Test
    void onlyOnce() throws InterruptedException {
        distance = 2;
        wait(100);
        wait(100);
        assertEquals(List.of("Alex"), given);
    }

    @Test
    void notToAPlayerFromOutside() throws InterruptedException {
        stage.rank(99);
        distance = 2;
        wait(200);
        assertTrue(given.isEmpty());
    }
}
