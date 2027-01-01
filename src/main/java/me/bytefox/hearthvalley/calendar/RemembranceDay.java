package me.bytefox.hearthvalley.calendar;

import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.ColonistDied;
import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.grief.Grief;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/**
 * The Night of Remembrance: each mayor takes a candle for one of the departed from the book and puts it down wherever they
 * like. It burns till dawn and stays for good; those close to the departed come to it, see {@link CandleVisits}. There is
 * nothing to win here. Server thread only.
 */
public final class RemembranceDay implements HolidayActivity, CandleBlock.Keeper {
    static final String HOLIDAY = "remembrance";
    static final String TAKE = "candle:";
    /** On the holiday's page: whom a candle can be taken for, and where one stands. */
    static final String FOR = "for:";
    static final String AT = "at:";
    static final String LIT = "remembrance.lit";
    private static final int VERSION = 1;
    /** How far from a burning candle colonists keep their voices down, in blocks. */
    private static final int QUIET = 12;
    /** With fewer than this close to them, neighbors make up for the rest. */
    private static final int FEW = CandleVisits.NIGHT;

    /** A mayor's candle of the day: which one, for whom, where it stands (null in their hands) and who put it down first ("" nobody). */
    private record Taken(UUID candle, UUID departed, String name, GlobalPos at, String by) {
        private CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("candle", candle);
            tag.putUUID("departed", departed);
            tag.putString("name", name);
            Festival.place(tag, at);
            tag.putString("by", by);
            return tag;
        }

