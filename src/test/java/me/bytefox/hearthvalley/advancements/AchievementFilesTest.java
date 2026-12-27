package me.bytefox.hearthvalley.advancements;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

/** The advancements' files: the game reads each, and together they are the tree that was agreed on. */
class AchievementFilesTest {
    /** Each with the one it grows from, its frame and its name in both languages, as in the card HV-90. */
    private static final List<List<String>> TREE = List.of(
            List.of("root", "", "task", "Mayor Is Coming", "Староста близко"),
            List.of("first_talk", "root", "task", "A Friendly Hello", "Есть минутка?"),
            List.of("first_friend", "first_talk", "goal", "A Beautiful Friendship", "Начало прекрасной дружбы"),
            List.of("best_friend", "first_friend", "challenge", "To Infinity and Beyond", "Бесконечность не предел"),
            List.of("family", "best_friend", "challenge", "It's About Family", "Главное — семья"),
            List.of("friend_letter", "first_friend", "task", "You've Got Mail", "Вам письмо"),
            List.of("care", "first_friend", "task", "Someone's Got Your Back", "Соседи выручат"),
            List.of("learn_taste", "root", "task", "The Mayor Will Remember That", "Староста это запомнит"),
            List.of("loved_gift", "learn_taste", "goal", "My Precious", "Моя прелесть"),
            List.of("birthday", "learn_taste", "task", "The Cake Is Not a Lie", "Тортик — не ложь"),
            List.of("take_request", "root", "task", "Challenge Accepted", "Вызов принят"),
            List.of("be_there", "take_request", "task", "A Shoulder to Lean On", "Плечо рядом"),
            List.of("make_peace", "take_request", "goal", "Balance Restored", "Равновесие восстановлено"),
            List.of("all_requests", "make_peace", "goal", "This Is the Way", "Таков путь"),
            List.of("bouquet", "root", "task", "From the Garden with Love", "С клумбы с любовью"),
            List.of("all_seasons", "bouquet", "challenge", "Party Planning Committee", "Комитет по праздникам"));
    /** What the title's row has room for in the game's window: longer ones are cut. */
    private static final int TITLE = 163;

    private static JsonObject json(String path) throws Exception {
        try (var in = AchievementFilesTest.class.getResourceAsStream(path)) {
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static Advancement read(String id) throws Exception {
        return Advancement.CODEC.parse(RegistryOps.create(JsonOps.INSTANCE, RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY)),
                json("/data/hearthvalley/advancement/" + id + ".json")).getOrThrow();
    }

    private static String key(Component text) {
        return ((TranslatableContents) text.getContents()).getKey();
    }

    @Test
    void theGameReadsTheTreeAsItWasAgreedOn() throws Exception {
        JsonObject english = json("/assets/hearthvalley/lang/en_us.json");
        JsonObject russian = json("/assets/hearthvalley/lang/ru_ru.json");
        for (List<String> one : TREE) {
            String id = one.get(0);
            Advancement read = read(id);
            var display = read.display().orElseThrow();
            assertEquals(one.get(1), read.parent().map(parent -> parent.getPath()).orElse(""), id);
            assertTrue(read.parent().stream().allMatch(parent -> parent.getNamespace().equals("hearthvalley")), id);
            assertEquals(AdvancementType.valueOf(one.get(2).toUpperCase(java.util.Locale.ROOT)), display.getType(), id);
            assertEquals("advancements.hearthvalley." + id + ".title", key(display.getTitle()));
            assertEquals("advancements.hearthvalley." + id + ".description", key(display.getDescription()));
            assertEquals(one.get(3), english.get(key(display.getTitle())).getAsString());
            assertEquals(one.get(4), russian.get(key(display.getTitle())).getAsString());
            assertTrue(english.has(key(display.getDescription())) && russian.has(key(display.getDescription())), id);
            assertFalse(display.getIcon().is(Items.AIR), id);
            assertEquals(id.equals("root"), display.getBackground().isPresent(), "the tab's background is the root's");
            assertFalse(display.isHidden(), id);
            assertEquals(net.minecraft.advancements.AdvancementRewards.EMPTY, read.rewards(), id + " gives nothing");
        }
    }

    @Test
    void theCodeGivesWhatTheFilesAskFor() throws Exception {
        assertEquals(TREE.stream().map(one -> one.get(0)).collect(Collectors.toSet()),
                Arrays.stream(Achievement.values()).map(Achievement::id).collect(Collectors.toSet()));
        for (Achievement achievement : Achievement.values()) {
            Advancement read = read(achievement.id());
            assertEquals(Set.copyOf(achievement.criteria()), read.criteria().keySet(), achievement.id());
            assertEquals(achievement.criteria().size(), read.requirements().size(), achievement.id() + " asks for each of them");
        }
        Path folder = Path.of(AchievementFilesTest.class.getResource("/data/hearthvalley/advancement").toURI());
        try (var files = Files.list(folder)) {
            assertEquals(Achievement.values().length, files.count(), "no file is left over");
        }
    }

    /** By the game's own font for Latin letters; Cyrillic ones are no wider than six pixels, but for a few. */
    @Test
    void theNamesFitTheWindow() {
        Map<String, Integer> wide = new TreeMap<>();
        for (List<String> one : TREE) {
            for (String title : one.subList(3, 5)) {
                int width = title.codePoints().map(letter -> letter == ' ' ? 4 : "ilI.,'!|".indexOf(letter) >= 0 ? 4 : "жшщюыфмдц—ЖШЩЮЫФМДЦ".indexOf(letter) >= 0 ? 8 : 6).sum();
                if (width > TITLE) {
                    wide.put(title, width);
                }
            }
        }
        assertEquals(Map.of(), wide);
    }
}
