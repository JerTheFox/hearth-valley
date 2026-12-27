package me.bytefox.hearthvalley.feed;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.api.FeedEntry;

/**
 * The kinds of news the mod has words for, and how many names each needs: read from its own English file, as both
 * languages have the same keys. An entry of another kind (a newer mod wrote it) stays in the feed untold.
 */
public final class FeedKinds {
    private static final String PREFIX = "hearthvalley.feed.";
    private static final Pattern NAME = Pattern.compile("%(?:(\\d+)\\$)?s");
    private static final Map<String, Integer> NAMES = read();

    private FeedKinds() {
    }

    /** Whether players can be told the entry: the mod knows its kind, and no name is missing. */
    public static boolean tellable(FeedEntry entry) {
        Integer names = NAMES.get(entry.kind());
        return names != null && entry.names().size() >= names;
    }

    private static Map<String, Integer> read() {
        Map<String, Integer> kinds = new HashMap<>();
        try (InputStream in = FeedKinds.class.getResourceAsStream("/assets/" + HearthValley.MODID + "/lang/en_us.json")) {
            JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().entrySet().stream()
                    .filter(line -> line.getKey().startsWith(PREFIX))
                    .forEach(line -> kinds.put(line.getKey().substring(PREFIX.length()), names(line.getValue().getAsString())));
        } catch (IOException | RuntimeException e) {
            HearthValley.LOGGER.warn("Couldn't read the kinds of news: {}", e.toString());
        }
        return Map.copyOf(kinds);
    }

    private static int names(String words) {
        int most = 0;
        int next = 0;
        for (Matcher name = NAME.matcher(words); name.find(); ) {
            most = Math.max(most, name.group(1) == null ? ++next : Integer.parseInt(name.group(1)));
        }
        return most;
    }
}
