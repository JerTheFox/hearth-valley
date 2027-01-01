package me.bytefox.hearthvalley;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import me.bytefox.hearthvalley.content.ContentLibrary;
import me.bytefox.hearthvalley.personality.Archetype;
import me.bytefox.hearthvalley.personality.Archetypes;
import me.bytefox.hearthvalley.voice.LineBook;
import org.junit.jupiter.api.Test;

/** Both languages have the same keys, and every character has a name and an album line in each. */
class LangTest {
    private static final Pattern PUT = Pattern.compile("%(?:(\\d+\\$))?[sd]");
    private static final Pattern WORD = Pattern.compile("[A-Za-z][A-Za-z0-9_]*");
    /** About two colonists, or the player's own words to one. */
    private static final Set<String> TWO_OF_THEM = Set.of("hearthvalley.help.people.grief", "hearthvalley.help.people.friendship",
            "hearthvalley.help.start.meet", "hearthvalley.chronicle.past.best_friend", "hearthvalley.help.chronicle.name");
    /** The Russian name of a film. */
    private static final Set<String> QUOTED = Set.of("advancements.hearthvalley.friend_letter.title");
    /** Letters of old worlds still name Year's End. */
    private static final Set<String> KEPT = Set.of("hearthvalley.holiday.year_end");

    private static JsonObject lang(String code) {
        var in = LangTest.class.getResourceAsStream("/assets/hearthvalley/lang/" + code + ".json");
        return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    @Test
    void englishAndRussianHaveTheSameKeys() {
        Set<String> english = lang("en_us").keySet();
        Set<String> russian = new HashSet<>(lang("ru_ru").keySet());
        // Only Russian has words that differ by who speaks: LineCoverageTest.
        russian.removeIf(key -> key.endsWith(LineBook.FEMININE));
        assertEquals(english, russian);
    }

    /** What is put into the words is the same in both, in whatever order: a missing one goes unseen, one too many is shown as it is. */
    @Test
    void bothLanguagesPutInTheSame() {
        JsonObject english = lang("en_us");
        JsonObject russian = lang("ru_ru");
        for (String key : english.keySet()) {
            if (!key.startsWith("hearthvalley.line.")) {
                assertEquals(put(english.get(key).getAsString()), put(russian.get(key).getAsString()), key);
            }
        }
    }

    /** Russian window texts say "ty" to the player; a colonist's words are their own business. */
    @Test
    void windowTextsAreNotFormal() {
        Pattern formal = Pattern.compile("(?iu)(?<!\\p{L})(вы|вас|вам|вами|ваш\\p{L}*|\\p{L}+(?:йте|ите)(?:сь)?)(?!\\p{L})");
        JsonObject russian = lang("ru_ru");
        for (String key : russian.keySet()) {
            if (!key.startsWith("hearthvalley.line.") && !TWO_OF_THEM.contains(key) && !QUOTED.contains(key)) {
                Matcher found = formal.matcher(russian.get(key).getAsString());
                assertFalse(found.find(), () -> key + ": " + found.group());
            }
        }
    }

    /** Every part of a key is written somewhere in the mod: words left behind by a removed feature are found here. */
    @Test
    void noWordsAreLeftBehind() throws IOException {
        // MineColonies adds the word for a research effect itself.
        Set<String> written = new HashSet<>(Set.of("description"));
        for (String root : List.of("java", "resources/data", "resources/defaults")) {
            try (var files = Files.walk(Path.of(System.getProperty("hearthvalley.source"), root))) {
                for (Path file : files.filter(Files::isRegularFile).filter(file -> file.toString().matches(".*\\.(java|json)")).toList()) {
                    String text = Files.readString(file);
                    WORD.matcher(text).results().forEach(word -> written.add(word.group().toLowerCase(Locale.ROOT)));
                    // The data's own names: research, blocks.
                    written.add(file.getFileName().toString().replaceFirst("\\..*", ""));
                }
            }
        }
        List<String> left = lang("en_us").keySet().stream().filter(key -> !key.startsWith("hearthvalley.line.") && !KEPT.contains(key))
                .filter(key -> !Arrays.stream(key.split("\\.")).allMatch(part -> part.matches("\\d+") || written.contains(part.toLowerCase(Locale.ROOT)))).toList();
        assertEquals(List.of(), left);
    }

    private static List<String> put(String words) {
        int[] next = {0};
        return PUT.matcher(words).results().map(one -> one.group(1) == null ? ++next[0] + "$" : one.group(1)).distinct().sorted().toList();
    }

    /** The later of two would silently take the place of the other. */
    @Test
    void noKeyIsWrittenTwice() throws IOException {
        for (String code : List.of("en_us", "ru_ru")) {
            Set<String> seen = new HashSet<>();
            try (var in = new JsonReader(new InputStreamReader(LangTest.class.getResourceAsStream("/assets/hearthvalley/lang/" + code + ".json"),
                    StandardCharsets.UTF_8))) {
                in.beginObject();
                while (in.hasNext()) {
                    String key = in.nextName();
                    assertTrue(seen.add(key), code + " has twice " + key);
                    in.skipValue();
                }
            }
        }
    }

    @Test
    void everyCharacterHasANameAndAnAlbumLine() {
        List<Archetype> archetypes = Archetypes.parse(ContentLibrary.bundled(Archetypes.FILE));
        for (String code : List.of("en_us", "ru_ru")) {
            JsonObject lang = lang(code);
            for (Archetype archetype : archetypes) {
                String key = "hearthvalley.character." + archetype.id();
                assertTrue(lang.has(key) && lang.has(key + ".album"), code + " lacks " + key);
            }
        }
    }
}
