package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import javax.imageio.ImageIO;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.gifts.GiftMenu;

/** How wide words are on the screen, by the game's own font: no game window needed. */
final class FontWidths {
    /** The advance of each letter, read from the game's own font as the game reads it. */
    private static final Map<Integer, Integer> ADVANCES = new HashMap<>(Map.of((int) ' ', 4));

    static {
        try {
            readTheFont();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private FontWidths() {
    }

    private static void readTheFont() throws IOException {
        for (var provider : json("/assets/minecraft/font/include/default.json").getAsJsonArray("providers")) {
            JsonObject font = provider.getAsJsonObject();
            if (!font.get("type").getAsString().equals("bitmap")) {
                continue;
            }
            BufferedImage image;
            try (InputStream in = open("/assets/minecraft/textures/" + font.get("file").getAsString().replace("minecraft:", ""))) {
                image = ImageIO.read(in);
            }
            var rows = font.getAsJsonArray("chars");
            int height = image.getHeight() / rows.size();
            float scale = (font.has("height") ? font.get("height").getAsInt() : 8) / (float) height;
            for (int row = 0; row < rows.size(); row++) {
                int[] letters = rows.get(row).getAsString().codePoints().toArray();
                int width = image.getWidth() / letters.length;
                for (int column = 0; column < letters.length; column++) {
                    int right = width;
                    while (right > 0 && blank(image, column * width + right - 1, row * height, height)) {
                        right--;
                    }
                    if (letters[column] != 0) {
                        ADVANCES.putIfAbsent(letters[column], (int) (0.5 + right * scale) + 1);
                    }
                }
            }
        }
    }

    private static boolean blank(BufferedImage image, int x, int top, int height) {
        for (int y = top; y < top + height; y++) {
            if (image.getRGB(x, y) >>> 24 != 0) {
                return false;
            }
        }
        return true;
    }

    private static InputStream open(String path) {
        InputStream in = GiftMenu.class.getResourceAsStream(path);
        if (in == null) {
            in = net.minecraft.SharedConstants.class.getResourceAsStream(path);
        }
        assertNotNull(in, path);
        return in;
    }

    static JsonObject lang(String code) throws IOException {
        return json("/assets/hearthvalley/lang/" + code + ".json");
    }

    private static JsonObject json(String path) throws IOException {
        try (var reader = new InputStreamReader(open(path), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    static int width(String text) {
        return text.codePoints().map(letter -> {
            assertTrue(ADVANCES.containsKey(letter), "no such letter in the font: " + Character.toString(letter));
            return ADVANCES.get(letter);
        }).sum();
    }
}
