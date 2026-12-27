package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;

import com.google.gson.JsonObject;
import me.bytefox.hearthvalley.gifts.GiftMenu;
import org.junit.jupiter.api.Test;

/** The gift window is as wide as the player's inventory: its words have to fit there in both languages. */
class GiftScreenWidthTest {
    private static final int WINDOW = 176;
    private static final int MARGIN = 8;

    @Test
    void theLineUnderTheHeaderFits() throws IOException {
        for (String code : List.of("en_us", "ru_ru")) {
            JsonObject lang = FontWidths.lang(code);
            for (String key : List.of("hearthvalley.gift.birthday", "hearthvalley.gift.week")) {
                String text = lang.get(key).getAsString().replace("%s", "2");
                assertTrue(FontWidths.width(text) <= WINDOW - 2 * MARGIN, code + ", " + FontWidths.width(text) + " wide: " + text);
            }
        }
    }

    @Test
    void theButtonsFit() throws IOException {
        for (String code : List.of("en_us", "ru_ru")) {
            JsonObject lang = FontWidths.lang(code);
            // As the window lays them out: right of the slot, each as wide as its word.
            int right = GiftMenu.GIFT_X + 26 + 4;
            for (String key : List.of("hearthvalley.gift.give", "hearthvalley.gift.cancel")) {
                right += Math.max(46, FontWidths.width(lang.get(key).getAsString()) + 14);
            }
            // The frame of the last slot below is a pixel past the margin.
            assertTrue(right <= WINDOW - MARGIN + 1, code + ": the buttons end at " + right);
        }
    }
}
