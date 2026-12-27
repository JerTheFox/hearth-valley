package me.bytefox.hearthvalley.scenarios;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.requests.Answer;
import me.bytefox.hearthvalley.requests.Difficulty;
import me.bytefox.hearthvalley.requests.Errand;
import me.bytefox.hearthvalley.requests.Request;
import me.bytefox.hearthvalley.requests.RequestKind;
import me.bytefox.hearthvalley.requests.RequestSimulation;
import me.bytefox.hearthvalley.requests.RequestState;

/** The stage's player lives with the colony's requests in one of the ways of {@link RequestSimulation}, by the mod's own code. */
final class RequestPlayer {
    /** What is left of one that was taken. */
    private static final class Work {
        double minutes;
        boolean dropped;
        final int[] wrong = new int[2];
        final boolean[] right = new boolean[2];
    }

    private final Stage stage;
    private final RequestSimulation.Way way;
    private final Random random;
    private final Map<UUID, Work> works = new HashMap<>();

    RequestPlayer(Stage stage, RequestSimulation.Way way, int seed) {
        this.stage = stage;
        this.way = way;
        this.random = new Random(seed);
        for (RequestKind kind : RequestKind.values()) {
            // By the same id as the mod's own, so in their place.
            stage.requests.errands.add(new Errand() {
                @Override
                public String id() {
                    return kind.id();
                }

                @Override
                public java.util.Optional<RequestKind> kind() {
                    return java.util.Optional.of(kind);
                }

                @Override
                public boolean possible(ICitizenData author, Difficulty difficulty) {
                    return RequestSimulation.possible(kind, difficulty, stage.citizens.size());
                }

                @Override
                public void begin(ICitizenData author, Request request) {
                }
            });
        }
    }

    private boolean chance(double chance) {
        return random.nextDouble() < chance;
    }

    private void answer(Request request, Answer answer) {
        stage.requests.talk.answer(stage.player, request.id(), answer);
    }

    /** What the player does about requests in a day in the colony. */
    void day() {
        stage.requests.days.stayed(stage.player, stage.calendarTable.nearTicks());
        for (Request request : stage.requests.requests.in(Stage.COLONY)) {
            if (request.state() != RequestState.FREE || !chance(way.notices())) {
                continue;
            }
            if (chance(way.takes()[request.difficulty().ordinal()])) {
                answer(request, Answer.TAKE);
                if (request.state() == RequestState.TAKEN) {
                    Work work = new Work();
                    work.minutes = RequestSimulation.minutes(RequestKind.valueOf(request.kind().toUpperCase(java.util.Locale.ROOT)), request.difficulty());
                    work.dropped = chance(way.drops());
                    works.put(request.id(), work);
                }
            } else if (chance(way.refuses())) {
                answer(request, Answer.DECLINE);
            }
        }
        work(chance(way.works()) ? way.minutes() : 0);
    }

    private void work(double minutes) {
        List<Request> taken = stage.requests.requests.in(Stage.COLONY).stream().filter(request -> request.state() == RequestState.TAKEN)
                .sorted(Comparator.comparingInt(stage.requests.requests::daysLeft)).toList();
        for (Request request : taken) {
            Work work = works.get(request.id());
            if (work.dropped) {
                answer(request, Answer.GIVE_UP);
                answer(request, Answer.SURE);
                continue;
            }
            double spent = Math.min(minutes, work.minutes);
            minutes -= spent;
            work.minutes -= spent;
            if (spent > 0 && work.minutes <= 0 && (!request.kind().equals(RequestKind.RECONCILE.id()) || reconciled(request, work))) {
                stage.requests.requests.done(request);
                answer(request, Answer.SHOWN);
            }
        }
    }

    /** A visit to both: each guessed or not; the third wrong guess fails it. */
    private boolean reconciled(Request request, Work work) {
        for (int i = 0; i < 2; i++) {
            if (!work.right[i]) {
                work.right[i] = work.wrong[i] >= 2 || chance(way.guess()[work.wrong[i]]);
                work.wrong[i] += work.right[i] ? 0 : 1;
            }
        }
        if (work.wrong[0] + work.wrong[1] >= 3) {
            stage.requests.requests.fail(request);
            return false;
        }
        work.minutes = RequestSimulation.ANOTHER_VISIT;
        return work.right[0] && work.right[1];
    }
}
