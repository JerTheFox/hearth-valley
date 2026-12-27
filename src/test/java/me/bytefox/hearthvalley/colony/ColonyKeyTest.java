package me.bytefox.hearthvalley.colony;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class ColonyKeyTest {
    @Test
    void itsTextHasNoColonAndReadsBack() {
        assertEquals("1@minecraft/overworld", new ColonyKey(1, Level.OVERWORLD).toString());
        ColonyKey far = new ColonyKey(12, ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse("allthemodium:worlds/the_other")));
        assertEquals("12@allthemodium/worlds/the_other", far.toString());
        assertEquals(far, ColonyKey.parse(far.toString()));
        assertNotEquals(new ColonyKey(1, Level.NETHER), new ColonyKey(1, Level.OVERWORLD));
    }

    @Test
    void whatIsRolledForAColonistDoesNotKnowTheDimension() {
        assertEquals("1:12", Citizens.seed("1@minecraft/overworld:12"));
        assertEquals("1:12:15", Citizens.seed("1@minecraft/the_nether:12:15"));
        assertEquals("1:12", Citizens.seed("1:12"));
    }
}
