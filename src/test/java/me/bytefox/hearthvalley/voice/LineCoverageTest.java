package me.bytefox.hearthvalley.voice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.content.ContentLibrary;
import me.bytefox.hearthvalley.personality.Archetype;
import me.bytefox.hearthvalley.personality.Archetypes;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Every occasion the mod speaks on has lines of each voice's own, in English and in Russian: a colonist never falls back
 * to someone else's words for want of their own.
 */
class LineCoverageTest {
    private static final String PREFIX = "hearthvalley.line.";
    /** Every occasion the code asks lines for; a new one goes here with its lines. */
    private static final List<String> OCCASIONS = List.of(
            "greet", "how", "how.sick", "how.hungry", "how.homeless", "how.mourning", "how.unhappy",
            "work", "work.none", "work.waiting", "likes.love", "likes.like", "likes.all", "likes.again", "likes.later",
            "likes.dislike", "likes.hate", "praise", "praise.again", "praise.well", "bye",
            "gift.love", "gift.like", "gift.neutral", "gift.dislike", "gift.hate", "gift.miss",
            "milestone.friend", "milestone.good", "milestone.close", "milestone.best",
            "bark.sick", "bark.hungry", "bark.homeless", "bark.cold", "bark.friend", "bark.rain",
            "bark.morning", "bark.day", "bark.evening", "bark.night",
            "book.give",
            "think.friends", "think.likes", "think.neutral", "think.dislike", "think.odds", "think.rumour",
            "news", "news.none", "news.bond.friends", "news.bond.odds", "news.milestone",
            "bark.mood.panic", "bark.mood.relief", "bark.mood.grief", "bark.mood.joy", "bark.mood.pride", "bark.mood.worry",
            "bark.mood.gloom", "news.mood.panic", "news.mood.relief", "news.mood.grief", "news.mood.joy", "news.mood.pride",
            "news.mood.worry", "news.mood.gloom",
            "bark.mood.joy.birth", "bark.mood.joy.grown_up", "bark.mood.joy.newcomer",
            "news.mood.joy.birth", "news.mood.joy.grown_up", "news.mood.joy.newcomer",
            "comfort", "comfort.again", "news.grown_up", "care.sympathy", "news.care", "news.lonely", "news.comfort",
            "birthday.thanks", "birthday.bark", "birthday.gift", "birthday.tell", "birthday.rumour", "news.birthday",
            "letter.note", "letter.holiday", "letter.thanks", "letter.gift", "letter.gift_first",
            "holiday.founding", "news.holiday.founding", "holiday.flowers", "news.holiday.flowers", "holiday.fair", "news.holiday.fair", "holiday.tournament", "news.holiday.tournament", "holiday.harvest", "news.holiday.harvest", "holiday.remembrance", "news.holiday.remembrance", "holiday.gift_exchange", "news.holiday.gift_exchange",
            "alert.sick_no_healer", "alert.request_waiting", "alert.homeless", "alert.neighbor_lonely", "alert.neighbor_quarrel",
            "alert.neighbor_grief", "alert.birthday_tomorrow");
    /** Only children say these. */
    private static final List<String> CHILD_ONLY = List.of("work.child");
    /** Only grown-ups say these: a child hasn't grown up yet. */
    private static final List<String> GROWN_ONLY = List.of("grown.greet", "care.heal", "care.potion", "care.food", "care.repair",
            "care.bandage", "care.cure", "care.boost", "care.cheer", "praise.help", "praise.child", "praise.raid", "alert.grudge",
            "letter.gift_own", "letter.gift_special", "letter.gift_rare",
            "holiday.flowers.meet", "holiday.flowers.again", "holiday.flowers.send.quarrel", "holiday.flowers.send.warm", "holiday.flowers.send.stranger",
            "holiday.flowers.receive.quarrel", "holiday.flowers.receive.warm", "holiday.flowers.receive.stranger", "praise.fair", "holiday.fair.cheer",
            "holiday.tournament.ribbon", "holiday.tournament.back.won", "holiday.tournament.back.lost", "holiday.tournament.cheer",
            "holiday.harvest.share.quarrel", "holiday.harvest.share.warm", "holiday.harvest.share.stranger",
            "holiday.founding.hope.craft", "holiday.founding.hope.neighbors", "holiday.founding.hope.lonely", "holiday.founding.agree.craft",
            "holiday.founding.agree.neighbors", "holiday.remembrance.visit",
            "holiday.gift_exchange.found.love", "holiday.gift_exchange.found.like", "holiday.gift_exchange.guess.mayor");
    /** Said at a holiday by whoever it is, in the same few ways: how many there are. */
    private static final Map<String, Integer> ANYBODY = Map.ofEntries(Map.entry("holiday.flowers.thanks", 4), Map.entry("holiday.flowers.sent", 4),
            Map.entry("holiday.tournament.champion", 8), Map.entry("holiday.tournament.alone", 2), Map.entry("holiday.tournament.back.out", 4),
            Map.entry("holiday.harvest.thanks", 8), Map.entry("holiday.founding.thanks", 4), Map.entry("holiday.remembrance.neighbor", 6),
            Map.entry("holiday.gift_exchange.found.fine", 6), Map.entry("holiday.gift_exchange.found.miss", 6),
            Map.entry("holiday.gift_exchange.guess.neighbor", 6), Map.entry("holiday.gift_exchange.guess.nobody", 6));
    /** What a present can be for; each family of characters writes of it in its own way, a child only of getting well. */
    private static final List<String> EVENTS = List.of("level", "child", "well", "built", "tournament", "raid", "help");
    private static final List<String> FAMILIES = List.of("cheerful", "grumpy", "quiet", "chatty");
    private static final List<String> REQUESTS = List.of("check_on", "deliver", "bring", "reconcile", "hunt");

