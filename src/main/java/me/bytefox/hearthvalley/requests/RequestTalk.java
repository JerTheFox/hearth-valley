package me.bytefox.hearthvalley.requests;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.personality.PersonalityService;
import me.bytefox.hearthvalley.voice.LineBook;
import me.bytefox.hearthvalley.voice.Tone;
import me.bytefox.hearthvalley.voice.Voice;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * The talk about a request in MineColonies' window: what the colonist says to whom, and what comes of an answer. The
 * player's side only shows it and sends the answer, so everything is looked at anew here: that the player is of the colony
 * and close by, that the request is still what they saw. Lines are picked by the request, so they don't change while one
 * looks. Server thread only.
 */
public final class RequestTalk {
    private static final String OCCASION = "request.";

    /**
     * What the window shows after an answer.
     *
     * @param answers the buttons; none closes the window
     */
    public record Reply(UUID request, Component words, List<Answer> answers) {
        /** Nothing to say: the window closes. */
        static Reply close(UUID request) {
            return new Reply(request, Component.empty(), List.of());
        }

        public boolean closes() {
            return answers.isEmpty();
        }
    }

    private final Requests requests;
    private final RequestWorld world;
    private final PersonalityService personalities;
    private final LineBook lines;
    /** Which of their requests each player was just asked whether they are sure to give up. */
    private final Map<UUID, UUID> unsure = new HashMap<>();

    public RequestTalk(Requests requests, RequestWorld world, PersonalityService personalities, LineBook lines) {
        this.requests = requests;
        this.world = world;
        this.personalities = personalities;
        this.lines = lines;
    }

    // What there is to see

    /**
     * What the colonist has to say of requests, to whomever: first to the takers of those they are part of, then of their
     * own, what is open before what is over.
     */
    public List<WindowEntry> entries(ICitizenData author) {
        List<WindowEntry> entries = new ArrayList<>();
        requests.in(ColonyKey.of(author.getColony())).forEach(request -> meeting(author, request).ifPresent(entries::add));
        requests.of(author).stream().sorted(Comparator.comparing((Request request) -> !request.state().open()))
                .forEach(request -> entry(author, request).ifPresent(entries::add));
        return entries;
    }

    /** The colonist as a part of a request somebody has taken; an author among them can still be told that nothing will come of it. */
    private Optional<WindowEntry> meeting(ICitizenData citizen, Request request) {
        return met(citizen, request).map(meeting -> {
            List<Answer> answers = new ArrayList<>(meeting.answers());
            if (request.isOf(citizen.getId())) {
                answers.add(Answer.GIVE_UP);
            }
            return new WindowEntry(request.id(), WindowEntry.Mark.TAKEN, List.of(request.taker()), say(citizen, request, meeting.occasion()),
                    Optional.empty(), List.copyOf(answers), meeting.tells());
        });
    }

    private Optional<Meeting> met(ICitizenData citizen, Request request) {
        Errand errand = requests.errand(request);
        return request.state() != RequestState.TAKEN || errand == null ? Optional.empty() : errand.meeting(request, citizen);
    }

    private Optional<WindowEntry> entry(ICitizenData author, Request request) {
        Errand errand = requests.errand(request);
        if (errand == null) {
            return Optional.empty();
        }
        String topic = "." + errand.topic(request);
        List<UUID> taker = Stream.ofNullable(request.taker()).toList();
        return Optional.ofNullable(switch (request.state()) {
            case FREE -> new WindowEntry(request.id(), WindowEntry.Mark.OFFER, asked(author), say(author, request, "offer" + topic),
                    errand.need(request), List.of(Answer.TAKE, Answer.DECLINE), false);
            case TAKEN -> request.ready()
                    ? new WindowEntry(request.id(), WindowEntry.Mark.READY, taker, say(author, request, "ready" + topic),
                            errand.need(request), List.of(Answer.HAND_OVER, Answer.STILL), false)
                    : new WindowEntry(request.id(), WindowEntry.Mark.TAKEN, taker, say(author, request, request.bag().worn() ? "worn" : "remind" + topic),
                            errand.need(request), List.of(Answer.STILL, request.bag().lost() ? Answer.LOST : Answer.GIVE_UP), false);
            // Thanks come with the reward: it is handed in as the window opens, so closing it loses nothing.
            case DONE -> new WindowEntry(request.id(), WindowEntry.Mark.READY, taker, say(author, request, "thanks" + topic),
                    Optional.empty(), List.of(Answer.WELCOME), true);
            case FAILED -> request.told ? null : new WindowEntry(request.id(), WindowEntry.Mark.NONE, taker,
                    say(author, request, "failed"), Optional.empty(), List.of(Answer.OK), true);
            case HANDED_IN, CLOSED -> null;
        });
    }

    /** Those of the colony the colonist asks: nobody who let them down lately. */
    private List<UUID> asked(ICitizenData author) {
        return author.getColony().getPermissions().getPlayers().keySet().stream()
                .filter(player -> Colonies.member(author.getColony(), player) && requests.asks(author, player)).toList();
    }

