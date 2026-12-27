package me.bytefox.hearthvalley.requests;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.afterlife.Afterlife;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.ColonistDied;
import me.bytefox.hearthvalley.api.event.ColonyDeleted;
import me.bytefox.hearthvalley.api.event.RequestAsked;
import me.bytefox.hearthvalley.api.event.RequestClosed;
import me.bytefox.hearthvalley.api.event.RequestDone;
import me.bytefox.hearthvalley.api.event.RequestFailed;
import me.bytefox.hearthvalley.api.event.RequestHandedIn;
import me.bytefox.hearthvalley.api.event.RequestTaken;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.Guarded;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.village.CohesionTable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

/**
 * The colonists' requests of every kind, and the only place where one goes from free to taken, done and handed in, fails or
 * is closed. Each step looks first where the request is, so of two players one takes it and nobody is rewarded twice. Who
 * may speak to whom is {@link RequestTalk}'s to say, when things happen {@link RequestDays}'. Server thread only.
 */
public final class Requests {
    /** What came of taking one. */
    enum Take {
        TAKEN, BUSY, LATE, REFUSED
    }

    /** MineColonies counts from one: a number for those who are gone for good. */
    private static final int NOBODY = 0;

    private final Supplier<RequestTable> table;
    private final Errands errands;
    private final FriendshipService friendship;
    private final RequestWorld world;
    private final LongSupplier today;
    private final ModEvents events;
    private final Guarded guarded = new Guarded("One of the requests");
    private Rewards rewards = Rewards.NONE;
    private RequestData data = new RequestData();

    public Requests(Supplier<RequestTable> table, Errands errands, FriendshipService friendship, RequestWorld world, LongSupplier today,
                    ModEvents events, Afterlife afterlife) {
        this.table = table;
        this.errands = errands;
        this.friendship = friendship;
        this.world = world;
        this.today = today;
        this.events = events;
        events.on(ColonistDied.class, died -> gone(died.citizen()));
        events.on(ColonyDeleted.class, deleted -> data.forget(deleted.colony()));
        events.on(CitizenCameBack.class, back -> {
            move(back.before(), back.after());
            cameBack(back.after());
        });
        afterlife.onPark(this::move);
        afterlife.onForget(this::forget);
    }

    public void attach(RequestData data) {
        this.data = data;
    }

    RequestData data() {
        return data;
    }

    RequestTable table() {
        return table.get();
    }

    /** What each request is worth besides the friendship. */
    public void rewards(Rewards rewards) {
        this.rewards = rewards;
    }

    /** Null if there is none, or none any more. */
    public Request get(UUID id) {
        return data.requests.get(id);
    }

    /** All of a colony's, those over since yesterday too, in the order they were asked. */
    public List<Request> in(ColonyKey colony) {
        return data.requests.values().stream().filter(request -> request.isIn(colony)).toList();
    }

    List<Request> all() {
        return List.copyOf(data.requests.values());
    }

    /** Something to do with every request; the trouble with one doesn't keep it from the others. */
    void each(Consumer<Request> what) {
        all().forEach(request -> guarded.run(() -> what.accept(request)));
    }

    List<Request> of(ICitizenData author) {
        String key = Citizens.key(author);
        return data.requests.values().stream().filter(request -> request.citizen.equals(key)).toList();
    }

    /** What the colonist asks for now, if anything. */
    public Optional<Request> open(ICitizenData author) {
        return of(author).stream().filter(request -> request.state.open()).findFirst();
    }

    /** Who asks; null if they are gone or their colony isn't loaded. */
    public ICitizenData author(Request request) {
        return citizen(request.citizen);
    }

    private static ICitizenData citizen(String key) {
        IColony colony = Citizens.colony(ColonyKey.parse(Citizens.colonyOf(key)));
        return colony == null ? null : Citizens.of(colony, key);
    }

    /** The kind of a request; null for one of another version of the mod. */
    public Errand errand(Request request) {
        return errands.get(request.kind());
    }

    /** Whether the colonist asks this player for things: not for a while after the player let them down. */
    public boolean asks(ICitizenData author, UUID player) {
        return data.colony(ColonyKey.of(author.getColony())).schedule.asks(author.getId(), player, today.getAsLong());
    }

