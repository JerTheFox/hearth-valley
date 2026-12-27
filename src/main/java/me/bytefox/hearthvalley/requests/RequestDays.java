package me.bytefox.hearthvalley.requests;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.calendar.CalendarTable;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.Guarded;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.village.Loneliness;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * What time does to requests: new ones come in the morning, those nobody took go, terms run out; and every few seconds, who
 * plays in which colony, whether everyone a request needs is still there, and whether what was asked for is in the taker's
 * bag. Server thread only.
 */
public final class RequestDays {
    /** Ticks between looks at what the takers carry. */
    static final int REFRESH = 20;
    /** Ticks between looks at the colonies. */
    static final int CHECK = 100;

    private final Requests requests;
    private final Errands errands;
    private final FriendshipService friendship;
    private final Loneliness loneliness;
    private final RequestWorld world;
    private final Supplier<CalendarTable> calendar;
    private final Supplier<List<ServerPlayer>> players;
    private final LongSupplier today;
    private final Guarded guarded = new Guarded("The morning's requests");

    public RequestDays(Requests requests, Errands errands, FriendshipService friendship, Loneliness loneliness, RequestWorld world,
                       Supplier<CalendarTable> calendar, Supplier<List<ServerPlayer>> players, LongSupplier today) {
        this.requests = requests;
        this.errands = errands;
        this.friendship = friendship;
        this.loneliness = loneliness;
        this.world = world;
        this.calendar = calendar;
        this.players = players;
        this.today = today;
    }

    /** The world is there. Without MineColonies' window nobody can answer, so nothing is asked and no time runs out (decision-85). */
    public void begin() {
        if (!world.works()) {
            HearthValley.LOGGER.error("Requests are at a standstill: this version of MineColonies doesn't take their window. Colonists ask for nothing new, "
                    + "and the days of what they asked for don't count, until a version of Hearth Valley that fits it");
        }
    }

    public void tick(MinecraftServer server) {
        if (server.getTickCount() % REFRESH == 0) {
            refresh();
        }
        if (server.getTickCount() % CHECK == 0) {
            server.getPlayerList().getPlayers().forEach(player -> stayed(player, CHECK));
            check();
        }
    }

    /** The player has been in the game so many ticks more: they count for the colony they are in, if it is theirs. */
    public void stayed(ServerPlayer player, long ticks) {
        IColony colony = Colonies.at(player);
        if (colony != null && Colonies.member(colony, player.getUUID())) {
            requests.data().colony(ColonyKey.of(colony)).near.merge(player.getUUID(), (int) ticks, Integer::sum);
            requests.data().setDirty();
        }
    }

    /** Whether its taker has everything with them by now, or put it away again. */
    public void refresh() {
        requests.each(request -> {
            if (request.state() == RequestState.TAKEN && requests.errand(request) != null) {
                players.get().stream().filter(player -> request.isBy(player.getUUID())).findFirst().ifPresent(player -> {
                    if (requests.look(request, player)) {
                        requests.changed(request);
                    }
                });
            }
        });
    }

    /** Looks after what is open in the colonies that are loaded, and lets the morning's requests come. */
    public void check() {
        requests.each(request -> {
            IColony colony = Citizens.colony(ColonyKey.parse(Citizens.colonyOf(request.citizen())));
            if (colony != null && (request.state().open() || request.state() == RequestState.FAILED && !request.told)) {
                requests.stands(request);
                requests.people(request).forEach(world::keep);
            }
        });
        for (IColony colony : Colonies.all()) {
            if (colony.getWorld() != null) {
                guarded.run(() -> morning(colony));
            }
        }
    }

    // The days

