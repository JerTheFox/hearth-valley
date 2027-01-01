package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenAddedModEvent.CitizenAddedSource;
import me.bytefox.hearthvalley.afterlife.AfterlifeData;
import me.bytefox.hearthvalley.afterlife.Graves;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.calendar.Candles;
import net.minecraft.core.RegistryAccess;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** A colonist who dies and is brought back by the undertaker keeps who they were. */
class AfterlifeScenariosTest {
    private Stage stage;
    private ICitizenData darcy;
    private final List<CitizenCameBack> cameBack = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey");
        darcy = stage.citizens.get(0);
        stage.events.on(CitizenCameBack.class, cameBack::add);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private void dies() {
        stage.afterlife.died(darcy, stage.now());
        stage.citizens.remove(darcy);
        stage.sweep();
    }

    @Test
    void broughtBackWithANewIdTheyGetTheirDataBack() {
        dies();
        assertFalse(stage.afterlife.forgettable(stage.now()).test(Stage.COLONY + ":1"), "dropped at once, before the undertaker could come");
        ICitizenData back = stage.newcomer(12, "Darcy Abbott");
        stage.sweep();
        assertEquals(1, cameBack.size(), "the colonist brought back wasn't recognised");
        assertEquals(Stage.COLONY + ":1", cameBack.get(0).before());
        assertEquals(Stage.COLONY + ":12", cameBack.get(0).after());
        assertTrue(cameBack.get(0).citizen() == back);
        stage.sweep();
        assertEquals(1, cameBack.size(), "brought back twice");
    }

    /** MineColonies gives the one brought back the first free id, and that is their own unless a newcomer has it. */
    @Test
    void broughtBackWithTheirOwnIdTheyAreNoLongerMourned() {
        ICitizenData hunter = stage.citizens.get(1);
        var alex = stage.player.getUUID();
        stage.friendship.change(darcy, alex, 40);
        when(hunter.getPartner()).thenReturn(darcy);
        stage.calendar.next(stage.colony);
        stage.birthdays.setToday(darcy);
        var birthday = stage.birthdays.birthday(darcy);
        dies();
        assertTrue(stage.grief.grieving(hunter), "nobody mourns them");
        assertEquals(List.of("Darcy Abbott"), Candles.departed(stage.calendar, stage.colony));
        when(hunter.getPartner()).thenReturn(null);
        ICitizenData back = stage.newcomer(1, "Darcy Abbott");
        stage.sweep();
        assertEquals(1, cameBack.size(), "the colonist brought back wasn't recognised");
        assertEquals(cameBack.get(0).before(), cameBack.get(0).after());
        assertFalse(stage.grief.grieving(hunter), "mourned though alive");
        assertEquals(List.of(), Candles.departed(stage.calendar, stage.colony), "still among the departed");
        assertEquals(40, stage.friendship.rapport(back, alex));
        assertEquals(birthday, stage.birthdays.birthday(back));
        stage.sweep();
        assertEquals(1, cameBack.size(), "brought back twice");
        stage.skipTime(Graves.KEEP_TICKS);
        stage.sweep();
        assertEquals(40, stage.friendship.rapport(back, alex), "forgotten with the grave");
    }

    @Test
    void nobodyCameBackSoTheirDataGoesAfterAFewDays() {
        dies();
        stage.skipTime(Graves.KEEP_TICKS);
        stage.sweep();
        assertTrue(stage.afterlife.forgettable(stage.now()).test(Stage.COLONY + ":1"), "kept forever");
        stage.newcomer(12, "Darcy Abbott");
        stage.sweep();
        assertTrue(cameBack.isEmpty(), "a late namesake taken for the dead colonist");
    }

    @Test
    void aNewcomerWithAnotherNameIsNotTheDeadColonist() {
        dies();
        stage.newcomer(12, "Rowan Hale");
        stage.sweep();
        assertTrue(cameBack.isEmpty(), "a stranger took the dead colonist's place");
    }

