package me.bytefox.hearthvalley.requests;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.content.ContentLibrary;
import me.bytefox.hearthvalley.personality.Archetype;

/**
 * The numbers of requests, from {@code content/requests.json}: how many come, who asks, which kind and difficulty, and
 * what each difficulty gives and takes.
 */
public record RequestTable(Pace pace, Askers askers, Rest rest, Map<Difficulty, Terms> difficulties, Map<RequestKind, Kind> kinds,
                           Map<String, Approach> approaches) {
    public static final String FILE = "requests.json";
    /** The rules this code goes by. */
    static final int FORMAT = 1;

    /**
     * New requests a day: {@code (perPlayer x players + extra) / days}, at most one for every {@code grownUpsPerRequest}
     * grown-ups. Up to {@code players + freeOverPlayers} wait to be taken, each for {@code freeDays} days; a player has
     * up to {@code takenByPlayer} taken.
     */
    public record Pace(int perPlayer, int extra, int days, int grownUpsPerRequest, int freeOverPlayers, int freeDays, int takenByPlayer) {
    }

    /**
     * A colonist asks once in {@code everyDays} days at most, and not a player who let them down for {@code waryDays}.
     * {@code known} of the requests come from those the players know, {@code alone} from the lonely and the new.
     */
    public record Askers(int everyDays, int waryDays, double known, double alone) {
    }

    /** A kind's weight is times {@code fresh} on the day it was asked for and grows evenly to {@code rested} in {@code days}. */
    public record Rest(double fresh, double rested, int days) {
    }

    /** A thing given once in {@code oneIn} requests: instead of the pay or beside it, a good one or an ordinary one. */
    public record Thing(int oneIn, boolean instead, boolean good) {
    }

    /**
     * What a difficulty means: how many are in a bag, days to do it, what doing it, failing it and giving it up change in
     * the friendship, and the reward.
     */
    public record Terms(int bag, int days, int done, int failed, int givenUp, int emeraldsFrom, int emeraldsTo, Thing thing) {
    }

    /** How often a kind comes beside the others, and the difficulties it can have. */
    public record Kind(int weight, Set<Difficulty> difficulties) {
    }

    /** The table; a file for other rules, or one that can't be read, gives way to the mod's own. */
    public static RequestTable parse(String json) {
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (root.has("format") && root.get("format").getAsInt() == FORMAT) {
                return read(root);
            }
            HearthValley.LOGGER.warn("{} is for other rules than this version's, so the mod's own numbers are used. "
                    + "Delete the file to get the new one, then change it again if you like.", FILE);
        } catch (RuntimeException e) {
            HearthValley.LOGGER.warn("{} can't be read, the mod's own numbers are used: {}", FILE, e.toString());
        }
        return read(JsonParser.parseString(ContentLibrary.bundled(FILE)).getAsJsonObject());
    }

    private static RequestTable read(JsonObject root) {
        JsonObject pace = root.getAsJsonObject("pace");
        JsonObject askers = root.getAsJsonObject("askers");
        JsonObject rest = root.getAsJsonObject("rest");
        Map<Difficulty, Terms> difficulties = new EnumMap<>(Difficulty.class);
        for (Difficulty difficulty : Difficulty.values()) {
            difficulties.put(difficulty, terms(root.getAsJsonObject("difficulties").getAsJsonObject(difficulty.id())));
        }
        if (difficulties.values().stream().mapToInt(Terms::bag).sum() == 0) {
            throw new IllegalArgumentException("nothing in the bag");
        }
        Map<RequestKind, Kind> kinds = new EnumMap<>(RequestKind.class);
        for (var entry : root.getAsJsonObject("kinds").entrySet()) {
            JsonObject kind = entry.getValue().getAsJsonObject();
            Set<Difficulty> can = EnumSet.noneOf(Difficulty.class);
            kind.getAsJsonArray("difficulties").forEach(id -> can.add(Difficulty.valueOf(id.getAsString().toUpperCase(Locale.ROOT))));
            kinds.put(RequestKind.valueOf(entry.getKey().toUpperCase(Locale.ROOT)), new Kind(number(kind, "weight", 0), Set.copyOf(can)));
        }
        Map<String, Approach> approaches = new HashMap<>();
        for (Approach approach : Approach.values()) {
            root.getAsJsonObject("approaches").getAsJsonArray(approach.id()).forEach(character -> approaches.put(character.getAsString(), approach));
        }
        return new RequestTable(
                new Pace(number(pace, "perPlayer", 0), number(pace, "extra", 0), number(pace, "days", 1), number(pace, "grownUpsPerRequest", 1),
                        number(pace, "freeOverPlayers", 0), number(pace, "freeDays", 1), number(pace, "takenByPlayer", 1)),
                new Askers(number(askers, "everyDays", 1), number(askers, "waryDays", 0), part(askers, "known"), part(askers, "alone")),
                new Rest(positive(rest, "fresh"), positive(rest, "rested"), number(rest, "days", 1)),
                Map.copyOf(difficulties), Map.copyOf(kinds), Map.copyOf(approaches));
    }

    private static Terms terms(JsonObject terms) {
        JsonArray emeralds = terms.getAsJsonArray("emeralds");
        int from = emeralds.get(0).getAsInt();
        int to = emeralds.get(1).getAsInt();
        if (from < 0 || to < from) {
            throw new IllegalArgumentException("emeralds from " + from + " to " + to);
        }
        JsonObject thing = terms.getAsJsonObject("thing");
        return new Terms(number(terms, "bag", 0), number(terms, "days", 1), terms.get("done").getAsInt(), terms.get("failed").getAsInt(),
                terms.get("givenUp").getAsInt(), from, to,
                new Thing(number(thing, "oneIn", 1), thing.get("instead").getAsBoolean(), thing.get("good").getAsBoolean()));
    }

    private static int number(JsonObject part, String name, int least) {
        int number = part.get(name).getAsInt();
        if (number < least) {
            throw new IllegalArgumentException(name + " is " + number + ", less than " + least);
        }
        return number;
    }

    private static double part(JsonObject part, String name) {
        double number = part.get(name).getAsDouble();
        if (!(number >= 0 && number <= 1)) {
            throw new IllegalArgumentException(name + " is " + number + ", not from 0 to 1");
        }
        return number;
    }

    private static double positive(JsonObject part, String name) {
        double number = part.get(name).getAsDouble();
        if (!(number > 0)) {
            throw new IllegalArgumentException(name + " is " + number + ", not above 0");
        }
        return number;
    }

    /** New requests a day in a colony of this many grown-ups with this many players there today. */
    public double perDay(int players, int grownUps) {
        return players <= 0 ? 0 : Math.min((double) (pace.perPlayer() * players + pace.extra()) / pace.days(),
                (double) Math.max(0, grownUps) / pace.grownUpsPerRequest());
    }

    /** How many requests may wait at once for someone to take them. */
    public int freeAtOnce(int players) {
        return players + pace.freeOverPlayers();
    }

    /** Whether a request that came on day {@code asked} and that nobody took is gone by {@code today}. */
    public boolean gone(long asked, long today) {
        return today - asked >= pace.freeDays();
    }

    /** Whether a player with this many requests taken may take another. */
    public boolean mayTake(int taken) {
        return taken < pace.takenByPlayer();
    }

    /** A kind's weight so many days after it was last asked for. */
    double weight(RequestKind kind, long daysSince) {
        double rested = Math.max(0, Math.min(1, (double) daysSince / rest.days()));
        return kinds.get(kind).weight() * (rest.fresh() + (rest.rested() - rest.fresh()) * rested);
    }

    /** The way to talk somebody of this character into making up; one the file doesn't name goes by its family. */
    public Approach approach(Archetype character) {
        Approach own = approaches.get(character.id());
        return own != null ? own : approaches.getOrDefault(character.family(), Approach.CALM);
    }

    /** Whether the kind comes at all, and with this difficulty. */
    boolean has(RequestKind kind, Difficulty difficulty) {
        Kind settings = kinds.get(kind);
        return settings != null && settings.weight() > 0 && settings.difficulties().contains(difficulty);
    }
}
