package me.bytefox.hearthvalley.needs;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.HearthValley;

/**
 * When a need speaks up, from {@code content/needs.json}.
 *
 * @param requestWaitingDays a colonist waits this many game days for something to work with before saying so,
 *                           a day at least
 */
public record NeedsTable(double requestWaitingDays) {
    public static final String FILE = "needs.json";
    public static final NeedsTable DEFAULT = new NeedsTable(1);

    public static NeedsTable parse(String json) {
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            return new NeedsTable(root.get("requestWaitingDays").getAsDouble());
        } catch (RuntimeException e) {
            HearthValley.LOGGER.warn("{} can't be read, the defaults are used: {}", FILE, e.toString());
            return DEFAULT;
        }
    }
}
