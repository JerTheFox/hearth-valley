package me.bytefox.hearthvalley;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.toml.TomlParser;
import org.junit.jupiter.api.Test;

/** A server's settings file from an older version of the mod. */
class ServerSettingsTest {
    @Test
    void aSettingTheModNoLongerHasIsDroppedAndTheOthersStay() {
        CommentedConfig old = new TomlParser().parse("""
                barks = "RARE"
                bonuses = false
                bonusStrength = 0.5
                penalties = true
                care = false
                calendar = true
                letters = false
                holidays = false
                """);
        ServerSettings.SPEC.correct(old);
        assertFalse(old.contains("penalties"));
        assertEquals("RARE", String.valueOf(old.<Object>get("barks")));
        assertEquals(false, old.get("bonuses"));
        assertEquals(0.5, old.<Double>get("bonusStrength"));
        assertEquals(false, old.get("care"));
        assertEquals(false, old.get("letters"));
        assertEquals(false, old.get("holidays"));
        assertTrue(ServerSettings.SPEC.isCorrect(old));
    }
}