    private static Set<String> keys(String language) throws Exception {
        try (InputStream in = LineCoverageTest.class.getResourceAsStream("/assets/hearthvalley/lang/" + language + ".json")) {
            return new TreeSet<>(JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().keySet());
        }
    }

    private static List<String> voices() {
        List<String> voices = new ArrayList<>(Archetypes.parse(ContentLibrary.bundled(Archetypes.FILE)).stream().map(Archetype::id).toList());
        voices.add("child");
        return voices;
    }

    /** Whether the voice has lines of its own for the occasion, plain or in any tone. */
    private static boolean has(Set<String> keys, String occasion, String voice) {
        return Stream.of("", ".warm", ".cold").anyMatch(tone -> keys.contains(PREFIX + occasion + tone + "." + voice + ".1"));
    }

    @Test
    void everyVoiceHasItsOwnLinesForEveryOccasion() throws Exception {
        Set<String> keys = keys("en_us");
        List<String> missing = new ArrayList<>();
        for (String voice : voices()) {
            for (String occasion : OCCASIONS) {
                if (!has(keys, occasion, voice)) {
                    missing.add(occasion + "." + voice);
                }
            }
        }
        for (String occasion : CHILD_ONLY) {
            if (!has(keys, occasion, "child")) {
                missing.add(occasion + ".child");
            }
        }
        for (String voice : voices()) {
            for (String occasion : GROWN_ONLY) {
                if (!voice.equals("child") && !has(keys, occasion, voice)) {
                    missing.add(occasion + "." + voice);
                }
            }
        }
        for (String event : EVENTS) {
            FAMILIES.stream().filter(family -> !has(keys, "letter.gift_event." + event, family))
                    .forEach(family -> missing.add("letter.gift_event." + event + "." + family));
        }
        if (!has(keys, "letter.gift_event.well", "child")) {
            missing.add("letter.gift_event.well.child");
        }
        assertTrue(missing.isEmpty(), missing.size() + " without lines: " + missing);
    }

