package me.bytefox.hearthvalley.voice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonParser;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Lines that sound different from a woman have a second form in Russian, {@code <key>.f}. English has none, and a player
 * who reads English gets the usual line. The rules keep the two forms of a line the same but for the endings.
 */
class FeminineLinesTest {
    private static final String GREET = "hearthvalley.line.greet.warm.thinker.1";
    private static final String THINK = "hearthvalley.line.think.neutral.veteran.1";
    private static final Pattern SLOT = Pattern.compile("%(?:(\\d+)\\$)?(.?)");
    /** "I" and, at most two short words later, a verb in the past or a short adjective: they tell who speaks. */
    private static final Pattern MAN = Pattern.compile("(?iu)(?<![а-яё])я (?:(?:не|бы|уже|и|ещё|так|сам|сначала) ){0,2}(?:[а-яё]{2,}(?:ал|ял|ел|ил|ыл|ул|ол|ёл|лся)|[а-яё]*(?:мог|нёс|шёл)|ел|рад|готов|должен|сам)(?![а-яё])");
    private static final Pattern WOMAN = Pattern.compile("(?iu)(?<![а-яё])я (?:(?:не|бы|уже|и|ещё|так|сама|сначала) ){0,2}(?!сначала)(?:[а-яё]{2,}(?:ла|лась)|рада|готова|должна|сама)(?![а-яё])");

    /** Pairs that share no stem: who a parent is, and a vowel that comes and goes. */
    private static final Map<String, String> PAIRS = Map.of("папа", "мама", "папой", "мамой", "отцом", "матерью", "сжёг", "сожгла");

    private final Language before = Language.getInstance();
    private final LineBook book = LineBook.bundled();

    @AfterEach
    void tearDown() {
        Language.inject(before);
    }

    private static Map<String, String> texts(String code) {
        var in = FeminineLinesTest.class.getResourceAsStream("/assets/hearthvalley/lang/" + code + ".json");
        Map<String, String> texts = new TreeMap<>();
        JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().entrySet()
                .forEach(entry -> texts.put(entry.getKey(), entry.getValue().getAsString()));
        return texts;
    }

    /** The player's game in this language: English with the language's own lines over it, as the client loads them. */
    private static void play(String code) {
        Map<String, String> texts = texts("en_us");
        texts.putAll(texts(code));
        Language.inject(new Language() {
            @Override
            public String getOrDefault(String key, String otherwise) {
                return texts.getOrDefault(key, otherwise);
            }

            @Override
            public boolean has(String key) {
                return texts.containsKey(key);
            }

            @Override
            public Map<String, String> getLanguageData() {
                return texts;
            }

            @Override
            public Component getComponent(String key) {
                return null;
            }

            @Override
            public boolean isDefaultRightToLeft() {
                return false;
            }

            @Override
            public FormattedCharSequence getVisualOrder(FormattedText text) {
                return sink -> text.visit((style, part) -> Optional.empty(), Style.EMPTY).isEmpty();
            }
        });
    }

    @Test
    void eachPlayerReadsTheFormInTheirLanguage() {
        Component man = book.words(GREET);
        Component woman = book.words(GREET + ".f");
        play("ru_ru");
        assertEquals("Как раз хотел обсудить с тобой одну мысль.", man.getString());
        assertEquals("Как раз хотела обсудить с тобой одну мысль.", woman.getString());
        play("en_us");
        assertEquals("Just the mind I hoped to bounce an idea off.", man.getString());
        assertEquals(man.getString(), woman.getString(), "an English player");
    }

    @Test
    void namesStayInTheirPlaces() {
        Component woman = book.words(THINK + ".f", "Hunter Casey");
        play("ru_ru");
        assertEquals("Hunter Casey вроде ничего, но в деле пока не видела.", woman.getString());
        play("en_us");
        assertEquals("Hunter Casey seems alright. Haven't seen them in a raid yet.", woman.getString());
    }

    @Test
    void aLineKeptByItsKeyReadsTheSame() {
        play("ru_ru");
        assertEquals("Как раз хотела обсудить с тобой одну мысль.", LineBook.read(GREET + ".f").getString());
        assertEquals("Как раз хотел обсудить с тобой одну мысль.", LineBook.read(GREET).getString(), "a letter from before");
        assertEquals("Ох, хорошо-то как.", withoutForm("Ох, хорошо-то как."), "a form taken out of the mod after the letter was sent");
        play("en_us");
        assertEquals("Just the mind I hoped to bounce an idea off.", LineBook.read(GREET + ".f").getString());
    }

    private static String withoutForm(String text) {
        Language.getInstance().getLanguageData().put("hearthvalley.line.gone.1", text);
        return LineBook.read("hearthvalley.line.gone.1.f").getString();
    }

    @Test
    void whatTheServerSendsToAnEnglishPlayerIsEnglishWhateverTheHostPlaysIn() {
        play("ru_ru");
        Component woman = book.words(GREET + ".f");
        play("en_us");
        assertEquals("Just the mind I hoped to bounce an idea off.", woman.getString());
    }