    /** In a big colony every service asks of everyone, all in one tick. */
    @Test
    void eachColonistIsLookedUpOnceHoweverManyServicesAsk() {
        for (int service = 0; service < 5; service++) {
            stage.afterlife.onForget(gone -> assertFalse(gone.test(Stage.COLONY + ":2")));
        }
        clearInvocations(stage.colony.getCitizenManager());
        stage.afterlife.forgetGone(stage.now());
        verify(stage.colony.getCitizenManager(), times(1)).getCivilian(2);
    }

    @Test
    void aLivingColonistIsNeverForgotten() {
        assertFalse(stage.afterlife.forgettable(stage.now()).test(Stage.COLONY + ":2"));
    }

    @Test
    void theirNamesakeKeepsTheirOwnFriendships() {
        ICitizenData twin = stage.newcomer(3, "Darcy Abbott");
        var alex = stage.player.getUUID();
        stage.friendship.change(darcy, alex, 70);
        stage.friendship.change(twin, alex, 10);
        dies();
        assertTrue(cameBack.isEmpty(), "taken for the dead one come back");
        assertEquals(10, stage.friendship.rapport(twin, alex));
        ICitizenData back = stage.resurrected(1, "Darcy Abbott");
        assertEquals(70, stage.friendship.rapport(back, alex));
        assertEquals(10, stage.friendship.rapport(twin, alex));
    }

    /** The undertaker may still bring the dead one back, beside the namesake. */
    @ParameterizedTest
    @CsvSource({"1, false", "1, true", "12, false", "12, true"})
    void aHiredNamesakeStartsAfresh(int id, boolean restarted) {
        var alex = stage.player.getUUID();
        stage.friendship.change(darcy, alex, 70);
        dies();
        ICitizenData hired = stage.arrives(id, "Darcy Abbott", CitizenAddedSource.HIRED);
        stage.friendship.change(hired, alex, 5);
        if (restarted) {
            stage.afterlife.attach(AfterlifeData.factory().deserializer().apply(stage.saved().get(AfterlifeData.NAME), RegistryAccess.EMPTY));
        }
        stage.sweep();
        assertTrue(cameBack.isEmpty(), "taken for the dead one come back");
        assertEquals(5, stage.friendship.rapport(hired, alex));
        ICitizenData back = stage.resurrected(3, "Darcy Abbott");
        assertEquals(1, cameBack.size());
        assertEquals(70, stage.friendship.rapport(back, alex));
        assertEquals(5, stage.friendship.rapport(hired, alex));
    }

    /** At once, and not at the next look round: what comes in between is theirs. */
    @Test
    void whoeverIsHiredInADeadOnesPlaceHasNothingOfTheirs() {
        var alex = stage.player.getUUID();
        stage.friendship.change(darcy, alex, 70);
        dies();
        ICitizenData rowan = stage.arrives(1, "Rowan Hale", CitizenAddedSource.HIRED);
        assertEquals(0, stage.friendship.rapport(rowan, alex));
        stage.friendship.change(rowan, alex, 5);
        stage.sweep();
        assertEquals(5, stage.friendship.rapport(rowan, alex));
    }

    /** MineColonies says so at once: nothing to guess, and no wait for the next look round. */
    @Test
    void theGameSaysWhoCameBack() {
        dies();
        stage.friendship.change(stage.newcomer(1, "Rowan Hale"), stage.player.getUUID(), 5);
        ICitizenData back = stage.resurrected(12, "Darcy Abbott");
        assertEquals(1, cameBack.size());
        assertEquals(Stage.COLONY + ":12", cameBack.get(0).after());
        assertTrue(cameBack.get(0).citizen() == back);
        stage.sweep();
        assertEquals(1, cameBack.size(), "brought back twice");
        stage.afterlife.resurrected(stage.citizens.get(0));
        assertEquals(1, cameBack.size(), "nobody of that name is in a grave");
    }
}