    /** What matters most each character says in its own way, the short answers in between each family of them. */
    @Test
    void everyRequestHasItsLines() throws Exception {
        Set<String> keys = keys("en_us");
        List<String> characters = voices().stream().filter(voice -> !voice.equals("child")).toList();
        List<String> own = new ArrayList<>(List.of("offer.reconcile.friend", "offer.hunt.loot", "met.check_on", "deliver.received", "reconcile.start",
                "reconcile.right", "failed"));
        List<String> family = new ArrayList<>(List.of("ready.bring", "ready.hunt", "declined", "drop.ask", "drop.done", "drop.return", "drop.lost",
                "busy", "taken", "no_room", "worn", "deliver.guess", "reconcile.again", "reconcile.last"));
        for (String kind : REQUESTS) {
            own.addAll(List.of("offer." + kind, "thanks." + kind, "memory." + kind));
            family.addAll(List.of("agreed." + kind, "remind." + kind));
        }
        List<String> missing = new ArrayList<>();
        own.forEach(occasion -> characters.stream().filter(voice -> !has(keys, "request." + occasion, voice))
                .forEach(voice -> missing.add(occasion + "." + voice)));
        family.forEach(occasion -> FAMILIES.stream().filter(voice -> !has(keys, "request." + occasion, voice))
                .forEach(voice -> missing.add(occasion + "." + voice)));
        for (String voice : characters) {
            // One of the three answers is right for each character, the other two go wrong in its own words.
            long wrong = Stream.of("calm", "joke", "plain").filter(answer -> has(keys, "request.reconcile.wrong." + answer, voice)).count();
            if (wrong != 2) {
                missing.add("reconcile.wrong." + voice + ": " + wrong);
            }
            if (!keys.contains("hearthvalley.character." + voice + ".quarrel")) {
                missing.add("character." + voice + ".quarrel");
            }
        }
        assertEquals(List.of(), missing);
    }

    @Test
    void whatAnybodySaysAloudHasItsLines() throws Exception {
        Set<String> keys = keys("en_us");
        ANYBODY.forEach((occasion, count) -> {
            for (int number = 1; number <= count; number++) {
                assertTrue(keys.contains(PREFIX + occasion + "." + number), occasion + "." + number);
            }
        });
    }

    /** A bubble is read in passing, an answer in the menu stands in its frame; both with the name in them. */
    @ParameterizedTest
    @ValueSource(strings = {"en_us", "ru_ru"})
    void theHolidaysLinesAreShort(String language) throws Exception {
        List<String> bad = new ArrayList<>();
        int[] checked = new int[2];
        texts(language).forEach((key, text) -> {
            boolean bubble = key.matches("hearthvalley\\.line\\.holiday\\.(fair|flowers\\.(thanks|sent)|tournament(?!\\.(ribbon|back))|(harvest|founding)\\.thanks|gift_exchange\\.(found|guess))\\..+");
            boolean menu = key.matches("hearthvalley\\.line\\.(praise\\.fair|holiday\\.flowers\\.(meet|again|send|receive)|holiday\\.tournament\\.(ribbon|back)|holiday\\.harvest\\.share|holiday\\.founding\\.(hope|agree))\\..+");
            if (bubble || menu) {
                checked[bubble ? 0 : 1]++;
                int length = text.replace("%1$s", "Rowan T. Ellis").length();
                if (length > (bubble ? 60 : 80)) {
                    bad.add(length + " " + key + " = " + text);
                }
            }
        });
        assertEquals(List.of(), bad);
        assertTrue(checked[0] >= 36 + 17 + 8 + 36 + 17 + 10 + 8 + 4 + 3 * 17 + 4 * 6 && checked[1] >= 9 * 17 + 3 * 17 + 4 + 3 * 17 + 5 * 17, checked[0] + " in bubbles, " + checked[1] + " in the menu");
    }

    /** What a chronicler has words for: how many ways each character puts it, and how many names go in. */
    private static final Map<String, int[]> CHRONICLE = Map.ofEntries(Map.entry("founded", new int[]{1, 0}), Map.entry("old_village", new int[]{1, 0}),
            Map.entry("people.25", new int[]{1, 0}), Map.entry("people.50", new int[]{1, 0}), Map.entry("people.100", new int[]{1, 0}),
            Map.entry("born_first", new int[]{1, 1}), Map.entry("died", new int[]{3, 1}), Map.entry("died_raid", new int[]{3, 1}),
            Map.entry("returned", new int[]{3, 1}), Map.entry("candle", new int[]{3, 1}), Map.entry("fair", new int[]{3, 1}),
            Map.entry("tournament", new int[]{3, 1}), Map.entry("helped", new int[]{3, 2}), Map.entry("reconciled", new int[]{3, 2}),
            Map.entry("fair.self", new int[]{1, 0}), Map.entry("tournament.self", new int[]{1, 0}), Map.entry("helped.self", new int[]{1, 1}),
            Map.entry("reconciled.self", new int[]{1, 1}), Map.entry("handed", new int[]{3, 1}), Map.entry("successor", new int[]{3, 1}),
            Map.entry("sample", new int[]{1, 0}), Map.entry("season.usual", new int[]{3, 0}), Map.entry("season.hard", new int[]{3, 0}),
            Map.entry("season.quiet", new int[]{3, 0}), Map.entry("year_ago.died", new int[]{2, 1}), Map.entry("year_ago.born", new int[]{2, 1}),
            Map.entry("year_ago.reconciled", new int[]{2, 2}));

