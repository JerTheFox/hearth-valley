package me.bytefox.hearthvalley.voice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;

import org.junit.jupiter.api.Test;

/** Which set line a colonist says: their own voice first, then their family's, then anyone's; one tone; no repeats. */
class LineBookTest {
    private static final String P = "hearthvalley.line.";

    private final LineBook book = new LineBook(Set.of(
            P + "gift.love.grumbler.1", P + "gift.love.grumbler.2", P + "gift.love.grumpy.1", P + "gift.love.1",
            P + "gift.like.grumpy.1", P + "gift.like.1",
            P + "greet.grumbler.1", P + "greet.warm.grumbler.1", P + "greet.cold.grumbler.1",
            P + "greet.child.1", P + "greet.optimist.1",
            P + "praise.1"));

    private Optional<String> pick(String occasion, Voice voice, Tone tone) {
        return book.pick("1:5", occasion, voice, tone, new Random(1));
    }

    private static Voice grumbler() {
        return new Voice("grumbler", "grumpy", false, false);
    }

    @Test
    void aColonistSpeaksInTheirOwnVoiceFirst() {
        assertTrue(pick("gift.love", grumbler(), Tone.PLAIN).orElseThrow().startsWith(P + "gift.love.grumbler."));
    }

    @Test
    void withoutLinesOfTheirOwnTheyFallBackToTheirFamilyThenToAnyone() {
        assertEquals(P + "gift.like.grumpy.1", pick("gift.like", grumbler(), Tone.PLAIN).orElseThrow());
        assertEquals(P + "praise.1", pick("praise", grumbler(), Tone.PLAIN).orElseThrow());
        assertEquals(Optional.empty(), pick("letter", grumbler(), Tone.PLAIN), "a line out of nothing");
    }

    @Test
    void aToneIsTriedFirstAndThePlainLinesAfter() {
        assertEquals(P + "greet.warm.grumbler.1", pick("greet", grumbler(), Tone.WARM).orElseThrow());
        assertEquals(P + "greet.cold.grumbler.1", pick("greet", grumbler(), Tone.COLD).orElseThrow());
        assertEquals(P + "greet.grumbler.1", pick("greet", grumbler(), Tone.PLAIN).orElseThrow());
        assertEquals(P + "praise.1", pick("praise", grumbler(), Tone.COLD).orElseThrow(), "no cold praise, so a plain one");
    }

    @Test
    void aChildSpeaksLikeAChildThenInTheirCharacter() {
        Voice child = new Voice("optimist", "cheerful", true, false);
        assertEquals(P + "greet.child.1", pick("greet", child, Tone.PLAIN).orElseThrow());
        Voice grumpyChild = new Voice("grumbler", "grumpy", true, false);
        assertEquals(P + "gift.love.1", pick("gift.love", new Voice("optimist", "cheerful", true, false), Tone.PLAIN).orElseThrow());
        assertTrue(pick("gift.love", grumpyChild, Tone.PLAIN).orElseThrow().startsWith(P + "gift.love.grumbler."),
                "a grumpy child has no child line for gifts and keeps their character");
    }

    @Test
    void theSameColonistDoesNotSayTheSameLineTwiceInARow() {
        Random dice = new Random(7);
        String last = book.pick("1:5", "gift.love", grumbler(), Tone.PLAIN, dice).orElseThrow();
        for (int i = 0; i < 20; i++) {
            String next = book.pick("1:5", "gift.love", grumbler(), Tone.PLAIN, dice).orElseThrow();
            assertNotEquals(last, next, "said twice in a row");
            last = next;
        }
    }

    @Test
    void aCharacterWithoutLinesSpeaksLikeTheTypicalOneOfTheirFamily() {
        Voice servers = new Voice("blacksmith_soul", "grumpy", false, false);
        assertEquals(P + "greet.grumbler.1", pick("greet", servers, Tone.PLAIN).orElseThrow(), "a character a server added stays silent");
        assertEquals(P + "greet.optimist.1", pick("greet", new Voice("ordinary", "cheerful", false, false), Tone.PLAIN).orElseThrow());
        assertEquals(P + "greet.optimist.1", pick("greet", new Voice("hermit", "gloomy", false, false), Tone.PLAIN).orElseThrow(),
                "a family the mod doesn't know left the colonist silent");
    }

    @Test
    void aParticularOccasionWithoutLinesFallsBackToItsGeneralOne() {
        assertEquals(P + "greet.grumbler.1", pick("greet.homeless", grumbler(), Tone.PLAIN).orElseThrow());
    }

    @Test
    void aWomanSaysTheFeminineFormOfALineThatHasOne() {
        String key = P + "greet.warm.grumbler.1";
        LineBook book = new LineBook(Set.of(key, P + "greet.grumbler.1"), Map.of(key + ".f", "Good to see you."));
        Voice woman = new Voice("grumbler", "grumpy", false, true);
        assertEquals(key + ".f", book.pick("1:5", "greet", woman, Tone.WARM, new Random(1)).orElseThrow());
        assertEquals(key + ".f", book.fixed("greet", woman, Tone.WARM, 7).orElseThrow(), "the Village page forgot who speaks");
        assertEquals(P + "greet.grumbler.1", book.pick("1:5", "greet", woman, Tone.PLAIN, new Random(1)).orElseThrow(), "a form nobody wrote");
        assertEquals(key, book.pick("1:5", "greet", grumbler(), Tone.WARM, new Random(1)).orElseThrow(), "a man speaks as a woman");
    }

    @Test
    void aWomanDoesNotRepeatHerselfEither() {
        String key = P + "greet.grumbler.";
        LineBook book = new LineBook(Set.of(key + "1", key + "2"), Map.of(key + "1.f", "One."));
        Voice woman = new Voice("grumbler", "grumpy", false, true);
        Random dice = new Random(7);
        String last = "";
        for (int i = 0; i < 20; i++) {
            String next = book.pick("1:5", "greet", woman, Tone.PLAIN, dice).orElseThrow();
            assertNotEquals(last, next, "said twice in a row");
            last = next;
        }
    }

    @Test
    void readsTheModsOwnLanguageFile() {
        LineBook bundled = LineBook.bundled();
        assertTrue(bundled.pick("1:5", "gift.love", grumbler(), Tone.PLAIN, new Random(1)).isPresent());
        assertTrue(bundled.pick("1:5", "greet", new Voice("veteran", "quiet", false, false), Tone.WARM, new Random(1)).orElseThrow()
                .startsWith(P + "greet.warm.veteran."));
    }
}