    private Component say(ICitizenData author, Request request, String occasion) {
        Voice voice = Voice.of(author, personalities.archetype(author));
        return lines.fixed(OCCASION + occasion, voice, Tone.PLAIN, request.id().getLeastSignificantBits()).<Component>map(lines::words)
                .orElse(Component.empty());
    }

    // What the player answers

    /** What the player answered the author, and what the window shows then. */
    public Reply answer(ServerPlayer player, UUID id, Answer answer) {
        Request request = requests.get(id);
        return request == null ? Reply.close(id) : answer(player, id, Citizens.numberOf(request.citizen()), answer);
    }

    /** What the player answered one of the request's people, by their number, and what the window shows then. */
    public Reply answer(ServerPlayer player, UUID id, int citizenId, Answer answer) {
        boolean sure = id.equals(unsure.remove(player.getUUID())) && answer == Answer.SURE;
        Request request = requests.get(id);
        ICitizenData author = request == null ? null : requests.author(request);
        ICitizenData citizen = author == null ? null : author.getColony().getCitizenManager().getCivilian(citizenId);
        if (citizen == null || !Colonies.member(author.getColony(), player.getUUID()) || !world.near(citizen, player) || !world.awake(citizen)) {
            return Reply.close(id);
        }
        if (request.state().open() && !requests.stands(request)) {
            // They thought better of it a moment ago.
            return Reply.close(id);
        }
        Optional<Meeting> meeting = request.isBy(player.getUUID()) ? met(citizen, request) : Optional.empty();
        if (meeting.filter(met -> met.answers().contains(answer) && answer.asks() || met.tells() && answer == Answer.SHOWN).isPresent()) {
            return requests.errand(request).answered(request, citizen, player, answer)
                    .map(said -> new Reply(id, say(citizen, request, said.occasion()), said.answers())).orElse(Reply.close(id));
        }
        if (!request.isOf(citizenId)) {
            return Reply.close(id);
        }
        if (request.state() == RequestState.FREE) {
            return requests.asks(author, player.getUUID()) ? free(player, author, request, answer) : Reply.close(id);
        }
        if (!request.isBy(player.getUUID())) {
            boolean late = request.state().open() && (answer == Answer.TAKE || answer == Answer.DECLINE);
            return late ? reply(author, request, "taken", Answer.OK) : Reply.close(id);
        }
        return answer == Answer.SURE && !sure ? Reply.close(id) : own(player, author, request, answer);
    }

    private Reply free(ServerPlayer player, ICitizenData author, Request request, Answer answer) {
        if (answer == Answer.DECLINE) {
            requests.decline(request, player);
            return reply(author, request, "declined", Answer.OK);
        }
        if (answer != Answer.TAKE) {
            return Reply.close(request.id());
        }
        return switch (requests.take(request, player)) {
            case TAKEN -> reply(author, request, "agreed." + topic(request), Answer.OK);
            case BUSY -> reply(author, request, "busy", Answer.OK);
            case LATE -> reply(author, request, "taken", Answer.OK);
            case REFUSED -> Optional.ofNullable(requests.errand(request)).flatMap(errand -> errand.refuses(request, player))
                    .map(why -> reply(author, request, why, Answer.OK)).orElse(Reply.close(request.id()));
        };
    }

    private Reply own(ServerPlayer player, ICitizenData author, Request request, Answer answer) {
        switch (request.state()) {
            case TAKEN -> {
                if (answer == Answer.GIVE_UP || answer == Answer.LOST) {
                    if (requests.look(request, player)) {
                        requests.changed(request);
                    }
                    unsure.put(player.getUUID(), request.id());
                    Errand errand = requests.errand(request);
                    boolean back = errand != null && errand.lends() && !request.bag().lost();
                    return reply(author, request, back ? "drop.return" : "drop.ask", Answer.SURE, Answer.TRY_AGAIN);
                }
                if (answer == Answer.SURE) {
                    requests.giveUp(request, player);
                    return reply(author, request, request.state() == RequestState.FAILED ? "drop.lost" : "drop.done", Answer.OK);
                }
                if (answer == Answer.HAND_OVER) {
                    return requests.handOver(request, player) ? reply(author, request, "thanks." + topic(request), Answer.WELCOME)
                            : reply(author, request, "remind." + topic(request), Answer.STILL, Answer.GIVE_UP);
                }
            }
            case DONE -> {
                if (answer == Answer.SHOWN) {
                    requests.handIn(request, player);
                }
            }
            case FAILED -> {
                if (answer == Answer.SHOWN) {
                    requests.told(request);
                }
            }
            default -> { }
        }
        return Reply.close(request.id());
    }

    private String topic(Request request) {
        Errand errand = requests.errand(request);
        return errand == null ? request.kind() : errand.topic(request);
    }

    private Reply reply(ICitizenData author, Request request, String occasion, Answer... answers) {
        return new Reply(request.id(), say(author, request, occasion), List.of(answers));
    }
}