    /** Days its taker has left, counting only those they play in the colony. */
    public int daysLeft(Request request) {
        return Math.max(0, terms(request).days() - Math.max(0, request.days));
    }

    /**
     * How many days are left after today to do it, or while it is free to take it: 0 on the last one. Only the days its taker
     * plays in the colony count, the one it was taken on doesn't.
     */
    public int due(Request request) {
        if (request.state == RequestState.FREE) {
            return (int) Math.max(0, table().pace().freeDays() - 1 - (today.getAsLong() - request.askedOn()));
        }
        return request.days < 0 ? daysLeft(request) : Math.max(0, daysLeft(request) - 1);
    }

    /** How the colony's requests ended over the last four weeks that were played, for its cohesion. */
    public CohesionTable.Outcomes lately(ColonyKey colony) {
        return data.colony(colony).history.lately();
    }

    private void count(Request request, RequestHistory.End end) {
        data.colony(ColonyKey.parse(Citizens.colonyOf(request.citizen))).history.add(end);
        data.setDirty();
    }

    private RequestTable.Terms terms(Request request) {
        return table().difficulties().get(request.difficulty());
    }

    // Its way

    /** The colonist asks; nothing if they ask for something already, or can't for this any more. */
    public Optional<Request> ask(ICitizenData author, Errand errand, Difficulty difficulty) {
        if (open(author).isPresent() || !errand.possible(author, difficulty)) {
            return Optional.empty();
        }
        Request request = new Request(UUID.randomUUID(), Citizens.key(author), author.getName(), errand.id(), difficulty, today.getAsLong(),
                new CompoundTag(), new CompoundTag());
        errand.begin(author, request);
        request.reward().merge(rewards.promise(request, author));
        data.requests.put(request.id(), request);
        changed(request);
        events.post(new RequestAsked(author, request.id(), request.kind(), difficulty.id()));
        return Optional.of(request);
    }

    Take take(Request request, ServerPlayer player) {
        if (request.state != RequestState.FREE) {
            return Take.LATE;
        }
        UUID id = player.getUUID();
        ColonyKey colony = ColonyKey.parse(Citizens.colonyOf(request.citizen));
        long taken = in(colony).stream().filter(one -> one.isBy(id) && (one.state == RequestState.TAKEN || one.state == RequestState.DONE)).count();
        if (!table().mayTake((int) taken)) {
            return Take.BUSY;
        }
        Errand errand = errand(request);
        if (errand == null || errand.refuses(request, player).isPresent()) {
            return Take.REFUSED;
        }
        request.state = RequestState.TAKEN;
        request.taker = id;
        request.takerName = player.getGameProfile().getName();
        request.days = -1;
        errand.taken(request, player);
        look(request, player);
        changed(request);
        events.post(new RequestTaken(author(request), request.id(), request.kind(), request.difficulty().id(), id));
        return Take.TAKEN;
    }

    /** Looks what its taker has with them now; whether that is something new. */
    boolean look(Request request, ServerPlayer player) {
        Errand errand = errand(request);
        boolean ready = errand != null && errand.ready(request, player);
        Bag bag = errand == null ? Bag.EMPTY : errand.bag(request, player);
        boolean news = ready != request.ready || !bag.equals(request.bag);
        request.ready = ready;
        request.bag = bag;
        return news;
    }

    /** A free one a player doesn't want: closed for everyone. */
    void decline(Request request, ServerPlayer player) {
        if (request.state == RequestState.FREE) {
            request.taker = player.getUUID();
            request.takerName = player.getGameProfile().getName();
            close(request, Ending.DECLINED);
            count(request, RequestHistory.End.ANSWERED);
        }
    }

    /** All that was asked is done; its taker is to come back to the author. */
    public void done(Request request) {
        if (request.state == RequestState.TAKEN) {
            request.state = RequestState.DONE;
            changed(request);
            events.post(new RequestDone(author(request), request.id(), request.kind(), request.difficulty().id(), request.taker));
        }
    }

    /** Its taker gives the author what they brought: it is done and handed in at once. False if it isn't all there. */
    boolean handOver(Request request, ServerPlayer player) {
        Errand errand = errand(request);
        if (request.state != RequestState.TAKEN || errand == null || !errand.ready(request, player) || !errand.handOver(request, player)) {
            return false;
        }
        done(request);
        handIn(request, player);
        return true;
    }

