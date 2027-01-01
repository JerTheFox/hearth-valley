package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.bonus.ColonyLife;
import me.bytefox.hearthvalley.bonus.Effect;
import me.bytefox.hearthvalley.village.CohesionTable.Outcomes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A colony below 40 works slower: everyone in it walks and learns a little worse until it is together again. */
class LowCohesionScenariosTest {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "colony_life");

    private Stage stage;
    private AttributeInstance speed;
    private AttributeInstance most;

    @BeforeEach
    void setUp() throws Exception {
        String[] names = new String[20];
        for (int i = 0; i < names.length; i++) {
            names[i] = "C" + i + " X";
        }
        stage = new Stage(names);
        stage.job(who(1), "knight");
        body();
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    private ICitizenData who(int id) {
        return stage.citizens.get(id - 1);
    }

    /** The guard loads with a new body, as after a restart. */
    private void body() {
        speed = new AttributeInstance(Attributes.MOVEMENT_SPEED, changed -> {
        });
        speed.setBaseValue(1);
        most = new AttributeInstance(Attributes.MAX_HEALTH, changed -> {
        });
        most.setBaseValue(20);
        AbstractEntityCitizen body = mock(AbstractEntityCitizen.class);
        when(body.getAttribute(any())).thenAnswer(call -> call.getArgument(0) == Attributes.MAX_HEALTH ? most : speed);
        when(body.getMaxHealth()).thenReturn(20f);
        when(body.getHealth()).thenReturn(20f);
        when(who(1).getEntity()).thenReturn(Optional.of(body));
    }

    /** Nobody answered any request: 40, as low as it gets when nobody has a grudge and nothing failed. */
    private void at40() {
        stage.cohesion.requests(colony -> new Outcomes(0, 10, 0, 10));
        grudge(0);
        assertEquals(40, stage.cohesion.score(stage.colony).value());
    }

    /** Half of the requests failed and one of the twenty has a grudge. */
    private void at37() {
        stage.cohesion.requests(colony -> new Outcomes(0, 5, 5, 10));
        grudge(-30);
        assertEquals(37, stage.cohesion.score(stage.colony).value());
    }

    private void grudge(int rapport) {
        stage.friendship.change(who(2), stage.player.getUUID(), rapport - stage.friendship.rapport(who(2), stage.player.getUUID()));
    }

    /** The mod looks at the colony, as it does every ten seconds. */
    private void look() {
        stage.life.tick(mock(MinecraftServer.class));
    }

    private double faster() {
        AttributeModifier now = speed.getModifier(ID);
        return now == null ? 0 : now.amount();
    }

    @Test
    void theColonyIsSlowerBelow40AndAsUsualAt40() {
        at40();
        look();
        assertNull(speed.getModifier(ID));
        at37();
        look();
        assertEquals(-0.03, faster(), 1e-9);
        assertNull(most.getModifier(ID), "a guard is as healthy as ever");
        assertEquals(-0.05, stage.life.colonist(who(1), stage.life.effect(stage.colony)).xp(), 1e-9);
        at40();
        look();
        assertNull(speed.getModifier(ID), "together again, as before");
    }

    @Test
    void theServerTurnsItOffWithTheBonuses() {
        at37();
        look();
        assertEquals(-0.03, faster(), 1e-9);
        stage.bonuses = new ColonyLife.Settings(true, 2);
        look();
        assertEquals(-0.06, faster(), 1e-9);
        for (ColonyLife.Settings none : new ColonyLife.Settings[] {new ColonyLife.Settings(true, 0), new ColonyLife.Settings(false, 1)}) {
            stage.bonuses = ColonyLife.Settings.DEFAULT;
            look();
            assertEquals(-0.03, faster(), 1e-9);
            stage.bonuses = none;
            look();
            assertNull(speed.getModifier(ID), none.toString());
        }
    }

    @Test
    void aColonistLoadedAgainIsSlowedOnce() {
        at37();
        look();
        look();
        assertEquals(1, speed.getModifiers().size());
        body();
        look();
        assertEquals(1, speed.getModifiers().size());
        assertEquals(-0.03, faster(), 1e-9);
        at40();
        body();
        look();
        assertEquals(0, speed.getModifiers().size());
    }

    /** A friend's own share and the title of the year stay theirs, less what the whole colony loses. */
    @Test
    void friendsAndMastersLoseNoMoreThanTheOthers() {
        at37();
        Effect colony = stage.life.effect(stage.colony);
        stage.friendship.change(who(1), stage.player.getUUID(), 100);
        Effect friend = stage.life.colonist(who(1), colony);
        assertEquals(0.03, friend.walk(), 1e-9);
        assertEquals(0.15, friend.xp(), 1e-9);
        stage.life.titles(citizen -> 0.15, citizen -> 0);
        assertEquals(0.30, stage.life.colonist(who(1), colony).xp(), 1e-9);
    }
}
