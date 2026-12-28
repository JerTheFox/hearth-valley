package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.book.Handover;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

/** How to talk to people is said with the click that does it in this player's game. */
class TalkHintTest {
    private static String said(String language, boolean plainClick) {
        JsonObject lang = JsonParser.parseReader(new InputStreamReader(
                TalkHintTest.class.getResourceAsStream("/assets/hearthvalley/lang/" + language + ".json"), StandardCharsets.UTF_8)).getAsJsonObject();
        var words = (TranslatableContents) TalkHint.said(Handover.talk(), plainClick).getContents();
        var click = (TranslatableContents) ((Component) words.getArgs()[0]).getContents();
        return lang.get(words.getKey()).getAsString().replace("%s", lang.get(click.getKey()).getAsString());
    }

    @Test
    void namesTheClickOfThePlayersOwnSetting() {
        assertEquals("Чтобы поговорить с жителем, нажми на него Shift + ПКМ. Справка по остальному моду — в книге по знаку «?» вверху справа.",
                said("ru_ru", false));
        assertEquals("Чтобы поговорить с жителем, нажми на него ПКМ. Справка по остальному моду — в книге по знаку «?» вверху справа.",
                said("ru_ru", true));
        assertEquals("To talk to a citizen: Shift + right-click. Help with the rest of the mod is in the book, under the \"?\" in the top right corner.",
                said("en_us", false));
        assertEquals("To talk to a citizen: right-click. Help with the rest of the mod is in the book, under the \"?\" in the top right corner.",
                said("en_us", true));
    }

    @Test
    void anyOtherLineStaysAsItIs() {
        Component book = Component.translatable("hearthvalley.book.given", "Darcy Abbott");
        assertSame(book, TalkHint.said(book, true));
        Component typed = Component.literal("hearthvalley.book.talk");
        assertSame(typed, TalkHint.said(typed, true));
    }
}
