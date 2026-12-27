package me.bytefox.hearthvalley.village;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.HearthValley;

/**
 * How cohesion is weighed, from {@code content/cohesion.json}: where it starts, what each part adds or takes at most and
 * when it does so in full, and the bands its words come from.
 */
public record CohesionTable(int base, Fondness fondness, Talks talks, Friends friends, Requests requests, Grudges grudges,
                            Bands bands) {
    public static final String FILE = "cohesion.json";
    /** The formula this code weighs by; 0.4.0 had another one, whose files don't say. */
    static final int FORMAT = 2;

    /** How fond the {@code circle} colonists closest to the mayors are of them: the whole weight at rapport {@code full}. */
    public record Fondness(int weight, int circle, int full) {
    }

    /**
     * The mayors' talks over the last {@code days}: at most {@code aDay} different people a day and {@code aWeekWithOne}
     * with one person a week; the whole weight at {@code goalPerGrownUp} for each grown-up, at most at {@code goal}.
     */
    public record Talks(int weight, int days, int aDay, int aWeekWithOne, int goal, int goalPerGrownUp) {
    }

    /** Friendships between colonists: the whole weight at a pair for every {@code grownUpsPerPair}. */
    public record Friends(int weight, int grownUpsPerPair) {
    }

    /**
     * How the requests of the last four weeks ended, each by its share of them, counted as if there were {@code atLeast}:
     * those done add up to {@code done}, all of it at {@code doneShare}; those nobody answered take up to {@code ignored},
     * nothing until {@code ignoredOver} and all of it when nobody answered any; those failed take up to {@code failed}, all
     * of it at {@code failedShare}.
     */
    public record Requests(int done, double doneShare, int ignored, double ignoredOver, int failed, double failedShare, int atLeast) {
    }

    /** Those whose rapport with the mayors is at {@code from} or below: the whole weight at this share of the grown-ups. */
    public record Grudges(int weight, int from, double share) {
    }

    /** From which value the colony reads as warm, calm or cool; below, it is apart. */
    public record Bands(int warm, int calm, int cool) {
    }

    /** How many requests of the last four weeks were done, left without an answer and failed, of all that ended; those refused are among all alone. */
    public record Outcomes(int done, int ignored, int failed, int all) {
        public static final Outcomes NONE = new Outcomes(0, 0, 0, 0);
    }

    /** What each part adds to the cohesion, or takes from it. */
    public record Points(double base, double fondness, double talks, double friends, double done, double ignored, double failed, double grudges) {
        /** The cohesion, before rounding. */
        public double value() {
            return Math.max(0, Math.min(100, base + fondness + talks + friends + done + ignored + failed + grudges));
        }
    }

    /** Before the file is read, and when it can't be. */
    public static final CohesionTable DEFAULT = new CohesionTable(45, new Fondness(20, 20, 60), new Talks(10, 28, 5, 2, 56, 8),
            new Friends(10, 2), new Requests(15, 0.5, 5, 0.5, 5, 0.25, 10), new Grudges(15, -20, 0.25), new Bands(65, 45, 30));

    public static CohesionTable parse(String json) {
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (!root.has("format") || root.get("format").getAsInt() != FORMAT) {
                HearthValley.LOGGER.warn("{} is for another formula than this version's, so the mod's own numbers are used. "
                        + "Delete the file to get the new one, then change it again if you like.", FILE);
                return DEFAULT;
            }
            JsonObject fondness = root.getAsJsonObject("fondness");
            JsonObject talks = root.getAsJsonObject("talks");
            JsonObject friends = root.getAsJsonObject("friends");
            JsonObject grudges = root.getAsJsonObject("grudges");
            JsonObject bands = root.getAsJsonObject("bands");
            return new CohesionTable(root.get("base").getAsInt(),
                    new Fondness(number(fondness, "weight"), number(fondness, "circle"), number(fondness, "full")),
                    new Talks(number(talks, "weight"), number(talks, "days"), number(talks, "aDay"), number(talks, "aWeekWithOne"),
                            number(talks, "goal"), number(talks, "goalPerGrownUp")),
                    new Friends(number(friends, "weight"), number(friends, "grownUpsPerPair")),
                    requests(root.getAsJsonObject("requests")),
                    new Grudges(number(grudges, "weight"), number(grudges, "from"), grudges.get("share").getAsDouble()),
                    new Bands(number(bands, "warm"), number(bands, "calm"), number(bands, "cool")));
        } catch (RuntimeException e) {
            HearthValley.LOGGER.warn("{} can't be read, cohesion is weighed by the defaults: {}", FILE, e.toString());
            return DEFAULT;
        }
    }

    /** A file changed before requests were weighed by their shares keeps its other numbers. */
    private static Requests requests(JsonObject part) {
        if (part == null || !part.has("done")) {
            HearthValley.LOGGER.warn("{} is from before requests were weighed by how they end, so the mod's own numbers are used for them. "
                    + "The rest of the file counts as it is.", FILE);
            return DEFAULT.requests();
        }
        return new Requests(number(part, "done"), part.get("doneShare").getAsDouble(), number(part, "ignored"), part.get("ignoredOver").getAsDouble(),
                number(part, "failed"), part.get("failedShare").getAsDouble(), number(part, "atLeast"));
    }

    private static int number(JsonObject part, String name) {
        return part.get(name).getAsInt();
    }

    /**
     * What makes up the cohesion of a colony of this many grown-ups.
     *
     * @param fondnessOfCircle the average rapport with the mayors of those closest to them
     * @param talked           talks that counted lately
     * @param friendPairs      pairs of friends among the colonists
     * @param ended            how the requests of late ended
     * @param withGrudge       those with a grudge against the mayors
     */
    public Points points(int grownUps, double fondnessOfCircle, int talked, int friendPairs, Outcomes ended, int withGrudge) {
        // As if there were a few at least, or the first ones would weigh as much as a month of them.
        double all = Math.max(requests.atLeast(), ended.all());
        return new Points(base,
                fondness.weight() * part(fondnessOfCircle, fondness.full()),
                talks.weight() * part(talked, Math.min(talks.goal(), talks.goalPerGrownUp() * grownUps)),
                friends.weight() * part((double) friends.grownUpsPerPair() * friendPairs, grownUps),
                requests.done() * part(ended.done(), requests.doneShare() * all),
                0 - requests.ignored() * part(ended.ignored() - requests.ignoredOver() * all, (1 - requests.ignoredOver()) * all),
                0 - requests.failed() * part(ended.failed(), requests.failedShare() * all),
                0 - grudges.weight() * part(withGrudge, grudges.share() * grownUps));
    }

    /** How much of the whole there is, 0 to 1. */
    private static double part(double of, double whole) {
        return whole <= 0 ? 0 : Math.max(0, Math.min(1, of / whole));
    }

    /** The word for a cohesion: warm, calm, cool or apart. */
    public String band(int value) {
        return value >= bands.warm() ? "warm" : value >= bands.calm() ? "calm" : value >= bands.cool() ? "cool" : "apart";
    }
}