    /** Every name is told once and nothing is left of the pattern; no line is there that nobody asks for. */
    @ParameterizedTest
    @ValueSource(strings = {"en_us", "ru_ru"})
    void theChroniclerHasWordsForEverything(String language) throws Exception {
        Map<String, String> texts = texts(language);
        Set<String> expected = new TreeSet<>();
        List<String> bad = new ArrayList<>();
        CHRONICLE.forEach((occasion, plan) -> voices().stream().filter(voice -> !voice.equals("child")).forEach(voice -> {
            for (int number = 1; number <= plan[0]; number++) {
                String key = PREFIX + "chronicle." + occasion + "." + voice + "." + number;
                expected.add(key);
                for (String one : texts.containsKey(key + LineBook.FEMININE) ? List.of(key, key + LineBook.FEMININE) : List.of(key)) {
                    String told = String.format(texts.getOrDefault(one, ""), "Rowan", "Hazel");
                    if (told.isBlank() || told.contains("%") || told.split("Rowan", -1).length != (plan[1] > 0 ? 2 : 1)
                            || told.split("Hazel", -1).length != (plan[1] > 1 ? 2 : 1)) {
                        bad.add(one + " = " + told);
                    }
                }
            }
        }));
        assertEquals(List.of(), bad);
        Set<String> written = texts.keySet().stream().filter(key -> key.startsWith(PREFIX + "chronicle.") && !key.endsWith(LineBook.FEMININE))
                .collect(Collectors.toCollection(TreeSet::new));
        assertEquals(expected, written);
    }

    /** Words about death, were it only to say there was none. */
    private static final Map<String, Pattern> DEATH = Map.of(
            "en_us", Pattern.compile("\\b(died?|dies|dead|deaths?|dying|buried|burying|funerals?|graves?)\\b"
                    + "|\\b(lose|losing|lost)\\s+(a soul|a single|any ?one|any ?body|no ?body|no one|some ?one|some ?body)\\b"),
            "ru_ru", Pattern.compile("умер|умир|смерт|погиб|мёртв|мертв|хорон|могил|(никого|никто)\\s+не\\s+(по)?теря|без\\s+потерь"));

    /** A season is a usual one also when somebody died and was brought back: its page tells of both, so the summary can't say nobody died. */
    @ParameterizedTest
    @ValueSource(strings = {"en_us", "ru_ru"})
    void aUsualSeasonSaysNothingOfDeaths(String language) throws Exception {
        Map<String, String> usual = new TreeMap<>(texts(language));
        usual.keySet().removeIf(key -> !key.startsWith(PREFIX + "chronicle.season.usual."));
        assertTrue(usual.size() >= 51, usual.size() + " lines");
        usual.values().removeIf(line -> !DEATH.get(language).matcher(line.toLowerCase(Locale.ROOT)).find());
        assertEquals(Map.of(), usual);
    }

    /** What colonists remember aloud, and how many names go in: {@code Recollections} asks for these. */
    private static final Map<String, Integer> PAST = Map.ofEntries(Map.entry("year.founded", 0), Map.entry("year.arrived", 0), Map.entry("year.born", 1),
            Map.entry("year.grew_up", 0), Map.entry("year.returned", 0), Map.entry("year.fair", 0), Map.entry("year.tournament", 0),
            Map.entry("year.helped", 1), Map.entry("year.was_helped", 1), Map.entry("year.reconciled", 1), Map.entry("year.best_friend", 0),
            Map.entry("year.defended", 0), Map.entry("year.hard_request", 0), Map.entry("like.arrived", 0), Map.entry("like.born", 1),
            Map.entry("like.grew_up", 0), Map.entry("like.returned", 0), Map.entry("like.reconciled", 1), Map.entry("holiday.founding", 2),
            Map.entry("holiday.flowers", 2), Map.entry("holiday.fair", 1), Map.entry("holiday.tournament", 1), Map.entry("holiday.harvest", 2),
            Map.entry("holiday.remembrance", 1), Map.entry("holiday.gift_exchange", 1));

