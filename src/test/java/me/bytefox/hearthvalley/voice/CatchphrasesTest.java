package me.bytefox.hearthvalley.voice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.stream.Stream;

import me.bytefox.hearthvalley.content.ContentLibrary;
import org.junit.jupiter.api.Test;

/** Catchphrases from a file anyone can edit: some for any light moment, some for one occasion, by the player's language. */
class CatchphrasesTest {
    private static final String FILE = """
            {
              "chance": 0.05,
              "phraseCooldownDays": 7,
              "replyChance": 0.6,
              "heardChance": 0.25,
              "languages": {
                "en_us": {
                  "any": [{"line": "Work, work."}, {"line": "Oh, my back.", "reply": "Sit less, ache less."},
                          {"line": "{neighbour}, after all this time?", "reply": "Always."}],
                  "rain": [{"line": "Wet again."}],
                  "sick": [{"line": "Cough."}],
                  "heard": ["Heard that one before."]
                },
                "ru_ru": {
                  "any": [{"line": "Работа-работа."}]
                }
              }
            }
            """;

    private final Catchphrases phrases = Catchphrases.parse(FILE);

    private List<String> lines(String language, String occasion) {
        return phrases.fitting(language, occasion, false).stream().map(Catchphrases.Pair::line).toList();
    }

    @Test
    void aPhraseToSomeoneByNameNeedsSomeoneNear() {
        assertEquals(List.of("Work, work.", "Oh, my back.", "{neighbour}, after all this time?"),
                phrases.fitting("en_us", "bark.day", true).stream().map(Catchphrases.Pair::line).toList());
    }

    @Test
    void anyLightMomentTakesTheGeneralOnesAndItsOwn() {
        assertEquals(List.of("Wet again.", "Work, work.", "Oh, my back."), lines("en_us", "bark.rain"));
        assertEquals(List.of("Work, work.", "Oh, my back."), lines("en_us", "bark.day"));
    }

    @Test
    void troubleTakesOnlyItsOwn() {
        assertEquals(List.of("Cough."), lines("en_us", "bark.sick"));
        assertTrue(lines("en_us", "bark.hungry").isEmpty());
        assertTrue(lines("en_us", "bark.cold").isEmpty());
    }

    @Test
    void thePlayersLanguageAndEnglishWhenTheFileHasNone() {
        assertEquals(List.of("Работа-работа."), lines("ru_ru", "bark.day"));
        assertEquals(List.of("Work, work.", "Oh, my back."), lines("de_de", "bark.day"));
    }

    @Test
    void anotherColonistAnswersWithTheReplyOrHasHeardItBefore() {
        Catchphrases.Pair back = phrases.fitting("en_us", "bark.day", false).get(1);
        assertEquals(Optional.of("Sit less, ache less."), phrases.answer(back, "en_us", roll(0.1)));
        assertEquals(Optional.of("Heard that one before."), phrases.answer(back, "en_us", roll(0.7)));
        assertEquals(Optional.empty(), phrases.answer(back, "en_us", roll(0.9)));
        Catchphrases.Pair work = phrases.fitting("en_us", "bark.day", false).get(0);
        assertEquals(Optional.empty(), phrases.answer(work, "en_us", roll(0.1)));
    }

    @Test
    void theNumbersComeFromTheFile() {
        assertEquals(0.05, phrases.chance());
        assertEquals(7 * 24000, phrases.phraseCooldownTicks());
    }

    @Test
    void aBrokenFileMeansNoCatchphrasesNotACrash() {
        for (String broken : List.of("{ \"chance\": 0.05, ", "{}", "{\"chance\": 0.05, \"phraseCooldownDays\": 7, \"replyChance\": 0.6,"
                + " \"heardChance\": 0.25, \"languages\": {\"en_us\": {\"any\": [{\"reply\": \"no line\"}]}}}")) {
            Catchphrases read = Catchphrases.parse(broken);
            assertEquals(0, read.chance(), broken);
            assertTrue(read.fitting("en_us", "bark.day", true).isEmpty(), broken);
        }
    }

    @Test
    void theBundledFileReads() {
        Catchphrases bundled = Catchphrases.parse(ContentLibrary.bundled(Catchphrases.FILE));
        assertTrue(bundled.fitting("ru_ru", "bark.day", false).size() > 20);
        assertTrue(bundled.fitting("en_us", "bark.day", false).size() > 20);
    }

    @Test
    void theBundledPhrasesCoverEveryOccasionInBothLanguages() {
        Catchphrases bundled = Catchphrases.parse(ContentLibrary.bundled(Catchphrases.FILE));
        for (String language : List.of("en_us", "ru_ru")) {
            for (String trouble : List.of("sick", "hungry", "homeless", "cold")) {
                assertTrue(!bundled.fitting(language, "bark." + trouble, true).isEmpty(), language + " " + trouble);
            }
            List<List<Catchphrases.Pair>> light = Stream.of("friend", "rain", "morning", "day", "evening", "night")
                    .map(moment -> bundled.fitting(language, "bark." + moment, true)).toList();
            List<Catchphrases.Pair> any = light.stream().reduce((one, other) -> one.stream().filter(other::contains).toList()).orElseThrow();
            light.forEach(moment -> assertTrue(moment.size() > any.size(), language + ": a moment with no phrase of its own"));
        }
    }

    private static Random roll(double value) {
        return new Random() {
            @Override
            public double nextDouble() {
                return value;
            }

            @Override
            public int nextInt(int bound) {
                return 0;
            }
        };
    }
}
