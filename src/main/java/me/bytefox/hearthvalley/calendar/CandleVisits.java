package me.bytefox.hearthvalley.calendar;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;

/**
 * Those close to a departed colonist come to a candle of theirs by day: up to three, one after another, on the Night of
 * Remembrance, and one on the departed's birthday and on the day they died, however many candles there are. They walk up,
 * light it if it is out, stand by it for half a minute and say a word. Besides a candle, a holiday leads a
 * colonist only to a gift box ({@link ExchangeDay}). Server thread only.
 */
public final class CandleVisits {
    /** How often they are looked at, in server ticks. */
    public static final int CHECK = 20;
    static final int NIGHT = 3;
    /** How far a colonist comes from, and how near a member has to be to see it, in blocks. */
    private static final int REACH = 48;
    /** How long they stand there, and when they speak, in ticks. */
    static final int STAND = 30 * 20;
    private static final int SPEAK = 3 * 20;

    /** Someone on their way to a candle, or by it since {@code came}. */
    private static final class Walk {
        final ColonyKey colony;
        final Departed departed;
        final ICitizenData citizen;
        final boolean barely;
        final BlockPos at;
        /** By a command: at night and with nobody near, too. */
        final boolean forced;
        final long since;
        long came = -1;
        boolean spoke;

        Walk(ColonyKey colony, Departed departed, ICitizenData citizen, boolean barely, BlockPos at, boolean forced, long since) {
            this.colony = colony;
            this.departed = departed;
            this.citizen = citizen;
            this.barely = barely;
            this.at = at;
            this.forced = forced;
            this.since = since;
        }
    }

    /** Someone who can set out, and from where. */
    private record Close(ICitizenData citizen, boolean barely, BlockPos from) {
    }

    private final ColonyCalendar calendar;
    private final Celebrations celebrations;
    private final CandleWorld world;
    /** By whose candle it is. */
    private final Map<UUID, Walk> walks = new HashMap<>();

    public CandleVisits(ColonyCalendar calendar, Celebrations celebrations, CandleWorld world) {
        this.calendar = calendar;
        this.celebrations = celebrations;
        this.world = world;
    }

    /** The server stopped. */
    public void clear() {
        walks.clear();
    }

    /** Every {@link #CHECK} ticks, with the server's tick now. */
    public void check(Collection<IColony> colonies, long now) {
        walks.values().removeIf(walk -> {
            boolean on = false;
            try {
                on = goesOn(walk, now);
            } finally {
                world.hold(walk.citizen, on);
            }
            return !on;
        });
        for (IColony colony : colonies) {
            CalendarData.Clock clock = calendar.data().existing(ColonyKey.of(colony));
            if (clock != null && !clock.candles.isEmpty()) {
                setOut(colony, clock, now);
            }
        }
    }

    /** Someone sets out to every candle that is due a visit and has had none today, if anyone can. */
    private void setOut(IColony colony, CalendarData.Clock clock, long now) {
        CalendarDate today = calendar.today(ColonyKey.of(colony)).filter(date -> calendar.festive()).orElse(null);
        if (today == null) {
            return;
        }
        int least = calendar.festival(ColonyKey.of(colony), RemembranceDay.HOLIDAY).isPresent() ? NIGHT : 0;
        List<Departed> due = clock.departed.stream().filter(one -> one.candle && !one.close.isEmpty() && !walks.containsKey(one.id)
                && one.visitors(today.day()).size() < Math.max(least, due(one, today))).toList();
        if (due.isEmpty() || !world.calm(colony)) {
            return;
        }
        List<BlockPos> members = celebrations.members(colony);
        Map<UUID, List<BlockPos>> candles = null;
        for (Departed departed : due) {
            List<Close> able = members.isEmpty() ? List.of() : able(colony, departed, today.day(), false);
            if (able.isEmpty()) {
                continue;
            }
            // Once for them all, and only if somebody can come: there may be very many.
            candles = candles == null ? candles(colony, clock) : candles;
            for (BlockPos at : candles.getOrDefault(departed.id, List.of())) {
                if (near(members, at) && able.stream().anyMatch(one -> near(one.from(), at)) && stands(colony, clock, at)) {
                    setOut(colony, departed, able, at, today.day(), false, now);
                    break;
                }
            }
        }
    }

