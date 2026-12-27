package me.bytefox.hearthvalley.colony;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class CitizensTest {
    private static final UUID PLAYER = new UUID(1, 2);

    @Test
    void movingAColonistTakesTheirKeysAndThoseThatStartWithThem() {
        Map<String, String> data = new HashMap<>(Map.of("1:5", "character", "1:5:alex", "friendship with Alex",
                "1:50", "someone else", "2:5", "another colony"));
        assertTrue(Citizens.move(data, "1:5", "1:12"));
        assertEquals(Map.of("1:12", "character", "1:12:alex", "friendship with Alex", "1:50", "someone else",
                "2:5", "another colony"), data);
        assertFalse(Citizens.move(data, "1:7", "1:13"), "nothing of a colonist we don't know");
    }

    @Test
    void keysAreWrittenAsTheWorldsFilesHaveThem() {
        ColonyKey colony = new ColonyKey(1, Level.NETHER);
        String citizen = Citizens.key(colony, 12);
        String withPlayer = Citizens.key(citizen, PLAYER);
        assertEquals("1@minecraft/the_nether:12", citizen);
        assertEquals("1@minecraft/the_nether:12:" + PLAYER, withPlayer);
        assertEquals("1@minecraft/the_nether:3:12", Citizens.Pair.of(colony, 12, 3).toString());
        assertEquals("1@minecraft/the_nether:-2", Citizens.key(colony, -2), "one parked in the graveyard");

        assertEquals(citizen, Citizens.citizenOf(withPlayer));
        assertEquals(PLAYER.toString(), Citizens.playerOf(withPlayer));
        assertEquals("1@minecraft/the_nether", Citizens.colonyOf(withPlayer));
        assertEquals("1@minecraft/the_nether:" + PLAYER, Citizens.withoutCitizen(withPlayer));
        assertEquals(12, Citizens.numberOf(citizen));
        assertEquals(-2, Citizens.numberOf(Citizens.key(colony, -2)));
        Citizens.Pair pair = Citizens.Pair.parse("1@minecraft/the_nether:3:12");
        assertEquals(Citizens.Pair.of(colony, 3, 12), pair);
        assertEquals("1@minecraft/the_nether:3", pair.firstKey());
        assertEquals(citizen, pair.secondKey());
    }

    @Test
    void aKeyIsOfItsOwnColonyColonistAndPlayerOnly() {
        ColonyKey colony = new ColonyKey(1, Level.OVERWORLD);
        assertTrue(Citizens.isIn("1@minecraft/overworld:5", colony));
        assertFalse(Citizens.isIn("11@minecraft/overworld:5", colony));
        assertFalse(Citizens.isIn("1@minecraft/the_nether:5", colony));
        assertTrue(Citizens.isFor("1:5:" + PLAYER, PLAYER));
        assertFalse(Citizens.isFor("1:5", PLAYER));
        assertTrue(Citizens.isAbout("1:5", "1:5") && Citizens.isAbout("1:5:x", "1:5"));
        assertFalse(Citizens.isAbout("1:50", "1:5"));
        assertEquals("1:50", Citizens.moved("1:50", "1:5", "1:12"));
        assertEquals("1@minecraft/overworld:5:x", Citizens.inColony("1:5:x", colony), "a key of 0.1");
    }
}
