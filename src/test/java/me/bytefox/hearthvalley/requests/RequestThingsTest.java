package me.bytefox.hearthvalley.requests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.bytefox.hearthvalley.content.ContentLibrary;
import me.bytefox.hearthvalley.gifts.GiftTastes;
import me.bytefox.hearthvalley.personality.Archetype;
import me.bytefox.hearthvalley.personality.Archetypes;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The lists of things are those agreed on: there is something for everyone, and it is in the game and has its line. */
class RequestThingsTest {
    private static final String BUNDLED = ContentLibrary.bundled(RequestThings.FILE);

    private static RequestThings things;

    @BeforeAll
    static void game() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        things = RequestThings.parse(BUNDLED);
    }

    private static Stream<RequestThings.Thing> brought() {
        return Stream.of(things.bring().jobs().values().stream(), things.bring().characters().values().stream(), Stream.of(things.bring().anyone()))
                .flatMap(lists -> lists).flatMap(lists -> lists.byDifficulty().values().stream()).flatMap(java.util.List::stream);
    }

    private static Stream<RequestThings.Thing> taken() {
        return Stream.concat(things.deliver().jobs().values().stream(), Stream.of(things.deliver().anyone())).flatMap(java.util.List::stream);
    }

    @Test
    void everyJobHasSomethingToAskAndToGive() {
        Set<String> jobs = new TreeSet<>(JsonParser.parseString(ContentLibrary.bundled(GiftTastes.FILE)).getAsJsonObject().getAsJsonObject("jobs").keySet());
        // MineColonies' pupils are children, and children ask for nothing.
        jobs.remove("pupil");
        assertEquals(jobs, new TreeSet<>(things.bring().jobs().keySet()));
        assertEquals(jobs, new TreeSet<>(things.deliver().jobs().keySet()));
        things.bring().jobs().forEach((job, lists) -> {
            for (Difficulty difficulty : Difficulty.values()) {
                assertFalse(lists.of(difficulty).isEmpty(), job + " " + difficulty);
            }
        });
        things.deliver().jobs().forEach((job, list) -> assertFalse(list.isEmpty(), job));
    }

    @Test
    void everyCharacterHasListsOfTheirOwn() {
        Set<String> characters = Archetypes.parse(ContentLibrary.bundled(Archetypes.FILE)).stream().map(Archetype::id).collect(Collectors.toSet());
        assertEquals(characters, things.bring().characters().keySet());
        things.bring().characters().forEach((character, lists) -> {
            assertFalse(lists.of(Difficulty.EASY).isEmpty(), character);
            assertFalse(lists.of(Difficulty.MEDIUM).isEmpty(), character);
            assertTrue(lists.of(Difficulty.HARD).isEmpty(), character + ": a hard one is by the job");
        });
    }

    @Test
    void everyThingIsInTheGame() {
        Stream.concat(brought(), taken()).forEach(thing -> assertTrue(thing.item().isPresent(), thing.id()));
        things.bring().nether().forEach(id -> assertTrue(brought().anyMatch(thing -> thing.id().equals(id)), id));
    }

    @Test
    void everyThingToBringHasItsLines() throws java.io.IOException {
        for (String language : new String[] {"en_us", "ru_ru"}) {
            JsonObject lang;
            try (var in = new InputStreamReader(getClass().getResourceAsStream("/assets/hearthvalley/lang/" + language + ".json"), StandardCharsets.UTF_8)) {
                lang = JsonParser.parseReader(in).getAsJsonObject();
            }
            Set<String> without = new HashSet<>();
            brought().map(thing -> thing.id().replace("minecraft:", "")).filter(id -> !lang.has("hearthvalley.line.request.offer.bring." + id + ".1"))
                    .forEach(without::add);
            assertEquals(Set.of(), without, language);
        }
    }

    /** The author's things must fit into a bag, and none is worth taking the request for. */
    @Test
    void whatIsGivenToOthersIsSmall() {
        taken().forEach(thing -> assertTrue(thing.count() * 3 <= new net.minecraft.world.item.ItemStack(thing.item().orElseThrow()).getMaxStackSize()
                || thing.count() <= 2, thing.toString()));
    }

    @Test
    void aBrokenFileOrOneForOtherRulesGivesWayToTheModsOwn() {
        assertEquals(things, RequestThings.parse("{"));
        assertEquals(things, RequestThings.parse("{}"));
        assertEquals(things, RequestThings.parse(BUNDLED.replace("\"format\": 1", "\"format\": 2")));
        assertEquals(things, RequestThings.parse(BUNDLED.replaceFirst("(\"minecraft:[a-z_]+\": )\\d+", "$10")));
        assertEquals(things, RequestThings.parse(BUNDLED.replaceFirst("(\"minecraft:[a-z_]+\": )\\d+", "$1100")));
    }

    @Test
    void theFilesListsAreUsedAndUnknownThingsLeftOut() {
        RequestThings edited = RequestThings.parse(BUNDLED.replaceFirst("\"minecraft:[a-z_]+\": \\d+", "\"nosuchmod:pie\": 3"));
        assertEquals(1, Stream.of(edited.bring().jobs(), Map.of("", edited.bring().anyone()), edited.bring().characters()).flatMap(map -> map.values().stream())
                .flatMap(lists -> lists.byDifficulty().values().stream()).flatMap(java.util.List::stream).filter(thing -> thing.item().isEmpty()).count());
    }
}