    private static boolean near(List<BlockPos> places, BlockPos at) {
        return places.stream().anyMatch(place -> near(place, at));
    }

    private static boolean near(BlockPos place, BlockPos at) {
        return place.distSqr(at) <= REACH * REACH;
    }

    /** One on their birthday and on every anniversary. */
    static int due(Departed one, CalendarDate today) {
        return one.born >= 0 && one.born % (4 * today.seasonDays()) == today.dayOfYear() || one.day >= 0 && one.day < today.day()
                && new CalendarDate(one.day, today.seasonDays()).dayOfYear() == today.dayOfYear() ? 1 : 0;
    }

    /** Where the candles in the colony's dimension stand, by whose they are. */
    private static Map<UUID, List<BlockPos>> candles(IColony colony, CalendarData.Clock clock) {
        var dimension = colony.getDimension();
        return clock.candles.entrySet().stream().filter(one -> one.getKey().dimension().equals(dimension))
                .collect(Collectors.groupingBy(one -> one.getValue().departed(), Collectors.mapping(one -> one.getKey().pos(), Collectors.toList())));
    }

    /** Whether the candle is there to be come to; one that something took away unseen is forgotten. */
    private boolean stands(IColony colony, CalendarData.Clock clock, BlockPos at) {
        CandleWorld.Candle candle = world.look(colony, at);
        if (candle == CandleWorld.Candle.GONE) {
            clock.candles.remove(GlobalPos.of(colony.getDimension(), at));
            calendar.data().setDirty();
        }
        return candle == CandleWorld.Candle.LIT || candle == CandleWorld.Candle.OUT;
    }

    /** Those close to them who can come now and haven't today, the closest first. */
    private List<Close> able(IColony colony, Departed departed, int today, boolean again) {
        List<String> tried = again ? List.of() : departed.tried(today);
        List<Close> able = new ArrayList<>();
        for (Departed.Close close : departed.close) {
            ICitizenData citizen = tried.contains(close.citizen()) ? null : Citizens.of(colony, close.citizen());
            if (citizen != null && world.able(citizen) && !world.held(citizen) && walks.values().stream().noneMatch(walk -> Citizens.key(walk.citizen).equals(close.citizen()))) {
                able.add(new Close(citizen, close.barely(), citizen.getEntity().orElseThrow().blockPosition()));
            }
        }
        return able;
    }

    /** The closest of them not too far off sets out; whether anyone did. */
    private boolean setOut(IColony colony, Departed departed, List<Close> able, BlockPos at, int today, boolean forced, long now) {
        Close one = able.stream().filter(close -> near(close.from(), at)).findFirst().orElse(null);
        if (one != null) {
            departed.tries(today, Citizens.key(one.citizen()));
            walks.put(departed.id, new Walk(ColonyKey.of(colony), departed, one.citizen(), one.barely(), at, forced, now));
        }
        return one != null;
    }

    private boolean goesOn(Walk walk, long now) {
        IColony colony = walk.citizen.getColony();
        CandleWorld.Candle candle = world.look(colony, walk.at);
        if (candle == CandleWorld.Candle.FAR || candle == CandleWorld.Candle.GONE || !world.able(walk.citizen)
                || walk.came < 0 && !walk.forced && !world.calm(colony)) {
            return false;
        }
        if (walk.came < 0) {
            if (!world.walk(walk.citizen, walk.at)) {
                return now - walk.since < Errand.WALK;
            }
            walk.came = now;
            calendar.date(walk.colony).ifPresent(date -> {
                walk.departed.visit(date.day(), Citizens.key(walk.citizen));
                calendar.data().setDirty();
            });
            if (candle == CandleWorld.Candle.OUT) {
                world.light(colony, walk.at);
            }
        }
        if (now - walk.came >= STAND) {
            return false;
        }
        celebrations.vigil(walk.citizen, walk.at, CHECK);
        if (!walk.spoke && now - walk.came >= SPEAK) {
            walk.spoke = true;
            celebrations.inTurn(List.of(new Celebrations.Words(walk.citizen, "holiday.remembrance." + (walk.barely ? "neighbor" : "visit"), walk.departed.name)));
        }
        return true;
    }

