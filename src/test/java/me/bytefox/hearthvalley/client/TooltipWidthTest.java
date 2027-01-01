package me.bytefox.hearthvalley.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;
import java.util.regex.Pattern;

import com.google.gson.JsonObject;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.bonus.ColonyEffects;
import me.bytefox.hearthvalley.bonus.ColonyLife;
import me.bytefox.hearthvalley.bonus.Effect;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

/** A tooltip is two lines at most, and each fits on the usual screen in both languages: Minecraft would break a longer one. */
class TooltipWidthTest {
    /** A full screen at the usual scale, without a tooltip's frame and its distance from the mouse. In a small window (320) Minecraft breaks the longest. */
    private static final int ROOM = 480 - 24;
    private static final List<String> LANGUAGES = List.of("en_us", "ru_ru");
    private static final Pattern TIP = Pattern.compile("hearthvalley\\.(?!configuration)(.*\\.(tip|tooltip)(\\..*)?|gift\\.hint\\..*|present_box\\.how\\..*"
            + "|menu\\.(again|praise\\.none).*|book\\.sort(\\..*\\.then)?|book\\.need\\.hide.*|mood\\.why\\..*)");
    private static final Pattern PLACE = Pattern.compile("%(?:(\\d)\\$)?s");

    private static String said(JsonObject lang, Component words) {
        StringBuilder said = new StringBuilder();
        if (words.getContents() instanceof TranslatableContents contents) {
            int[] next = {0};
            said.append(PLACE.matcher(lang.get(contents.getKey()).getAsString()).replaceAll(place -> {
                Object arg = contents.getArgs()[place.group(1) == null ? next[0]++ : Integer.parseInt(place.group(1)) - 1];
                return java.util.regex.Matcher.quoteReplacement(arg instanceof Component inner ? said(lang, inner) : arg.toString());
            }).replace("%%", "%"));
        } else {
            words.getContents().visit(text -> {
                said.append(text);
                return java.util.Optional.empty();
            });
        }
        words.getSiblings().forEach(sibling -> said.append(said(lang, sibling)));
        return said.toString();
    }

    private static void fits(String code, String key, String text) {
        for (String line : text.split("\n")) {
            assertTrue(FontWidths.width(line) <= ROOM, code + " " + key + ", " + FontWidths.width(line) + " wide: " + line);
        }
    }

    @Test
    void everyTooltipFits() throws IOException {
        for (String code : LANGUAGES) {
            var tips = FontWidths.lang(code).entrySet().stream().filter(entry -> TIP.matcher(entry.getKey()).matches()).toList();
            assertTrue(tips.size() > 40, "only " + tips.size() + " tooltips found");
            tips.forEach(entry -> fits(code, entry.getKey(), PLACE.matcher(entry.getValue().getAsString()).replaceAll("24").replace("%%", "%")));
        }
    }

    @Test
    void cohesionTakesTwoLinesAtMost() throws IOException {
        Effect good = new Effect(0.05, 0.1, 0.05);
        Effect top = new Effect(0.08, 0.2, 0.1);
        for (boolean open : new boolean[] {false, true}) {
            for (int cohesion : new int[] {10, 39, 40, 70, 95}) {
                Effect now = cohesion < 40 ? ColonyEffects.low(good) : cohesion < 65 ? Effect.NONE : cohesion < 90 || !open ? good : top;
                MayorBook.Village village = new MayorBook.Village("Bytefox", 1, cohesion, "", 0, 5, "calm", "", 1, 0, 0, 0,
                        List.of(), List.of(), 0, List.of(), 0, List.of(), List.of(), List.of(), now, new ColonyLife.Steps(good, top, open), null);
                List<Component> lines = VillageTab.steps(village);
                assertTrue(lines.size() <= 2, lines.toString());
                assertEquals(cohesion < 40, lines.toString().contains("step.slow"), "why the work is slower, below 40 alone: " + cohesion);
                assertEquals(!open && cohesion >= 40, lines.toString().contains("strong_community"), "the research is named while it is needed");
                List<Component> mark = VillageTab.low(village);
                assertEquals(2, mark.size());
                for (String code : LANGUAGES) {
                    JsonObject lang = FontWidths.lang(code);
                    lines.forEach(line -> fits(code, "cohesion", said(lang, line)));
                    mark.forEach(line -> fits(code, "the mark at 40", said(lang, line)));
                }
            }
        }
    }

    @Test
    void theGiftBoxIsExplainedInTwoLines() throws IOException {
        for (String code : LANGUAGES) {
            assertEquals(2, FontWidths.lang(code).keySet().stream().filter(key -> key.startsWith("hearthvalley.present_box.how.")).count(), code);
        }
    }
}