    @Test
    void onlyRussianLinesHaveAFeminineForm() {
        Map<String, String> russian = texts("ru_ru");
        List<String> bad = new ArrayList<>(texts("en_us").keySet().stream().filter(key -> key.endsWith(LineBook.FEMININE)).toList());
        russian.keySet().stream().filter(key -> key.endsWith(LineBook.FEMININE))
                .filter(key -> !key.startsWith(LineBook.PREFIX) || !russian.containsKey(plain(key))).forEach(bad::add);
        assertEquals(List.of(), bad, "in English, or without the usual line");
    }

    @Test
    void theTwoFormsDifferOnlyInEndings() {
        Map<String, String> russian = texts("ru_ru");
        List<String> bad = new ArrayList<>();
        russian.forEach((key, text) -> {
            if (key.endsWith(LineBook.FEMININE) && !sameButForEndings(russian.getOrDefault(plain(key), ""), text)) {
                bad.add(key + " = " + text);
            }
        });
        assertEquals(List.of(), bad);
    }

    @Test
    void aSlipInAFormIsCaught() {
        assertTrue(sameButForEndings("Я пришёл сам, должен был.", "Я пришла сама, должна была."));
        assertTrue(sameButForEndings("Нашёл один и принёс. Боялся!", "Нашла одна и принесла. Боялась!"));
        assertTrue(sameButForEndings("Я стал папой.", "Я стала мамой."));
        assertFalse(sameButForEndings("Я стал папой.", "Я стала мама."), "another case");
        assertFalse(sameButForEndings("Я устал.", "Я устал."), "nothing changed");
        assertFalse(sameButForEndings("Я устал за день.", "Я устала."), "a word lost");
        assertFalse(sameButForEndings("Я устал за день.", "Я утомилась за вечер."), "another word");
        assertFalse(sameButForEndings("Видел, %1$s.", "Видела, %2$s."), "another name");
        assertFalse(sameButForEndings("Я устал!", "Я устала."), "another mark");
    }

    @Test
    void whoSpeaksInOneFormOnlyIsCaught() {
        Map<String, String> russian = texts("ru_ru");
        List<String> bad = new ArrayList<>();
        russian.forEach((key, text) -> {
            if (!key.startsWith(LineBook.PREFIX)) {
                return;
            }
            boolean feminine = key.endsWith(LineBook.FEMININE);
            if ((feminine ? MAN : WOMAN).matcher(text).find()
                    || !feminine && MAN.matcher(text).find() && !russian.containsKey(key + LineBook.FEMININE)) {
                bad.add(key + " = " + text);
            }
        });
        assertEquals(List.of(), bad);
        assertTrue(MAN.matcher("Ну, я не спал всю ночь").find() && MAN.matcher("Я рад").find() && WOMAN.matcher("и я уже устала").find());
        assertFalse(MAN.matcher("Моя сталь, я стою").find());
        assertTrue(MAN.matcher("Я сначала показал").find() && WOMAN.matcher("Я сначала показала").find());
        assertFalse(WOMAN.matcher("Я сначала показал").find(), "an adverb, not a verb");
    }

    @Test
    void everySlotIsOneTheEnglishLineHas() {
        Map<String, String> english = texts("en_us");
        List<String> bad = new ArrayList<>();
        texts("ru_ru").forEach((key, text) -> {
            List<String> known = new ArrayList<>(slots(english.getOrDefault(plain(key), "")));
            if (key.startsWith(LineBook.PREFIX + "holiday.harvest.share.")) {
                // Always said with the neighbor's name, whether the English line has a place for it or not.
                known.add("%1$s");
            }
            if (!known.containsAll(slots(text))) {
                bad.add(key + " = " + text);
            }
        });
        assertEquals(List.of(), bad, "the player would see the line raw, signs and all");
    }

    private static String plain(String key) {
        return key.endsWith(LineBook.FEMININE) ? key.substring(0, key.length() - LineBook.FEMININE.length()) : key;
    }

    /** What a line puts names into, "%s" by its turn: "%1$s", "%2$s". A lone "%" counts as itself. */
    private static List<String> slots(String text) {
        List<String> slots = new ArrayList<>();
        Matcher matcher = SLOT.matcher(text);
        int turn = 0;
        while (matcher.find()) {
            if (!"%".equals(matcher.group(2))) {
                slots.add("%" + (matcher.group(1) != null ? matcher.group(1) : String.valueOf(++turn)) + "$" + matcher.group(2));
            }
        }
        return slots;
    }

    /** The same words in the same order with the same marks, at least one with another ending. */
    private static boolean sameButForEndings(String man, String woman) {
        String[] his = man.split(" ");
        String[] hers = woman.split(" ");
        if (his.length != hers.length || man.equals(woman) || !slots(man).equals(slots(woman))) {
            return false;
        }
        for (int i = 0; i < his.length; i++) {
            String his1 = letters(his[i]);
            String hers1 = letters(hers[i]);
            int shared = 0;
            while (shared < Math.min(his1.length(), hers1.length()) && his1.charAt(shared) == hers1.charAt(shared)) {
                shared++;
            }
            boolean stem = shared >= Math.max(1, Math.min(his1.length(), hers1.length()) / 2) || hers1.equals(PAIRS.get(his1));
            if (!his[i].equals(hers[i]) && (!stem || !his[i].replace(his1, "").equals(hers[i].replace(hers1, "")))) {
                return false;
            }
        }
        return true;
    }

    /** The word without the marks around it. */
    private static String letters(String word) {
        return word.replaceAll("^[^\\p{L}]+|[^\\p{L}]+$", "");
    }
}
