package me.bytefox.hearthvalley.voice;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

/**
 * The set lines colonists say, as translation keys {@code hearthvalley.line.<occasion>[.<tone>].<voice>.<n>} (a line for
 * anyone has no voice part). Picks one for an occasion, voice and tone, and never the same one twice in a row for the
 * same colonist. Which keys exist is read from the mod's own English file: both languages have the same keys, and
 * each player's client shows the line in their language. A line that sounds different from a woman has a second form
 * beside it in the languages that need one, {@code <key>.f} (Russian: "устал", "устала"); English has none.
 */
public final class LineBook {
    public static final String PREFIX = "hearthvalley.line.";

    /** Ends the key of a line's feminine form. */
    public static final String FEMININE = ".f";

    private final Set<String> keys;
    /** The feminine forms there are, by key, each with the usual line in English. */
    private final Map<String, String> feminine;
    /** The last line each colonist said for each occasion, by {@code citizenKey|occasion}. */
    private final Map<String, String> last = new ConcurrentHashMap<>();

    public LineBook(Set<String> keys) {
        this(keys, Map.of());
    }

    public LineBook(Set<String> keys, Map<String, String> feminine) {
        this.keys = Set.copyOf(keys);
        this.feminine = Map.copyOf(feminine);
    }

    /** The mod's own lines, read once: several books share them, and only what was said last is each book's own. */
    private static final class Bundled {
        static final LineBook LINES = read();
    }

    /** The lines in the mod's own language files: English has every line, Russian the feminine forms. */
    public static LineBook bundled() {
        return new LineBook(Bundled.LINES.keys, Bundled.LINES.feminine);
    }

    private static LineBook read() {
        Map<String, String> english = texts("en_us");
        Map<String, String> feminine = new HashMap<>();
        for (String key : texts("ru_ru").keySet()) {
            if (key.endsWith(FEMININE) && english.containsKey(usual(key))) {
                feminine.put(key, english.get(usual(key)));
            }
        }
        return new LineBook(english.keySet(), feminine);
    }

    private static Map<String, String> texts(String language) {
        Map<String, String> texts = new HashMap<>();
        try (InputStream in = LineBook.class.getResourceAsStream("/assets/" + HearthValley.MODID + "/lang/" + language + ".json")) {
            if (in != null) {
                JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().entrySet().stream()
                        .filter(line -> line.getKey().startsWith(PREFIX)).forEach(line -> texts.put(line.getKey(), line.getValue().getAsString()));
            }
        } catch (IOException | RuntimeException e) {
            HearthValley.LOGGER.warn("Couldn't read the colonists' lines: {}", e.toString());
        }
        return texts;
    }

    /** Whether any voice has lines of its own for exactly this occasion. */
    public boolean has(String occasion) {
        String stem = PREFIX + occasion + ".";
        return keys.stream().anyMatch(key -> key.startsWith(stem));
    }

    /** Whose lines the voice has for the occasion: its own, or those of the character that stands for its family. */
    public Optional<String> speaker(String occasion, Voice voice) {
        return voice.chain().stream().filter(who -> !who.isEmpty() && count(PREFIX + occasion + "." + who + ".") > 0).findFirst();
    }

    /**
     * A line for the occasion: the tone first, then plain, each down the voice's chain; then the occasion's general one
     * ("how.homeless", then "how"); empty if nobody has any.
     */
    public Optional<String> pick(String citizenKey, String occasion, Voice voice, Tone tone, Random random) {
        return find(occasion, voice, tone, (stem, count) -> choose(citizenKey + "|" + occasion, stem, count, random))
                .map(key -> form(key, voice));
    }

    /**
     * The same line for the same seed every time, as {@link #pick} would find it but without minding what was said last:
     * for words that stay put while they are shown (who needs the mayor).
     */
    public Optional<String> fixed(String occasion, Voice voice, Tone tone, long seed) {
        return find(occasion, voice, tone, (stem, count) -> stem + (1 + new Random(seed).nextInt(count))).map(key -> form(key, voice));
    }

    /** The line to send to players: one whose language has no feminine form reads the usual line in English, and
     * a line that has none anywhere is the usual one. */
    public Component words(String key, Object... args) {
        String usual = feminine.get(key);
        if (usual != null) {
            return Component.translatableWithFallback(key, usual, args);
        }
        return Component.translatable(key.endsWith(FEMININE) ? usual(key) : key, args);
    }

    /**
     * A line the client has only the key of (a letter, the Village page), in the player's language: without the feminine
     * form, or if the mod has dropped it since, the usual line.
     */
    public static Component read(String key, Object... args) {
        return key.endsWith(FEMININE) ? Component.translatableWithFallback(key, Language.getInstance().getOrDefault(usual(key)), args)
                : Component.translatable(key, args);
    }

    /** The key of the line as this voice says it. */
    private String form(String key, Voice voice) {
        return voice.female() && feminine.containsKey(key + FEMININE) ? key + FEMININE : key;
    }

    private static String usual(String key) {
        return key.substring(0, key.length() - FEMININE.length());
    }

    private Optional<String> find(String occasion, Voice voice, Tone tone, java.util.function.BiFunction<String, Integer, String> choose) {
        for (String toned : tone.key() == null ? new String[] {occasion} : new String[] {occasion + "." + tone.key(), occasion}) {
            for (String who : voice.chain()) {
                String stem = PREFIX + toned + (who.isEmpty() ? "" : "." + who) + ".";
                int count = count(stem);
                if (count > 0) {
                    return Optional.of(choose.apply(stem, count));
                }
            }
        }
        // "how.homeless" without lines of its own falls back to "how".
        int dot = occasion.lastIndexOf('.');
        return dot > 0 ? find(occasion.substring(0, dot), voice, tone, choose) : Optional.empty();
    }

    private String choose(String speaker, String stem, int count, Random random) {
        String before = last.get(speaker);
        String key = stem + (1 + random.nextInt(count));
        if (count > 1 && key.equals(before)) {
            int n = Integer.parseInt(key.substring(stem.length()));
            key = stem + (n % count + 1);
        }
        last.put(speaker, key);
        return key;
    }

    private int count(String stem) {
        int n = 0;
        while (keys.contains(stem + (n + 1))) {
            n++;
        }
        return n;
    }
}
