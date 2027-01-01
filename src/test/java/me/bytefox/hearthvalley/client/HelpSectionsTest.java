package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.bonus.ColonyLife;
import me.bytefox.hearthvalley.bonus.Effect;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

/** The help's sections: every word is there in both languages, and every number comes from the mod's own rules. */
class HelpSectionsTest {
    private static final String OWN = "hearthvalley.help.";
    /** Said by the mark itself, not in a section. */
    private static final Set<String> MARK = Set.of(OWN + "title", OWN + "first", OWN + "close");
    private static final Pattern PLACE = Pattern.compile("%(?:(\\d)\\$)?s");

    private static JsonObject lang(String code) {
        var in = HelpSectionsTest.class.getResourceAsStream("/assets/hearthvalley/lang/" + code + ".json");
        return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static HelpFacts facts(boolean plainClick, boolean bonuses, MayorBook.Day... holidays) {
        MayorBook.Year none = new MayorBook.Year(0, 0, 0, 0, 0, 0);
        Effect effect = bonuses ? new Effect(0.05, 0.1, 0.05) : Effect.NONE;
        return new HelpFacts(new MayorBook.Contents(List.of(), List.of(), 0, List.of(new MayorBook.Village("Bytefox", 1, 50, "", 0, 5, "calm", "", 1, 0, 0, 0,
                List.of(), List.of(), 0, List.of(), 0, List.of(), List.of(), List.of(), effect, new ColonyLife.Steps(effect, effect, true), null)),
                List.of(new MayorBook.Calendar("Bytefox", 1, null, false, "", 20, List.of(holidays), List.of(), none, none, List.of(), null, List.of(), List.of())),
                List.of(), MayorBook.Board.NONE, MayorBook.Chronicle.NONE), plainClick);
    }

    /** All that a section says, with what is put into its words. */
    private static List<TranslatableContents> said(HelpFacts facts) {
        List<TranslatableContents> said = new ArrayList<>();
        for (HelpSections.Section section : HelpSections.ALL) {
            collect(section.title(), said);
            for (HelpSections.Entry entry : section.entries()) {
                collect(entry.title().of(facts), said);
                collect(entry.words().of(facts), said);
                collect(entry.note().of(facts), said);
            }
        }
        return said;
    }

    private static void collect(Component words, List<TranslatableContents> said) {
        if (words != null && words.getContents() instanceof TranslatableContents contents) {
            said.add(contents);
            for (Object arg : contents.getArgs()) {
                if (arg instanceof Component inner) {
                    collect(inner, said);
                }
            }
        }
    }

    private static List<TranslatableContents> all() {
        List<TranslatableContents> all = said(facts(false, true, new MayorBook.Day(25, "flowers")));
        all.addAll(said(facts(true, false)));
        return all;
    }

    @Test
    void theSectionsAreTheStartAndTheTabs() {
        assertEquals(List.of("start", "village", "people", "calendar", "letters", "requests", "chronicle"), HelpSections.ALL.stream().map(HelpSections.Section::id).toList());
    }

    @Test
    void everyWordIsInBothLanguagesWithItsNumbers() {
        for (String code : List.of("en_us", "ru_ru")) {
            JsonObject lang = lang(code);
            for (TranslatableContents said : all()) {
                assertTrue(lang.has(said.getKey()), code + ": " + said.getKey());
                var places = PLACE.matcher(lang.get(said.getKey()).getAsString());
                Set<Integer> used = new HashSet<>();
                while (places.find()) {
                    used.add(places.group(1) == null ? used.size() + 1 : Integer.parseInt(places.group(1)));
                }
                assertEquals(said.getArgs().length, used.size(), code + ": " + said.getKey());
            }
        }
    }

    @Test
    void noNumberIsWrittenIntoTheWords() {
        for (String code : List.of("en_us", "ru_ru")) {
            lang(code).entrySet().stream().filter(entry -> entry.getKey().startsWith(OWN)).forEach(entry ->
                    assertFalse(PLACE.matcher(entry.getValue().getAsString()).replaceAll("").matches(".*\\d.*"), code + ": " + entry.getKey()));
        }
    }

    @Test
    void noWordsAreLeftUnsaid() {
        Set<String> said = all().stream().map(TranslatableContents::getKey).filter(key -> key.startsWith(OWN)).collect(Collectors.toSet());
        said.addAll(MARK);
        assertEquals(lang("en_us").keySet().stream().filter(key -> key.startsWith(OWN)).collect(Collectors.toSet()), said);
    }

    @Test
    void everyHolidayIsThereWithItsDate() {
        Set<String> holidays = lang("en_us").keySet().stream().filter(key -> key.matches("hearthvalley\\.holiday\\.\\w+\\.todo"))
                .map(key -> key.replace(".todo", "")).collect(Collectors.toSet());
        assertEquals(7, holidays.size());
        assertTrue(all().stream().map(TranslatableContents::getKey).collect(Collectors.toSet()).containsAll(holidays));
        assertEquals(Component.translatable("hearthvalley.date.summer", 6), facts(false, true, new MayorBook.Day(25, "flowers")).date("flowers"));
        assertEquals(null, facts(false, true).date("remembrance"));
    }

    @Test
    void theClickIsTheOneInTheSettings() {
        assertEquals(Component.translatable("hearthvalley.help.click.shift"), facts(false, true).click());
        assertEquals(Component.translatable("hearthvalley.help.click.plain"), facts(true, true).click());
    }

    @Test
    void nothingIsSaidOfBonusesTheServerTurnedOff() {
        assertTrue(said(facts(false, true)).stream().anyMatch(said -> said.getKey().endsWith("village.bonuses")));
        assertFalse(said(facts(false, false)).stream().anyMatch(said -> said.getKey().endsWith("village.bonuses")));
    }

    @Test
    void allThatIsSaidStartsOnOneLineAndHeadingsStandOut() {
        HelpFacts facts = facts(false, true, new MayorBook.Day(25, "flowers"));
        for (HelpSections.Section section : HelpSections.ALL) {
            var said = section.entries().stream().collect(Collectors.partitioningBy(entry -> entry.words().of(facts) == null,
                    Collectors.mapping(entry -> HelpPage.indent(entry, facts), Collectors.toSet())));
            assertEquals(1, said.get(false).size(), section.id());
            assertTrue(said.get(false).iterator().next() > 0, section.id());
            assertTrue(Set.of(0).containsAll(said.get(true)), section.id());
        }
    }

    @Test
    void everyPictureExists() {
        HelpSections.ALL.stream().flatMap(section -> section.entries().stream()).map(HelpSections.Entry::picture).filter(Objects::nonNull)
                .filter(picture -> !picture.startsWith(HelpSections.NEED)).forEach(picture ->
                        assertNotNull(HelpSections.class.getResource("/assets/hearthvalley/textures/gui/" + picture + ".png"), picture));
    }
}
