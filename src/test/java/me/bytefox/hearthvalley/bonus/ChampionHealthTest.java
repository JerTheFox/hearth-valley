package me.bytefox.hearthvalley.bonus;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.Set;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.jobs.IJob;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.research.Research;
import me.bytefox.hearthvalley.village.Cohesion;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The Champion of the Year's health on the body itself: one modifier with the colony's own share in it, never two. */
class ChampionHealthTest {
    private final ICitizenData citizen = mock(ICitizenData.class, RETURNS_DEEP_STUBS);
    private ColonyLife life;
    private AttributeInstance most;
    private float health;
    private double title = Bonuses.CHAMPION_HEALTH;

    @BeforeEach
    void setUp() {
        start();
        body();
        serves(true);
    }

    /** The mod as the server starts: nothing is remembered. */
    private void start() {
        life = new ColonyLife(mock(Cohesion.class), mock(Research.class), mock(FriendshipService.class), () -> ColonyLife.Settings.DEFAULT);
        life.titles(one -> 0, one -> title);
    }

    /** The colonist loads: a new body without the modifiers of the old one. */
    private void body() {
        most = new AttributeInstance(Attributes.MAX_HEALTH, changed -> {
        });
        most.setBaseValue(20);
        AbstractEntityCitizen body = mock(AbstractEntityCitizen.class);
        when(body.getAttribute(any())).thenAnswer(call -> call.getArgument(0) == Attributes.MAX_HEALTH ? most : null);
        when(body.getMaxHealth()).thenAnswer(call -> (float) most.getValue());
        when(body.getHealth()).thenAnswer(call -> health);
        doAnswer(call -> health = call.getArgument(0)).when(body).setHealth(anyFloat());
        when(citizen.getEntity()).thenReturn(Optional.of(body));
    }

    private void serves(boolean guard) {
        IJob<?> job = mock(IJob.class);
        when(job.isGuard()).thenReturn(guard);
        org.mockito.Mockito.doReturn(job).when(citizen).getJob();
    }

    private void look(double colony) {
        life.apply(citizen, life.colonist(citizen, new Effect(0, 0, colony), Set.of()));
    }

    private void has(double health, int modifiers) {
        assertEquals(health, most.getValue(), 1e-6);
        assertEquals(modifiers, most.getModifiers().size());
    }

    @Test
    void lookedAtAgainAndAgainItIsStillOne() {
        for (int time = 0; time < 5; time++) {
            look(0);
        }
        has(22, 1);
        assertNotNull(most.getModifier(ColonyLife.ID));
        assertTrue(most.getModifiers().stream().noneMatch(one -> !one.id().equals(ColonyLife.ID)));
    }

    @Test
    void withTheColonysShareItIsOneOfTwentyPerCent() {
        look(0.10);
        has(24, 1);
    }

    @Test
    void aRestartOrAColonistLoadedAgainDoesntAddASecond() {
        look(0);
        start();
        look(0);
        has(22, 1);
        body();
        look(0);
        has(22, 1);
    }

    @Test
    void wonAgainItIsTheSame() {
        look(0);
        title = 0;
        look(0);
        title = Bonuses.CHAMPION_HEALTH;
        look(0);
        has(22, 1);
    }

    @Test
    void goneWithTheGuardAndBackWithIt() {
        look(0);
        health = 22;
        serves(false);
        look(0);
        has(20, 0);
        assertEquals(20, health, "no more than there can be");
        serves(true);
        look(0);
        has(22, 1);
    }

    /** The year is over, or the title is lost: {@link me.bytefox.hearthvalley.calendar.Honors} has none for them. */
    @Test
    void goneWithTheTitleDownToTheColonysOwn() {
        look(0.05);
        has(23, 1);
        health = 23;
        title = 0;
        look(0.05);
        has(21, 1);
        assertEquals(21, health);
        look(0);
        has(20, 0);
        assertEquals(20, health);
    }

    @Test
    void theWoundedStayAsWoundedAsTheyWere() {
        look(0);
        health = 7;
        title = 0;
        look(0);
        assertEquals(7, health);
    }
}
