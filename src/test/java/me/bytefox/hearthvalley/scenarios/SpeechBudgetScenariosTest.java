package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.voice.Airtime;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A colonist says one thing at a time: a thank-you for a gift doesn't come on top of a catchphrase, and a player
 * walking through a crowd isn't talked at by everyone at once.
 */
class SpeechBudgetScenariosTest {
    private Stage stage;
    private ICitizenData darcy;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey", "Rylee Gray", "Mia Kerr", "Noe Gupta");
        darcy = stage.citizens.get(0);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private long said(String who) {
        return stage.chat.stream().filter(line -> line.startsWith("<" + who + ">")).count();
    }

    @Test
    void aThankYouCallsOffACatchphraseStillBeingTyped() throws Exception {
        stage.speech.remarkLine(darcy, List.of(stage.player), Component.literal("Ogres are like onions."));
        stage.speech.say(darcy, stage.player.getUUID(), "gift.love");
        assertEquals(List.of("Darcy Abbott"), stage.stopped, "nobody sees dots with nothing to come");
        stage.runTicks(600);
        assertEquals(List.of("Darcy Abbott"), stage.stopped);
        assertEquals(1, said("Darcy Abbott"), "only the thank-you: " + stage.chat);
        assertTrue(stage.chat.stream().noneMatch(line -> line.contains("onions")));
    }

    /** A present that brings them to another level: the thanks first, then what that friendship means to them. */
    @Test
    void whatTheyTypeToThePlayerIsNotCalledOffForMore() throws Exception {
        stage.speech.say(darcy, stage.player.getUUID(), "gift.love");
        stage.speech.say(darcy, stage.player.getUUID(), "milestone.friend");
        stage.runTicks(1500);
        assertEquals(2, said("Darcy Abbott"), stage.chat.toString());
    }

    @Test
    void aThankYouWaitsForTheLineOnShowToGo() throws Exception {
        long typed = stage.speech.remarkLine(darcy, List.of(stage.player), Component.literal("Ogres are like onions."));
        stage.runTicks((int) typed + 1);
        assertEquals(1, said("Darcy Abbott"));
        stage.speech.say(darcy, stage.player.getUUID(), "gift.love");
        stage.runTicks(100);
        assertEquals(1, said("Darcy Abbott"), "the catchphrase is still up");
        stage.runTicks(1000);
        assertEquals(2, said("Darcy Abbott"), "then the thank-you: " + stage.chat);
    }

    @Test
    void aBusyColonistLetsARemarkGo() throws Exception {
        stage.speech.say(darcy, stage.player.getUUID(), "gift.love");
        stage.speech.remarkLine(darcy, List.of(stage.player), Component.literal("Ogres are like onions."));
        stage.runTicks(1000);
        assertEquals(1, said("Darcy Abbott"));
    }

    @Test
    void aCrowdDoesntAllTalkAtThePlayerAtOnce() throws Exception {
        stage.citizens.forEach(citizen -> stage.speech.remarkLine(citizen, List.of(stage.player), Component.literal("Nice day.")));
        stage.runTicks(600);
        assertEquals(Airtime.REMARKS, stage.chat.size(), "a few talk together, the rest keep quiet: " + stage.chat);
    }
}