    /** Its taker is back with the author. */
    public void handIn(Request request, ServerPlayer player) {
        ICitizenData author = author(request);
        if (request.state != RequestState.DONE || !request.isBy(player.getUUID()) || author == null) {
            return;
        }
        // Over before anything is given: whatever fails after this, nothing is given twice.
        over(request, RequestState.HANDED_IN);
        count(request, RequestHistory.End.DONE);
        friendship.change(author, player.getUUID(), terms(request).done());
        rewards.give(request, author, player);
        events.post(new RequestHandedIn(author, request.id(), request.kind(), request.difficulty().id(), player.getUUID()));
    }

    /** Its taker won't do it. Without what the author lent them for it that is a failure. */
    void giveUp(Request request, ServerPlayer player) {
        if (request.state != RequestState.TAKEN || !request.isBy(player.getUUID())) {
            return;
        }
        Errand errand = errand(request);
        if (errand != null && !errand.givenUp(request, player)) {
            failInPerson(request);
            return;
        }
        close(request, Ending.GIVEN_UP);
        count(request, RequestHistory.End.ANSWERED);
        ICitizenData author = author(request);
        if (author != null) {
            friendship.change(author, player.getUUID(), terms(request).givenUp());
        }
    }

    /** Its taker let the author down: the time is up, or it was done wrong. The author hears of it without a word from them. */
    public void fail(Request request) {
        fail(request, false);
    }

    /** The same to the author's face: they have nothing more to say about it. */
    void failInPerson(Request request) {
        fail(request, true);
        told(request);
    }

    private void fail(Request request, boolean met) {
        if (request.state != RequestState.TAKEN) {
            return;
        }
        RequestSchedule schedule = data.colony(ColonyKey.parse(Citizens.colonyOf(request.citizen))).schedule;
        schedule.failed(table(), Citizens.numberOf(request.citizen), request.taker, today.getAsLong());
        over(request, RequestState.FAILED);
        count(request, RequestHistory.End.FAILED);
        ICitizenData author = author(request);
        if (author != null) {
            if (met) {
                friendship.change(author, request.taker, terms(request).failed());
            } else {
                friendship.changeFromAfar(author, request.taker, terms(request).failed());
            }
        }
        events.post(new RequestFailed(author, request.id(), request.kind(), request.difficulty().id(), request.taker));
    }

    /** Nobody took it in its days. Without a player in the colony there was nobody to answer it, so it isn't held against them. */
    void untaken(Request request, boolean played) {
        close(request, Ending.UNTAKEN);
        if (played) {
            count(request, RequestHistory.End.IGNORED);
        }
    }

    /** It is over without a word to the friendship. */
    public void close(Request request, String why) {
        if (request.state.open()) {
            request.ending = why;
            over(request, RequestState.CLOSED);
            events.post(new RequestClosed(author(request), request.id(), request.kind(), request.difficulty().id(), request.taker, why));
        }
    }

    /** The taker of a failed one has heard it from the author. */
    void told(Request request) {
        if (!request.told) {
            request.told = true;
            changed(request);
        }
    }

    private void over(Request request, RequestState state) {
        request.state = state;
        request.ready = false;
        request.endedOn = today.getAsLong();
        changed(request);
    }

    /** Something in a request is new: it is saved, and its colonists show it. */
    public void changed(Request request) {
        data.setDirty();
        people(request).forEach(world::show);
    }

    /** The author and those it can't be done without, who are there. */
    List<ICitizenData> people(Request request) {
        IColony colony = Citizens.colony(ColonyKey.parse(Citizens.colonyOf(request.citizen)));
        if (colony == null) {
            return List.of();
        }
        Errand errand = errand(request);
        Stream<Integer> needed = errand == null ? Stream.of() : errand.needed(request).stream();
        return Stream.concat(Stream.of(Citizens.numberOf(request.citizen)), needed).distinct()
                .map(citizen -> (ICitizenData) colony.getCitizenManager().getCivilian(citizen)).filter(Objects::nonNull).toList();
    }

