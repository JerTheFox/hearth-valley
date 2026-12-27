package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.admin.RequestCommands;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.requests.Answer;
import me.bytefox.hearthvalley.requests.Difficulty;
import me.bytefox.hearthvalley.requests.Errand;
import me.bytefox.hearthvalley.requests.Request;
import me.bytefox.hearthvalley.requests.RequestKind;
import me.bytefox.hearthvalley.requests.RequestState;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** {@code /hearthvalley request} with a long list, and how long what is over stays in the world. */
class RequestListScenariosTest {
    /** A message carries its text as one string, and the game writes no longer one. */
    private static final int MESSAGE = 65_535;

    private static final Errand FAVOUR = new Errand() {
        @Override
        public String id() {
            return "favour";
        }

        @Override
        public Optional<RequestKind> kind() {
            return Optional.of(RequestKind.CHECK_ON);
        }

        @Override
        public boolean possible(ICitizenData author, Difficulty difficulty) {
            return true;
        }

        @Override
        public void begin(ICitizenData author, Request request) {
        }
    };

    private Stage stage;
    private ICitizenData anna;
    private ICitizenData bert;

    @BeforeEach
    void open() throws ReflectiveOperationException {
        stage = new Stage("Anna", "Bert", "Cora");
        anna = stage.citizens.get(0);
        bert = stage.citizens.get(1);
        stage.errands(FAVOUR);
    }

    @AfterEach
    void close() {
        assertEquals(List.of(), stage.warnings);
        stage.close();
    }

    private List<Request> kept() {
        return stage.requests.requests.in(ColonyKey.of(stage.colony));
    }

    private String told(List<Request> requests) {
        return RequestCommands.list(stage.requests, "Oakvale", requests);
    }

    private Request asked(ICitizenData author) {
        return stage.requests.requests.ask(author, FAVOUR, Difficulty.EASY).orElseThrow();
    }

    /** Asks and is closed so many times, each with a number of its own. */
    private void over(ICitizenData author, int times) {
        for (int i = 1; i <= times; i++) {
            Request request = asked(author);
            request.data().putString("what", "no. " + i + ".");
            stage.requests.requests.close(request, "command");
        }
    }

    @ParameterizedTest
    @EnumSource(RequestState.class)
    void fiveHundredFitAMessageWhateverTheirState(RequestState state) {
        for (int letters : new int[] {10, 300, 5_000}) {
            Request request = mock(Request.class);
            CompoundTag data = new CompoundTag();
            data.putString("what", "\u0436".repeat(letters));
            when(request.state()).thenReturn(state);
            when(request.author()).thenReturn("\u0410\u043d\u043d\u0430");
            when(request.kind()).thenReturn("gone");
            when(request.ending()).thenReturn("");
            when(request.difficulty()).thenReturn(Difficulty.HARD);
            when(request.taker()).thenReturn(new UUID(0, 1));
            when(request.data()).thenReturn(data);
            when(request.reward()).thenReturn(new CompoundTag());
            String told = told(Collections.nCopies(500, request));
            int bytes = told.getBytes(StandardCharsets.UTF_8).length;
            assertTrue(bytes < MESSAGE, bytes + " bytes with " + letters + " letters each");
            assertTrue(told.contains(" more "), told.substring(told.length() - 100));
        }
    }

    @Test
    void theOpenAndTheLastFiveThatAreOverAreShownAndTheRestCounted() {
        over(anna, 178);
        asked(anna);
        asked(bert);
        List<String> lines = told(kept()).lines().toList();
        assertEquals("Oakvale: 2 open, 178 over", lines.getFirst());
        assertEquals(List.of(" Anna: easy favour, free", " Bert: easy favour, free"),
                lines.subList(1, 3).stream().map(line -> line.substring(0, line.indexOf(", asked"))).toList());
        for (int i = 0; i < 5; i++) {
            assertTrue(lines.get(3 + i).contains("no. " + (174 + i) + "."), lines.get(3 + i));
        }
        assertEquals(" and 173 more over", lines.get(8));
        assertEquals(9, lines.size());
    }

    @Test
    void aShortListIsShownWhole() {
        assertEquals("Oakvale: no requests", told(kept()));
        over(anna, 5);
        asked(anna);
        String told = told(kept());
        assertEquals(7, told.lines().count(), told);
        assertFalse(told.contains(" more "), told);
    }

    /** What is over goes as the day ends; a refused one with its term, one that was failed when its taker hears of it or in two weeks. */
    @Test
    void whatIsOverDoesntPileUpInTheWorldNorInTheBook() {
        over(anna, 178);
        Request refused = asked(anna);
        stage.requests.talk.answer(stage.player, refused.id(), Answer.DECLINE);
        Request failed = asked(bert);
        stage.requests.talk.answer(stage.player, failed.id(), Answer.TAKE);
        stage.requests.requests.fail(failed);
        assertEquals(180, kept().size());
        List<Integer> left = new ArrayList<>();
        for (int day = 1; day <= 14; day++) {
            stage.nextDay();
            left.add((int) kept().stream().filter(request -> !request.state().open()).count());
        }
        assertEquals(List.of(2, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 0), left);
    }
}