    /** A day of the mod has ended. New requests wait for the colonists to get up. */
    public void newDay() {
        requests.each(request -> {
            if (!request.state().open() && past(request)) {
                requests.data().requests.remove(request.id());
            }
        });
        if (!world.works()) {
            requests.each(request -> {
                if (request.state() == RequestState.FREE) {
                    request.askedOn++;
                }
            });
            Colonies.all().forEach(colony -> requests.data().colony(ColonyKey.of(colony)).near.clear());
            requests.data().setDirty();
            return;
        }
        for (IColony colony : Colonies.all()) {
            ColonyKey key = ColonyKey.of(colony);
            RequestData.Colony days = requests.data().colony(key);
            long enough = calendar.get().nearTicks();
            Set<UUID> played = days.near.entrySet().stream().filter(near -> near.getValue() >= enough).map(java.util.Map.Entry::getKey)
                    .collect(java.util.stream.Collectors.toSet());
            days.near.clear();
            requests.each(request -> {
                if (request.isIn(key)) {
                    newDay(request, played);
                }
            });
            if (!played.isEmpty()) {
                days.history.newDay();
                // A morning nobody saw: its part of a request adds up, and nobody asks on it.
                if (!days.due.isEmpty()) {
                    days.schedule.day(requests.table(), today.getAsLong(), days.due, grownUps(colony), 0, List.of(), (citizen, kind, difficulty) -> false);
                }
                days.due.clear();
                days.due.addAll(played);
            }
        }
        requests.data().setDirty();
    }

    private void newDay(Request request, Set<UUID> played) {
        if (request.state() == RequestState.FREE && requests.table().gone(request.askedOn(), today.getAsLong())) {
            requests.untaken(request, !played.isEmpty());
        } else if (request.state() == RequestState.TAKEN && (request.days < 0 || played.contains(request.taker()))) {
            request.days++;
            if (requests.daysLeft(request) == 0) {
                requests.fail(request);
            } else {
                // Who had nothing more to say yesterday may have today.
                requests.changed(request);
            }
        }
    }

    /** Whether what is over isn't needed any more: a day for the book, a refused one while it takes its place, a failed one till its taker hears of it. */
    private boolean past(Request request) {
        long now = today.getAsLong();
        if (now - request.endedOn() < 1 || refused(request) && !requests.table().gone(request.askedOn(), now)) {
            return false;
        }
        return request.state() != RequestState.FAILED || request.told || now - request.endedOn() >= requests.table().askers().waryDays();
    }

    private static boolean refused(Request request) {
        return request.ending().equals(Ending.DECLINED);
    }

    /** The day's requests, once at least half of the grown-ups who are there are up. */
    private void morning(IColony colony) {
        ColonyKey key = ColonyKey.of(colony);
        RequestData.Colony days = requests.data().colony(key);
        if (days.due.isEmpty() || !world.works()) {
            return;
        }
        List<ICitizenData> people = colony.getCitizenManager().getCitizens().stream().filter(Citizens::fit).toList();
        List<ICitizenData> up = people.stream().filter(world::awake).toList();
        if (up.isEmpty() || up.size() * 2 < people.size()) {
            return;
        }
        Set<UUID> played = Set.copyOf(days.due);
        days.due.clear();
        long now = today.getAsLong();
        // One that was refused keeps its place till its days are over, or a refusal would bring the next one sooner.
        int free = (int) requests.in(key).stream().filter(request -> request.state() == RequestState.FREE
                || refused(request) && !requests.table().gone(request.askedOn(), now)).count();
        List<RequestSchedule.Asker> askers = up.stream().filter(citizen -> requests.open(citizen).isEmpty())
                .map(citizen -> new RequestSchedule.Asker(citizen.getId(), friendship.lastContact(citizen, played) >= 0,
                        loneliness.isLonely(citizen) || loneliness.cameLater(citizen) && !loneliness.settled(citizen))).toList();
        days.schedule.day(requests.table(), now, played, grownUps(colony), free, askers, new RequestSchedule.Possible() {
            @Override
            public boolean test(int citizen, RequestKind kind, Difficulty difficulty) {
                Optional<Errand> errand = errands.of(kind);
                return errand.isPresent() && errand.get().possible(colony.getCitizenManager().getCivilian(citizen), difficulty);
            }

            @Override
            public double eagerness(int citizen, RequestKind kind) {
                return errands.of(kind).orElseThrow().eagerness(colony.getCitizenManager().getCivilian(citizen));
            }

            @Override
            public void drawn(RequestSchedule.Asked one) {
                requests.ask(colony.getCitizenManager().getCivilian(one.citizen()), errands.of(one.kind()).orElseThrow(), one.difficulty());
            }
        });
        requests.data().setDirty();
    }

    private static int grownUps(IColony colony) {
        return (int) colony.getCitizenManager().getCitizens().stream().filter(citizen -> !citizen.isChild()).count();
    }
}
