package me.bytefox.hearthvalley.scenarios;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.api.event.ColonyDeleted;
import me.bytefox.hearthvalley.requests.Answer;
import me.bytefox.hearthvalley.requests.Difficulty;
import me.bytefox.hearthvalley.requests.Ending;
import me.bytefox.hearthvalley.requests.Errand;
import me.bytefox.hearthvalley.requests.Request;
import me.bytefox.hearthvalley.requests.RequestData;
import me.bytefox.hearthvalley.village.Cohesion;
import me.bytefox.hearthvalley.village.CohesionTable.Outcomes;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What becomes of the colony's requests, in its cohesion (decision-67). */
class RequestCohesionScenariosTest {
    private Stage stage;

    /** One that is done when the test says so. */
    private static final Errand FAVOUR = new Errand() {
        @Override
        public String id() {
            return "favour";
        }

        @Override
        public boolean possible(ICitizenData author, Difficulty difficulty) {
            return true;
        }

        @Override
        public void begin(ICitizenData author, Request request) {
        }

        @Override
        public Optional<String> over(Request request, com.minecolonies.api.colony.IColony colony) {
            return Optional.empty();
        }
    };

    @BeforeEach
    void open() throws ReflectiveOperationException {
        String[] names = new String[24];
        for (int i = 0; i < names.length; i++) {
            names[i] = "C" + i + " X";
        }
        stage = new Stage(names);
        stage.requests.errands.add(FAVOUR);
    }

    @AfterEach
    void close() {
        assertEquals(List.of(), stage.warnings);
        stage.close();
    }

    private Request asked(int citizen) {
        return stage.requests.requests.ask(stage.citizens.get(citizen), FAVOUR, Difficulty.EASY).orElseThrow();
    }

    private Request taken(int citizen) {
        Request request = asked(citizen);
        stage.requests.talk.answer(stage.player, request.id(), Answer.TAKE);
        return request;
    }

    private void done(int citizen) {
        Request request = taken(citizen);
        stage.requests.requests.done(request);
        stage.requests.talk.answer(stage.player, request.id(), Answer.SHOWN);
        // Only what the request itself adds is looked at here, not the friendship it brings.
        UUID player = stage.player.getUUID();
        ICitizenData author = stage.citizens.get(citizen);
        stage.friendship.change(author, player, -stage.friendship.rapport(author, player));
    }

    private Outcomes lately() {
        return score().requests();
    }

    private Cohesion.Score score() {
        return stage.cohesion.score(stage.colony);
    }

    /** The day ends, played in the colony. */
    private void playedDay() {
        stage.requests.days.stayed(stage.player, stage.calendarTable.nearTicks());
        stage.nextDay();
    }

    @Test
    void theFirstOnesDoneBringOnlyAPartOfTheBonus() {
        assertEquals(45, score().value());
        done(0);
        assertEquals(48, score().value(), "one of ten at least");
        done(1);
        assertEquals(51, score().value());
        for (int i = 2; i < 5; i++) {
            done(i);
        }
        assertEquals(60, score().value(), "half of ten: all of it");
        done(5);
        assertEquals(60, score().value());
        assertEquals(new Outcomes(6, 0, 0, 6), lately());
    }

    @Test
    void whatNobodyAnsweredTakesOnlyPastHalf() {
        for (int i = 0; i < 5; i++) {
            asked(i);
        }
        playedDay();
        playedDay();
        assertEquals(new Outcomes(0, 5, 0, 5), lately());
        assertEquals(45, score().value(), "half of ten without an answer costs nothing");
        for (int i = 5; i < 10; i++) {
            asked(i);
        }
        playedDay();
        playedDay();
        assertEquals(40, score().value(), "all of them without an answer");
    }

    @Test
    void sayingNoIsAnAnswer() {
        for (int i = 0; i < 10; i++) {
            stage.requests.talk.answer(stage.player, asked(i).id(), Answer.DECLINE);
        }
        playedDay();
        playedDay();
        assertEquals(new Outcomes(0, 0, 0, 10), lately());
        assertEquals(45, score().value());
        Request request = taken(10);
        stage.requests.talk.answer(stage.player, request.id(), Answer.GIVE_UP);
        stage.requests.talk.answer(stage.player, request.id(), Answer.SURE);
        assertEquals(new Outcomes(0, 0, 0, 11), lately(), "giving up a taken one isn't failing it");
    }

    @Test
    void failedOnesWeighByTheirShare() {
        stage.requests.requests.fail(taken(0));
        assertEquals(new Outcomes(0, 0, 1, 1), lately());
        assertEquals(43, score().value(), "one of ten: two of the five");
        stage.requests.requests.fail(taken(1));
        stage.requests.requests.fail(taken(2));
        assertEquals(40, score().value(), "past a quarter: all five");
    }

    @Test
    void oneClosedWithoutPenaltyIsNeitherGoodNorBad() {
        stage.requests.requests.close(asked(0), Ending.NEEDED_GONE);
        stage.requests.requests.close(taken(1), Ending.AUTHOR_GONE);
        stage.requests.requests.close(taken(2), Ending.TAKER_GONE);
        assertEquals(Outcomes.NONE, lately());
        assertEquals(45, score().value());
    }

    @Test
    void daysNobodyPlayedDontCount() {
        done(0);
        for (int day = 0; day < 40; day++) {
            stage.nextDay();
        }
        assertEquals(1, lately().done(), "nobody was in the colony");
        for (int day = 0; day < 27; day++) {
            playedDay();
        }
        assertEquals(1, lately().done());
        playedDay();
        assertEquals(Outcomes.NONE, lately(), "28 days played");
    }

    @Test
    void whatRunsOutWithNobodyThereWasntIgnored() {
        asked(0);
        stage.nextDay();
        stage.nextDay();
        assertEquals(Outcomes.NONE, lately());
    }

    @Test
    void itSurvivesARestartAndGoesWithTheColony() {
        done(0);
        playedDay();
        stage.requests.requests.fail(taken(1));
        CompoundTag saved = stage.requestData.save(new CompoundTag(), RegistryAccess.EMPTY);
        RequestData read = RequestData.factory().deserializer().apply(saved, RegistryAccess.EMPTY);
        stage.requests.requests.attach(read);
        assertEquals(new Outcomes(1, 0, 1, 2), lately());
        stage.events.post(new ColonyDeleted(Stage.COLONY));
        assertEquals(Outcomes.NONE, lately());
    }
}