        private static Taken load(CompoundTag tag) {
            return new Taken(tag.getUUID("candle"), tag.getUUID("departed"), tag.getString("name"), Festival.place(tag), tag.getString("by"));
        }
    }

    /**
     * A mayor's candle was put down for the first time on this Night of Remembrance.
     *
     * @param day the calendar day the departed died on, -1 for unknown
     */
    public record Lit(UUID departed, String name, int day, String job, UUID mayor) {
    }

    private final ColonyCalendar calendar;
    private final ColonistBonds bonds;
    private final HolidayHands hands;
    private final Celebrations celebrations;
    private final CandleWorld world;
    /** Told of each candle that is lit; nobody until the mod sets it. */
    private java.util.function.BiConsumer<IColony, Lit> lit = (colony, candle) -> {
    };

    public RemembranceDay(ColonyCalendar calendar, ColonistBonds bonds, ModEvents events, HolidayHands hands, Celebrations celebrations, CandleWorld world) {
        this.calendar = calendar;
        this.bonds = bonds;
        this.hands = hands;
        this.celebrations = celebrations;
        this.world = world;
        // The calendar has written them down already.
        events.on(ColonistDied.class, died -> closest(died.citizen()));
        events.on(CitizenCameBack.class, back -> {
            CalendarData.Clock clock = calendar.data().existing(ColonyKey.of(back.citizen().getColony()));
            if (clock != null && clock.candles.values().removeIf(candle -> clock.departed.stream().noneMatch(one -> one.id.equals(candle.departed())))) {
                calendar.data().setDirty();
            }
        });
    }

    public void onLit(java.util.function.BiConsumer<IColony, Lit> lit) {
        this.lit = lit;
    }

    @Override
    public String holiday() {
        return HOLIDAY;
    }

    /** Who will come to their candle: family, then those they got on with best, and if they had hardly anyone, neighbors. */
    private void closest(ICitizenData dead) {
        String key = Citizens.key(dead);
        CalendarData.Clock clock = calendar.data().clock(ColonyKey.of(dead.getColony()));
        clock.departed.stream().filter(one -> one.citizen.equals(key)).findFirst().ifPresent(departed -> {
            Map<Integer, Integer> relations = bonds.relationsOf(dead);
            List<ICitizenData> others = dead.getColony().getCitizenManager().getCitizens().stream().filter(one -> one.getId() != dead.getId())
                    .sorted(Comparator.comparing((ICitizenData one) -> !Grief.family(dead, one))
                            .thenComparing(one -> -relations.getOrDefault(one.getId(), 0)).thenComparing(ICitizenData::getId)).toList();
            departed.close.clear();
            for (ICitizenData other : others) {
                int rapport = relations.getOrDefault(other.getId(), 0);
                boolean barely = !Grief.family(dead, other) && rapport < HolidayPeople.ACQUAINTED;
                if (departed.close.size() < (barely ? FEW : Departed.CLOSE) && !(barely && rapport < 0)) {
                    departed.close.add(new Departed.Close(Citizens.key(other), barely));
                }
            }
            calendar.data().setDirty();
        });
    }

    private Optional<Festival> today(ColonyKey colony) {
        return calendar.festival(colony, HOLIDAY);
    }

    /** Every mayor's candle of the day. */
    private static Map<UUID, Taken> taken(Festival festival) {
        return festival.own(HOLIDAY, VERSION, (version, data) -> Festival.byMayor(data.getCompound("candles"), (all, mayor) -> Taken.load(all.getCompound(mayor))))
                .orElseGet(LinkedHashMap::new);
    }

    private void keep(Festival festival, Map<UUID, Taken> taken) {
        CompoundTag data = new CompoundTag();
        data.put("candles", Festival.byMayor(taken, Taken::save));
        festival.own(HOLIDAY, VERSION, data);
        calendar.data().setDirty();
    }

    /** Whether the mayor has this candle on them. */
    private boolean holds(UUID mayor, Taken taken) {
        return hands.hold(mayor, taken.candle());
    }

    /**
     * {@code candle:<whose>}: the mayor takes one for this colonist. Until it has been put down they may change it for
     * another, and the first one is gone; if they lost it they get a new one.
     */
    @Override
    public boolean ask(IColony colony, ServerPlayer player, String what) {
        ColonyKey key = ColonyKey.of(colony);
        UUID mayor = player.getUUID();
        Festival festival = today(key).orElse(null);
        Departed departed = !what.startsWith(TAKE) ? null : calendar.remembered(key).stream()
                .filter(one -> one.id.toString().equals(what.substring(TAKE.length()))).findFirst().orElse(null);
        if (festival == null || departed == null || !Colonies.mayors(colony).contains(mayor)) {
            return false;
        }
        Map<UUID, Taken> all = taken(festival);
        Taken before = all.get(mayor);
        if (before != null && (!before.by().isEmpty() || before.departed().equals(departed.id) && holds(mayor, before))) {
            return false;
        }
        if (before != null) {
            hands.takeAll(mayor, before.candle());
            calendar.data().clock(key).spent.add(before.candle());
        }
        UUID candle = UUID.randomUUID();
        all.put(mayor, new Taken(candle, departed.id, departed.name, null, ""));
        keep(festival, all);
        departed.candle = true;
        hands.give(mayor, HolidayNote.of(candle, key, calendar.date(key).orElseThrow(), mayor, names(departed)));
        return true;
    }

    private Map<String, String> names(Departed departed) {
        int seasonDays = calendar.table().seasonDays();
        Map<String, String> names = new HashMap<>(Map.of(CandleBlock.DEPARTED, departed.id.toString(), CandleBlock.NAME, departed.name,
                CandleBlock.JOB, departed.job));
        if (departed.born >= 0) {
            CalendarDate born = new CalendarDate(departed.born, seasonDays);
            names.put(CandleBlock.BORN, born.season() + ":" + born.dayOfSeason());
        }
        if (departed.day >= 0) {
            CalendarDate died = new CalendarDate(departed.day, seasonDays);
            names.put(CandleBlock.DIED, died.season() + ":" + died.dayOfSeason() + ":" + died.year());
        }
        return names;
    }

    @Override
    public boolean placed(Level level, BlockPos pos, HolidayNote note, String by, UUID player) {
        ColonyKey key = note.from().orElse(null);
        GlobalPos at = GlobalPos.of(level.dimension(), pos.immutable());
        CalendarData.Clock clock = key == null ? null : calendar.data().existing(key);
        if (clock == null) {
            return false;
        }
        clock.departed.stream().filter(one -> one.id.toString().equals(note.name(CandleBlock.DEPARTED))).findFirst().ifPresent(departed -> {
            departed.candle = true;
            clock.candles.put(at, new CalendarData.StandingCandle(departed.id, note.id()));
            calendar.data().setDirty();
        });
        Festival festival = today(key).orElse(null);
        if (festival == null) {
            return false;
        }
        Map<UUID, Taken> all = taken(festival);
        Taken taken = all.get(note.mayor());
        if (taken != null && taken.candle().equals(note.id())) {
            boolean first = taken.by().isEmpty();
            all.put(note.mayor(), new Taken(taken.candle(), taken.departed(), taken.name(), at, first ? by : taken.by()));
            keep(festival, all);
            IColony colony = Citizens.colony(key);
            if (first && colony != null) {
                List<String> names = List.of(taken.name(), by);
                calendar.record(colony, HOLIDAY, LIT, names);
                if (player != null) {
                    calendar.did(colony, HOLIDAY, player);
                }
                celebrations.announce(colony, Component.translatable("hearthvalley.feed.holiday." + LIT, names.toArray()));
                clock.departed.stream().filter(one -> one.id.equals(taken.departed())).findFirst()
                        .ifPresent(one -> lit.accept(colony, new Lit(one.id, one.name, one.day, one.job, note.mayor())));
            }
        }
        celebrations.candle(level, at.pos());
        return true;
    }

    @Override
    public void gone(Level level, BlockPos pos) {
        GlobalPos at = GlobalPos.of(level.dimension(), pos.immutable());
        calendar.data().withoutCandle(at).ifPresent(colony -> today(colony).ifPresent(festival -> {
            Map<UUID, Taken> all = taken(festival);
            if (all.values().stream().anyMatch(one -> at.equals(one.at()))) {
                all.replaceAll((mayor, one) -> at.equals(one.at()) ? new Taken(one.candle(), one.departed(), one.name(), null, one.by()) : one);
                keep(festival, all);
            }
        }));
    }

    @Override
    public boolean night(HolidayNote note) {
        return note.from().flatMap(this::today).isPresent();
    }

    @Override
    public boolean replaced(HolidayNote note) {
        return note.from().map(calendar.data()::existing).filter(clock -> clock.spent.contains(note.id())).isPresent();
    }

    /** Whether the colonist is by a burning candle on the Night of Remembrance, and so says less than usual. */
    public boolean hushed(ICitizenData citizen) {
        IColony colony = citizen.getColony();
        CalendarData.Clock clock = calendar.data().existing(ColonyKey.of(colony));
        if (clock == null || clock.candles.isEmpty() || today(ColonyKey.of(colony)).isEmpty()) {
            return false;
        }
        return citizen.getEntity().map(body -> body.blockPosition()).filter(here -> clock.candles.keySet().stream()
                .anyMatch(at -> at.dimension().equals(colony.getDimension()) && at.pos().distSqr(here) <= QUIET * QUIET
                        && world.look(colony, at.pos()) == CandleWorld.Candle.LIT)).isPresent();
    }

    /**
     * Where the day's candles stand, then the departed, the last to go first. The notes are {@code at:<who>;<x>;<y>;<z>;<dimension>}
     * and {@code for:<whose>}, the one this mayor has the candle of now with a {@code *} after it.
     */
    @Override
    public MayorBook.Festivity page(IColony colony, UUID player) {
        ColonyKey key = ColonyKey.of(colony);
        return today(key).map(festival -> {
            Map<UUID, Taken> all = taken(festival);
            List<MayorBook.Somebody> people = new java.util.ArrayList<>();
            all.values().stream().filter(one -> one.at() != null).forEach(one -> people.add(new MayorBook.Somebody(-1, one.name(), AT + one.by() + ";"
                    + one.at().pos().getX() + ";" + one.at().pos().getY() + ";" + one.at().pos().getZ() + ";" + one.at().dimension().location())));
            Taken own = all.get(player);
            List<Departed> departed = calendar.remembered(key).reversed();
            departed.forEach(one -> people.add(new MayorBook.Somebody(-1, one.name, FOR + one.id
                    + (own != null && own.by().isEmpty() && own.departed().equals(one.id) && holds(player, own) ? "*" : ""))));
            return new MayorBook.Festivity(!Colonies.mayors(colony).contains(player) ? "guest" : own != null && !own.by().isEmpty() ? "done"
                    : own != null ? holds(player, own) ? "carry" : "lost" : departed.isEmpty() ? "nobody" : "choose", people);
        }).orElse(null);
    }

    @Override
    public List<String> told(IColony colony, UUID player) {
        ColonyKey key = ColonyKey.of(colony);
        return today(key).map(festival -> {
            Taken own = taken(festival).get(player);
            return own == null ? "you have taken no candle yet" : "your candle is for " + own.name() + (own.at() != null ? " and stands at "
                    + own.at().pos().toShortString() : own.by().isEmpty() ? ", not put down yet" : ", put down and taken away again");
        }).stream().toList();
    }

    @Override
    public String state(IColony colony, UUID player) {
        ColonyKey key = ColonyKey.of(colony);
        CalendarData.Clock clock = calendar.data().existing(key);
        String standing = clock == null || clock.candles.isEmpty() ? "" : clock.candles.size() + " candles stand";
        return today(key).map(festival -> taken(festival).get(player)).map(one -> "candle for " + one.name()
                + (one.at() != null ? " at " + one.at().pos().toShortString() : one.by().isEmpty() ? " taken" : " taken away again")
                + ", " + standing).orElse(standing);
    }

    /** For {@code /hvdebug festival candle}: the mayor takes one for the last to go, or for the one of that name. */
    public boolean take(IColony colony, ServerPlayer player, String name) {
        return calendar.remembered(ColonyKey.of(colony)).reversed().stream().filter(one -> name.isEmpty() || one.name.equalsIgnoreCase(name)).findFirst()
                .filter(one -> ask(colony, player, TAKE + one.id)).isPresent();
    }
}
