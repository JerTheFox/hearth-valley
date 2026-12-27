package me.bytefox.hearthvalley.voice;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Catchphrases, from {@code content/catchphrases.json}, which the server's owner may edit and fill as they like: everyday
 * sayings and nods to games and films, said as is. Now and then a word in passing becomes one; another colonist nearby
 * may answer with its reply, or with "heard that one before". Phrases under {@code any} fit any light moment (a friend,
 * the weather, the time of day); a section named after an occasion ({@code rain}, {@code sick}…) fits that one only.
 * {@code {neighbour}} in a phrase is the first name of a colonist standing near, who then answers; such a phrase waits
 * until someone is near. By the player's language ({@code ru_ru}), English when the file has none for it.
 */
public final class Catchphrases {
    public static final String FILE = "catchphrases.json";

    /** Before the file is read, and when it can't be: no catchphrases. */
    public static final Catchphrases NONE = new Catchphrases(0, 0, 0, 0, Map.of());

    /** A phrase and what another colonist answers to it (empty: nothing of its own). */
    public record Pair(String line, String reply) {
    }

    private record Language(Map<String, List<Pair>> sections, List<String> heard) {
    }

    private static final String FALLBACK = "en_us";
    /** Moments light enough for any catchphrase; trouble and a quarrel take only their own. */
    private static final Set<String> LIGHT = Set.of("friend", "rain", "morning", "day", "evening", "night");
    private static final long DAY = 24000;
    public static final String NEIGHBOUR = "{neighbour}";

    private final double chance;
    private final long phraseCooldownTicks;
    private final double replyChance;
    private final double heardChance;
    private final Map<String, Language> languages;

    private Catchphrases(double chance, long phraseCooldownTicks, double replyChance, double heardChance,
                         Map<String, Language> languages) {
        this.chance = chance;
        this.phraseCooldownTicks = phraseCooldownTicks;
        this.replyChance = replyChance;
        this.heardChance = heardChance;
        this.languages = languages;
    }

    /** The file's catchphrases; a broken file (a typo, a pair without a line) means none, and a warning in the log. */
    public static Catchphrases parse(String json) {
        try {
            return read(json);
        } catch (RuntimeException e) {
            me.bytefox.hearthvalley.HearthValley.LOGGER.warn("{} can't be read, colonists say no catchphrases until it's fixed: {}",
                    FILE, e.toString());
            return NONE;
        }
    }

    private static Catchphrases read(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        Map<String, Language> languages = new HashMap<>();
        root.getAsJsonObject("languages").entrySet().forEach(entry -> {
            Map<String, List<Pair>> sections = new HashMap<>();
            List<String> heard = new ArrayList<>();
            entry.getValue().getAsJsonObject().entrySet().forEach(section -> {
                if (section.getKey().equals("heard")) {
                    section.getValue().getAsJsonArray().forEach(line -> heard.add(line.getAsString()));
                    return;
                }
                List<Pair> pairs = new ArrayList<>();
                for (JsonElement element : section.getValue().getAsJsonArray()) {
                    JsonObject pair = element.getAsJsonObject();
                    pairs.add(new Pair(pair.get("line").getAsString(), pair.has("reply") ? pair.get("reply").getAsString() : ""));
                }
                sections.put(section.getKey(), List.copyOf(pairs));
            });
            languages.put(entry.getKey(), new Language(Map.copyOf(sections), List.copyOf(heard)));
        });
        return new Catchphrases(root.get("chance").getAsDouble(), Math.round(root.get("phraseCooldownDays").getAsDouble() * DAY),
                root.get("replyChance").getAsDouble(), root.get("heardChance").getAsDouble(), Map.copyOf(languages));
    }

    /** The share of words in passing that become a catchphrase. */
    public double chance() {
        return chance;
    }

    /** Game ticks before the same phrase comes again in a colony. */
    public long phraseCooldownTicks() {
        return phraseCooldownTicks;
    }

    /**
     * The phrases that fit a word in passing on this occasion ("bark.rain"), in the player's language.
     *
     * @param neighbour whether another colonist stands near, to be named in a phrase
     */
    public List<Pair> fitting(String language, String occasion, boolean neighbour) {
        Language phrases = language(language);
        if (phrases == null) {
            return List.of();
        }
        String moment = occasion.substring(occasion.lastIndexOf('.') + 1);
        List<Pair> fitting = new ArrayList<>(phrases.sections().getOrDefault(moment, List.of()));
        if (LIGHT.contains(moment)) {
            fitting.addAll(phrases.sections().getOrDefault("any", List.of()));
        }
        if (!neighbour) {
            fitting.removeIf(pair -> pair.line().contains(NEIGHBOUR));
        }
        return fitting;
    }

    /** What another colonist answers: the phrase's reply, "heard that one before", or nothing. */
    public Optional<String> answer(Pair said, String language, Random random) {
        Language phrases = language(language);
        double roll = random.nextDouble();
        if (roll < replyChance && !said.reply().isEmpty()) {
            return Optional.of(said.reply());
        }
        if (phrases != null && !phrases.heard().isEmpty() && roll >= replyChance && roll < replyChance + heardChance) {
            return Optional.of(phrases.heard().get(random.nextInt(phrases.heard().size())));
        }
        return Optional.empty();
    }

    private Language language(String language) {
        return languages.getOrDefault(language, languages.get(FALLBACK));
    }
}