    /** One line of each character's own for each, short enough for a bubble, or on a holiday for the menu; none that nobody asks for. */
    @ParameterizedTest
    @ValueSource(strings = {"en_us", "ru_ru"})
    void whatIsRememberedAloudHasItsLines(String language) throws Exception {
        Map<String, String> texts = texts(language);
        Set<String> expected = new TreeSet<>();
        List<String> bad = new ArrayList<>();
        PAST.forEach((occasion, names) -> voices().stream().filter(voice -> !voice.equals("child")).forEach(voice -> {
            String key = PREFIX + "past." + occasion + "." + voice + ".1";
            expected.add(key);
            // A name takes as much as "Rowan T. Ellis" and a space; a holiday's first is within its eighty.
            int longest = occasion.startsWith("holiday.") ? 80 + 15 * (names - 1) : 60 + 15 * names;
            for (String one : texts.containsKey(key + LineBook.FEMININE) ? List.of(key, key + LineBook.FEMININE) : List.of(key)) {
                String told = String.format(texts.getOrDefault(one, ""), "Rowan T. Ellis", "Hazel M. Brook");
                if (told.isBlank() || told.contains("%") || told.length() > longest || told.split("Rowan T. Ellis", -1).length != (names > 0 ? 2 : 1)
                        || told.split("Hazel M. Brook", -1).length != (names > 1 ? 2 : 1)) {
                    bad.add(one + " = " + told);
                }
            }
        }));
        assertEquals(List.of(), bad);
        assertEquals(expected, texts.keySet().stream().filter(key -> key.startsWith(PREFIX + "past.") && !key.endsWith(LineBook.FEMININE))
                .collect(Collectors.toCollection(TreeSet::new)));
    }

    @Test
    void aWomanRemembersInHerOwnForm() throws Exception {
        LineBook book = LineBook.bundled();
        Set<String> russian = keys("ru_ru");
        int feminine = 0;
        for (String occasion : PAST.keySet()) {
            for (String voice : voices().stream().filter(one -> !one.equals("child")).toList()) {
                String key = PREFIX + "past." + occasion + "." + voice + ".1";
                boolean hers = russian.contains(key + LineBook.FEMININE);
                feminine += hers ? 1 : 0;
                assertEquals(key, book.pick("him", "past." + occasion, new Voice(voice, "quiet", false, false), Tone.PLAIN, new java.util.Random(1)).orElseThrow());
                assertEquals(hers ? key + LineBook.FEMININE : key,
                        book.pick("her", "past." + occasion, new Voice(voice, "quiet", false, true), Tone.WARM, new java.util.Random(1)).orElseThrow());
            }
        }
        assertTrue(feminine > 200, "only " + feminine);
    }

    /** A letter keeps the key of its words: those of the last released version stay, or old letters would show the key. */
    @Test
    void lettersOfSpecialPresentsWrittenBeforeStillHaveTheirWords() throws Exception {
        for (String language : List.of("en_us", "ru_ru")) {
            Set<String> keys = keys(language);
            for (String voice : voices()) {
                for (int number = 1; number <= 2 && !voice.equals("child"); number++) {
                    assertTrue(keys.contains(PREFIX + "letter.gift_special." + voice + "." + number), language + " " + voice + " " + number);
                }
            }
        }
    }

    @Test
    void russianHasTheSameKeysAsEnglish() throws Exception {
        Set<String> english = keys("en_us");
        Set<String> russian = keys("ru_ru");
        russian.removeIf(key -> key.endsWith(LineBook.FEMININE));
        Set<String> onlyEnglish = new TreeSet<>(english);
        onlyEnglish.removeAll(russian);
        Set<String> onlyRussian = new TreeSet<>(russian);
        onlyRussian.removeAll(english);
        assertEquals(Set.of(), onlyEnglish, "not in Russian");
        assertEquals(Set.of(), onlyRussian, "not in English");
    }

