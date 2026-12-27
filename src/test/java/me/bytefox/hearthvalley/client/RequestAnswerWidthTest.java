package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;

import com.google.gson.JsonObject;
import me.bytefox.hearthvalley.requests.Answer;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

/** An answer to a request stands on one line of MineColonies' button in both languages: a second one would hang out of it. */
class RequestAnswerWidthTest {
    /** The button is 129 wide and leaves about 14 on either side. */
    private static final int ROOM = 100;

    @Test
    void everyAnswerFitsItsButton() throws IOException {
        for (String code : new String[] {"en_us", "ru_ru"}) {
            JsonObject lang = FontWidths.lang(code);
            for (Answer answer : Answer.values()) {
                if (answer == Answer.SHOWN) {
                    continue;
                }
                String key = ((TranslatableContents) answer.words().getContents()).getKey();
                assertNotNull(lang.get(key), code + " " + key);
                int width = FontWidths.width(lang.get(key).getAsString());
                assertTrue(width <= ROOM, code + " " + key + ", " + width + " wide");
            }
        }
    }
}
