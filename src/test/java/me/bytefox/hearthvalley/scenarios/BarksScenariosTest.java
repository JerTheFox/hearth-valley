package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.voice.Barks;
import me.bytefox.hearthvalley.voice.Catchphrases;
import me.bytefox.hearthvalley.voice.LineBook;
import me.bytefox.hearthvalley.voice.SetLineVoice;
import me.bytefox.hearthvalley.voice.Speech;
import me.bytefox.hearthvalley.voice.SpeechOutput;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Walking past colonists, now and then one says something in passing, then keeps quiet for a while. */
class BarksScenariosTest {
    private Stage stage;
    private ICitizenData darcy;
    private final List<String> said = new ArrayList<>();
    private Barks.Frequency frequency = Barks.Frequency.NORMAL;
    private Barks barks;
    private Catchphrases catchphrases = Catchphrases.NONE;
    private static final String PHRASES = """
            {"chance": 0.05, "phraseCooldownDays": 7, "replyChance": 0.6, "heardChance": 0.25,
             "languages": {"en_us": {"any": [{"line": "Ogres are like onions.", "reply": "They stink?"}], "heard": []}}}
            """;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey");
        darcy = stage.citizens.get(0);
        stage.personalities.setArchetype(darcy, "grumbler");
        stand(darcy, new BlockPos(3, 0, 0));
        stand(stage.citizens.get(1), new BlockPos(40, 0, 0));
        LineBook book = new LineBook(Set.of("hearthvalley.line.bark.day.grumbler.1", "hearthvalley.line.bark.day.1"));
        Speech speech = new Speech(new SetLineVoice(book, stage.personalities, stage.friendship, Dice.random()), new SpeechOutput() {
            @Override
            public void typing(ICitizenData citizen, Collection<ServerPlayer> audience, boolean on) {
            }

            @Override
            public void line(ICitizenData citizen, Collection<ServerPlayer> audience, Component line, boolean personal) {
                said.add(citizen.getName() + ": " + line.getString() + (personal ? " (personal)" : ""));
            }
        }, stage.pacer, stage.events);
        barks = new Barks(speech, stage.friendship, () -> frequency, () -> catchphrases);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private static void stand(ICitizenData citizen, BlockPos at) {
        AbstractEntityCitizen body = mock(AbstractEntityCitizen.class);
        when(body.isAlive()).thenReturn(true);
        when(body.blockPosition()).thenReturn(at);
        when(citizen.getEntity()).thenReturn(Optional.of(body));
    }

    /** Server ticks with the remarks looked at each tick, as in the game. */
    private void walk(int ticks) throws InterruptedException {
        for (int i = 0; i < ticks; i++) {
            barks.tick(stage.server());
            stage.runTicks(1);
        }
    }

    @Test
    void aColonistNearbySaysSomethingInPassingInTheirVoice() throws InterruptedException {
        stage.dice(0.0);
        walk(300);
        assertEquals(List.of("Darcy Abbott: hearthvalley.line.bark.day.grumbler.1"), said);
    }

    @Test
    void thenTheyKeepQuietForMinutes() throws InterruptedException {
        stage.dice(0.0);
        walk(4 * 60 * 20);
        assertEquals(1, said.size(), "said: " + said);
    }

    @Test
    void mostLooksBringNothing() throws InterruptedException {
        stage.dice(0.5);
        walk(600);
        assertTrue(said.isEmpty(), "said: " + said);
    }

    @Test
    void nowAndThenItIsACatchphraseAndANeighbourAnswers() throws InterruptedException {
        catchphrases = Catchphrases.parse(PHRASES);
        stand(stage.citizens.get(1), new BlockPos(0, 0, 4));
        stage.dice(0.0);
        walk(400);
        assertEquals(List.of("Darcy Abbott: Ogres are like onions.", "Hunter Casey: They stink?"), said);
    }

    @Test
    void aCatchphraseToSomeoneNamesTheNeighbourWhoAnswers() throws InterruptedException {
        catchphrases = Catchphrases.parse("""
                {"chance": 0.05, "phraseCooldownDays": 7, "replyChance": 0.6, "heardChance": 0.25,
                 "languages": {"en_us": {"any": [{"line": "{neighbour}, after all this time?", "reply": "Always."}], "heard": []}}}
                """);
        stand(stage.citizens.get(1), new BlockPos(0, 0, 4));
        stage.dice(0.0);
        walk(400);
        assertEquals(List.of("Darcy Abbott: Hunter, after all this time?", "Hunter Casey: Always."), said);
    }

    @Test
    void withNobodyNearAPhraseToSomeoneIsLeftOut() throws InterruptedException {
        catchphrases = Catchphrases.parse("""
                {"chance": 0.05, "phraseCooldownDays": 7, "replyChance": 0.6, "heardChance": 0.25,
                 "languages": {"en_us": {"any": [{"line": "{neighbour}, after all this time?", "reply": "Always."}], "heard": []}}}
                """);
        stage.dice(0.0);
        walk(300);
        assertEquals(List.of("Darcy Abbott: hearthvalley.line.bark.day.grumbler.1"), said);
    }

    @Test
    void theSameCatchphraseWaitsAWeekInTheColony() throws InterruptedException {
        catchphrases = Catchphrases.parse(PHRASES);
        ICitizenData hunter = stage.citizens.get(1);
        stage.personalities.setArchetype(hunter, "grumbler");
        stage.dice(0.0);
        walk(300);
        // A day later the player walks past Hunter: the phrase was said in this colony a day ago, so a plain remark.
        stand(hunter, new BlockPos(0, 0, 4));
        stage.skipTime(24000);
        walk(300);
        assertEquals(List.of("Darcy Abbott: Ogres are like onions.", "Hunter Casey: hearthvalley.line.bark.day.grumbler.1"), said);
    }

    @Test
    void theServerCanTurnThemOff() throws InterruptedException {
        frequency = Barks.Frequency.OFF;
        stage.dice(0.0);
        walk(600);
        assertTrue(said.isEmpty(), "said: " + said);
    }
}
