package me.bytefox.hearthvalley;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.requests.Payment;
import me.bytefox.hearthvalley.voice.Barks;
import me.bytefox.hearthvalley.voice.ChatCopy;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.neoforged.neoforge.common.TranslatableEnum;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** The buttons of the settings' window say their values in the player's language, not as the config file has them. */
class SettingNamesTest {
    static Stream<Arguments> values() {
        return Stream.of(Stream.of(Barks.Frequency.values()).map(one -> Arguments.of("barks", one)),
                Stream.of(Payment.Currency.values()).map(one -> Arguments.of("currency", one)),
                Stream.of(ChatCopy.values()).map(one -> Arguments.of("chatCopy", one))).flatMap(one -> one);
    }

    @ParameterizedTest
    @MethodSource("values")
    void aValueHasItsOwnWords(String setting, Enum<?> value) {
        var name = assertInstanceOf(TranslatableEnum.class, value).getTranslatedName();
        var words = assertInstanceOf(TranslatableContents.class, name.getContents());
        assertEquals("hearthvalley.configuration." + setting + "." + value.name().toLowerCase(Locale.ROOT), words.getKey());
        assertEquals(value.name(), words.getFallback(), "as in the config file where a language has no word for it");
    }

    @ParameterizedTest
    @MethodSource("values")
    void bothLanguagesHaveItAndTheTooltipSpeaksOfItSo(String setting, Enum<?> value) {
        String key = "hearthvalley.configuration." + setting;
        for (String code : List.of("en_us", "ru_ru")) {
            var lang = JsonParser.parseReader(new InputStreamReader(SettingNamesTest.class.getResourceAsStream("/assets/hearthvalley/lang/" + code + ".json"),
                    StandardCharsets.UTF_8)).getAsJsonObject();
            assertTrue(lang.has(key + "." + value.name().toLowerCase(Locale.ROOT)), code + " has no word for " + value);
            assertFalse(lang.get(key + ".tooltip").getAsString().contains(value.name()), code + " tooltip says " + value);
        }
    }
}