    @Test
    void aRussianDashHasASpaceOnEachSide() throws Exception {
        List<String> bad = new ArrayList<>();
        try (InputStream in = LineCoverageTest.class.getResourceAsStream("/assets/hearthvalley/lang/ru_ru.json")) {
            JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().entrySet().forEach(entry -> {
                String text = entry.getValue().getAsString();
                if (text.matches("(?s).*(\\S—|—\\S).*")) {
                    bad.add(entry.getKey() + " = " + text);
                }
            });
        }
        assertTrue(bad.isEmpty(), bad.size() + " dashes without spaces: " + bad);
    }

    @Test
    void noLineIsEmptyOrLeftUntranslated() throws Exception {
        List<String> bad = new ArrayList<>();
        try (InputStream in = LineCoverageTest.class.getResourceAsStream("/assets/hearthvalley/lang/ru_ru.json")) {
            JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().entrySet().forEach(entry -> {
                String text = entry.getValue().getAsString();
                if (entry.getKey().startsWith(PREFIX) && (text.isBlank() || !text.matches("(?s).*[а-яА-ЯёЁ].*") && !text.matches("[.…!?\\s]+"))) {
                    bad.add(entry.getKey() + " = " + text);
                }
            });
        }
        assertTrue(bad.isEmpty(), "Russian lines that aren't Russian: " + bad);
    }

    /** A line may begin with these whoever speaks: what comes after them is what the ear catches. */
    private static final Set<String> PLAIN_WORDS = Set.of("i", "the", "a");
    private static final Pattern WORD = Pattern.compile("\\p{L}[\\p{L}'’-]*");
    /** The share of a voice's lines that may begin alike. */
    private static final double ALIKE = 0.1;

    /** How a line begins: its first word, or its first two if the first is as plain as "I"; "" for one that opens with a name. */
    private static String opening(String text) {
        List<String> words = WORD.matcher(text.toLowerCase(Locale.ROOT)).results().map(MatchResult::group).limit(2).toList();
        return text.startsWith("%") || words.isEmpty() ? "" : PLAIN_WORDS.contains(words.get(0)) ? String.join(" ", words) : words.get(0);
    }

    private static Map<String, String> texts(String language) throws Exception {
        Map<String, String> texts = new TreeMap<>();
        try (InputStream in = LineCoverageTest.class.getResourceAsStream("/assets/hearthvalley/lang/" + language + ".json")) {
            JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().entrySet()
                    .forEach(entry -> texts.put(entry.getKey(), entry.getValue().getAsString()));
        }
        return texts;
    }

    /** The openings more than a tenth of these lines share. */
    private static List<String> worn(List<String> lines) {
        Map<String, Long> openings = lines.stream().map(LineCoverageTest::opening).filter(opening -> !opening.isEmpty())
                .collect(Collectors.groupingBy(opening -> opening, TreeMap::new, Collectors.counting()));
        return openings.entrySet().stream().filter(entry -> entry.getValue() > ALIKE * lines.size())
                .map(entry -> entry.getKey() + " " + entry.getValue() + " of " + lines.size()).toList();
    }

    @ParameterizedTest
    @ValueSource(strings = {"en_us", "ru_ru"})
    void noVoiceBeginsMoreThanATenthOfItsLinesAlike(String language) throws Exception {
        Map<String, String> texts = texts(language);
        List<String> bad = new ArrayList<>();
        for (String voice : voices()) {
            List<String> lines = texts.entrySet().stream().filter(line -> line.getKey().matches("hearthvalley\\.line\\..+\\." + voice + "\\.\\d+"))
                    .map(Map.Entry::getValue).toList();
            assertTrue(lines.size() > 200, voice + " has " + lines.size());
            worn(lines).forEach(opening -> bad.add(voice + ": " + opening));
        }
        assertTrue(bad.isEmpty(), language + ": " + bad);
    }

    @Test
    void aWornOpeningIsCaught() {
        List<String> lines = new ArrayList<>(java.util.Collections.nCopies(17, "%1$s is here."));
        lines.add("Between us, it's cold.");
        lines.add("Between us, it's warm.");
        lines.add("I think so.");
        assertEquals(List.of(), worn(lines), "two of twenty");
        lines.set(0, "Between you and me, no.");
        assertEquals(List.of("between 3 of 20"), worn(lines));
        lines.set(1, "I saw it.");
        lines.set(2, "I know.");
        assertEquals(List.of("between 3 of 20"), worn(lines), "\"I\" is no habit, \"I know\" would be");
    }
}
