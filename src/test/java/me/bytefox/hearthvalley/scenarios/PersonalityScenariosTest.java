package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.afterlife.Graves;
import me.bytefox.hearthvalley.personality.PersonalityData;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Every colonist has a character of their own, kept with the world and through death and back. */
class PersonalityScenariosTest {
    private Stage stage;
    private ICitizenData darcy;

    @BeforeEach
    void setUp() throws Exception {
        stage = new Stage("Darcy Abbott", "Hunter Casey");
        darcy = stage.citizens.get(0);
    }

    @AfterEach
    void tearDown() {
        stage.close();
    }

    @Test
    void aColonistGetsACharacterOnceAndKeepsIt() {
        String first = stage.personalities.archetype(darcy).id();
        for (int i = 0; i < 20; i++) {
            assertEquals(first, stage.personalities.archetype(darcy).id());
        }
    }

    @Test
    void theCharacterIsSavedWithTheWorld() {
        String character = stage.personalities.archetype(darcy).id();
        CompoundTag saved = stage.personalityData.save(new CompoundTag(), null);
        PersonalityData loaded = PersonalityData.factory().deserializer().apply(saved, null);
        assertEquals(character, loaded.get(Stage.COLONY + ":1"));
    }

    @Test
    void broughtBackFromTheDeadTheyKeepTheirCharacter() {
        String character = stage.personalities.archetype(darcy).id();
        stage.afterlife.died(darcy, stage.now());
        stage.citizens.remove(darcy);
        ICitizenData back = stage.newcomer(12, "Darcy Abbott");
        stage.sweep();
        assertEquals(character, stage.personalityData.get(Stage.COLONY + ":12"));
        assertEquals(character, stage.personalities.archetype(back).id());
    }

    @Test
    void aColonistGoneForGoodIsForgotten() {
        assertNotNull(stage.personalities.archetype(darcy));
        stage.afterlife.died(darcy, stage.now());
        stage.citizens.remove(darcy);
        stage.skipTime(Graves.KEEP_TICKS);
        stage.sweep();
        assertNull(stage.personalityData.get(Stage.COLONY + ":1"));
    }
}