    /** The same in words, a line for each of the departed with a candle. */
    public List<String> told(IColony colony) {
        CalendarData.Clock clock = calendar.data().existing(ColonyKey.of(colony));
        int today = calendar.date(ColonyKey.of(colony)).map(CalendarDate::day).orElse(-1);
        if (clock == null || clock.candles.isEmpty()) {
            return List.of();
        }
        var candles = candles(colony, clock);
        return clock.departed.stream().filter(one -> candles.containsKey(one.id)).map(one -> {
            Walk walk = walks.get(one.id);
            List<String> came = names(colony, one.visitors(today).stream());
            return "candle for " + one.name + ", came to it today: " + (came.isEmpty() ? "nobody" : String.join(", ", came))
                    + (walk == null ? "" : (walk.came < 0 ? "; on the way: " : "; by it now: ") + walk.citizen.getName());
        }).toList();
    }

    /** For {@code /hvdebug festival}: who has come today to the candles that stand, who is at it now, and who could; "" for no candles. */
    public String state(IColony colony) {
        CalendarData.Clock clock = calendar.data().existing(ColonyKey.of(colony));
        int today = calendar.date(ColonyKey.of(colony)).map(CalendarDate::day).orElse(-1);
        if (clock == null || clock.candles.isEmpty()) {
            return "";
        }
        var candles = candles(colony, clock);
        return clock.departed.stream().filter(one -> candles.containsKey(one.id)).map(one -> {
            Walk walk = walks.get(one.id);
            return "visits for " + one.name + ": came " + names(colony, one.visitors(today).stream())
                    + (walk == null ? ", nobody there" : (walk.came < 0 ? ", on the way " : ", by it ") + walk.citizen.getName())
                    + ", close " + names(colony, one.close.stream().map(Departed.Close::citizen));
        }).collect(java.util.stream.Collectors.joining("; "));
    }

    private static List<String> names(IColony colony, java.util.stream.Stream<String> citizens) {
        return citizens.map(key -> Citizens.of(colony, key)).filter(Objects::nonNull).map(ICitizenData::getName).toList();
    }

    /** For {@code /hvdebug festival visit}: someone comes to the candle nearest the place now, whatever the day and the hour; who. */
    public Optional<String> now(IColony colony, BlockPos near, long now) {
        CalendarData.Clock clock = calendar.data().existing(ColonyKey.of(colony));
        CalendarDate today = calendar.date(ColonyKey.of(colony)).orElse(null);
        if (clock == null || today == null) {
            return Optional.empty();
        }
        return clock.candles.entrySet().stream().filter(one -> one.getKey().dimension().equals(colony.getDimension())
                        && world.look(colony, one.getKey().pos()).ordinal() > CandleWorld.Candle.GONE.ordinal())
                .sorted(java.util.Comparator.comparingDouble(one -> one.getKey().pos().distSqr(near)))
                .map(one -> clock.departed.stream().filter(departed -> departed.id.equals(one.getValue().departed()) && !walks.containsKey(departed.id)).findFirst()
                        .filter(departed -> setOut(colony, departed, able(colony, departed, today.day(), true), one.getKey().pos(), today.day(), true, now))
                        .map(departed -> walks.get(departed.id).citizen.getName() + " to the candle for " + departed.name).orElse(null))
                .filter(Objects::nonNull).findFirst();
    }
}