    // What isn't asked for just now

    /** The colony had no luck with this thing: nobody asks for it for so many days. */
    void rest(ColonyKey colony, String item, int days) {
        data.colony(colony).resting.put(item, today.getAsLong() + days);
        data.setDirty();
    }

    /** Whether the colony doesn't ask for this thing for now. */
    boolean rests(ColonyKey colony, String item) {
        return today.getAsLong() < data.colony(colony).resting.getOrDefault(item, Long.MIN_VALUE);
    }

    // Who dies, leaves or comes back

    private void gone(ICitizenData citizen) {
        String key = Citizens.key(citizen);
        ColonyKey colony = ColonyKey.of(citizen.getColony());
        each(request -> {
            if (request.citizen.equals(key)) {
                authorGone(request);
            } else if (request.isIn(colony)) {
                lost(request, citizen.getId());
            }
        });
    }

    private void authorGone(Request request) {
        close(request, Ending.AUTHOR_GONE);
        // Whoever gets their number next has nothing to say about it.
        request.told = true;
        data.setDirty();
    }

    /**
     * Whether it is still as it was asked: its people are there and there is something left to do. If not, it is closed, or
     * goes on without those who are gone. To be asked before anything comes of it: the looks at the colony are seconds apart.
     */
    boolean stands(Request request) {
        IColony colony = Citizens.colony(ColonyKey.parse(Citizens.colonyOf(request.citizen)));
        if (colony == null) {
            return request.state.open();
        }
        if (author(request) == null) {
            authorGone(request);
        } else if (request.taker != null && !Colonies.member(colony, request.taker)) {
            close(request, Ending.TAKER_GONE);
        }
        Errand errand = errand(request);
        if (errand != null && (request.state == RequestState.FREE || request.state == RequestState.TAKEN)) {
            for (int needed : Set.copyOf(errand.needed(request))) {
                if (colony.getCitizenManager().getCivilian(needed) == null) {
                    lost(request, needed);
                }
            }
            errand.over(request, colony).ifPresent(why -> close(request, why));
        }
        return request.state.open();
    }

    /** One of its people is gone. A done one needs nobody but its author. */
    private void lost(Request request, int citizen) {
        Errand errand = errand(request);
        if (errand == null || request.state != RequestState.FREE && request.state != RequestState.TAKEN
                || !errand.needed(request).contains(citizen)) {
            return;
        }
        if (errand.goesOnWithout(request, citizen)) {
            changed(request);
        } else {
            close(request, Ending.NEEDED_GONE);
        }
    }

    private void move(String from, String to) {
        ColonyKey colony = ColonyKey.parse(Citizens.colonyOf(from));
        int before = Citizens.numberOf(from);
        int after = Citizens.numberOf(to);
        for (Request request : in(colony)) {
            if (request.citizen.equals(from)) {
                request.citizen = to;
            }
            pieces(request, before).forEach(one -> one.putInt(Errand.CITIZEN, after));
        }
        data.colony(colony).schedule.move(before, after);
        data.setDirty();
    }

    private void cameBack(String citizen) {
        for (Request request : in(ColonyKey.parse(Citizens.colonyOf(citizen)))) {
            Errand errand = errand(request);
            if (errand != null) {
                errand.cameBack(request, Citizens.numberOf(citizen));
            }
        }
    }

    private void forget(Predicate<String> gone) {
        boolean any = data.forgetCitizens(gone);
        for (Request request : data.requests.values()) {
            Errand errand = errand(request);
            for (CompoundTag one : errand == null ? List.<CompoundTag>of() : errand.people(request)) {
                int citizen = one.getInt(Errand.CITIZEN);
                if (citizen != NOBODY && gone.test(Citizens.key(Citizens.colonyOf(request.citizen), citizen))) {
                    one.putInt(Errand.CITIZEN, NOBODY);
                    any = true;
                }
            }
        }
        if (any) {
            data.setDirty();
        }
    }

    /** What the request keeps of the colonist with this number. */
    private List<CompoundTag> pieces(Request request, int citizen) {
        Errand errand = errand(request);
        return errand == null ? List.of() : errand.people(request).stream().filter(one -> one.getInt(Errand.CITIZEN) == citizen).toList();
    }
}
