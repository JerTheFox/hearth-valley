package me.bytefox.hearthvalley.calendar;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.api.event.CalendarDayStarted;
import me.bytefox.hearthvalley.api.event.HolidayDeedDone;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Each colony's calendar: a calendar day passes on a day of the mod's count when the colony's members (owner, officers,
 * friends) spent a minute on its land, never more than one a day and not at all while nobody is there. The mod's
 * day never goes back, so {@code /time set} neither turns the calendar back nor gives a day twice. A new day is posted
 * as {@link CalendarDayStarted}. Server thread only.
 */
public final class ColonyCalendar {
    /** How often members in their colony are counted, in server ticks (twenty seconds). */
    public static final int CHECK = 400;

    private final Supplier<CalendarTable> table;
    private final LongSupplier today;
    private final ModEvents events;
    private CalendarData data = new CalendarData();
    /** Whether holidays touch the game (the server's switch). */
    private java.util.function.BooleanSupplier festive = () -> true;
    /** Hears that what a colony's last holiday kept is about to go, and whether the colony goes with it. */
    private java.util.function.BiConsumer<ColonyKey, Boolean> replaced = (colony, deleted) -> { };

    /** @param today the mod's day count, which never goes back */
    public ColonyCalendar(Supplier<CalendarTable> table, LongSupplier today, ModEvents events) {
        this.table = table;
        this.today = today;
        this.events = events;
        events.on(me.bytefox.hearthvalley.api.event.ColonyDeleted.class, deleted -> forget(deleted.colony()));
        // The Night of Remembrance is kept once there is someone to remember.
        events.on(me.bytefox.hearthvalley.api.event.ColonistDied.class, died -> {
            CalendarData.Clock clock = data.clock(ColonyKey.of(died.citizen().getColony()));
            clock.died = true;
            clock.year.died++;
            String citizen = me.bytefox.hearthvalley.colony.Citizens.key(died.citizen());
            clock.departed.removeIf(one -> one.citizen.equals(citizen));
            Integer born = data.birth(citizen);
            clock.departed.add(new Departed(UUID.randomUUID(), died.citizen().getName(), citizen, died.job(),
                    born == null ? -1 : born, clock.day));
            // Whoever is past the last of them goes, but for those with a candle.
            for (int i = clock.departed.size() - CalendarData.DEPARTED - 1; i >= 0; i--) {
                if (!clock.departed.get(i).candle) {
                    clock.departed.remove(i);
                }
            }
            data.setDirty();
        });
        events.on(me.bytefox.hearthvalley.api.event.CitizenCameBack.class, back -> {
            CalendarData.Clock clock = data.existing(ColonyKey.of(back.citizen().getColony()));
            // By the name only one from before keys were kept.
            if (clock != null && clock.departed.removeIf(one -> one.citizen.equals(back.before()) || one.citizen.equals(back.after())
                    || one.citizen.isEmpty() && one.day < 0 && one.name.equals(back.citizen().getName()))) {
                data.setDirty();
            }
        });
    }

    /** The server's switch: off, there is nothing to do on any holiday. Asked here for all the {@link HolidayActivity}s. */
    public void festive(java.util.function.BooleanSupplier festive) {
        this.festive = festive;
    }

    /** Something of a holiday outlives its day: whoever minds it settles it here, before the next holiday or the end of the colony. */
    void onReplaced(java.util.function.BiConsumer<ColonyKey, Boolean> settle) {
        replaced = settle;
    }

    public boolean festive() {
        return festive.getAsBoolean();
    }

    public void attach(CalendarData data) {
        this.data = data;
    }

    /** A deleted colony's calendar goes: a new colony with its id starts its own. */
    public void forget(ColonyKey colony) {
        replaced.accept(colony, true);
        data.forget(colony);
    }

    /** Who a dead colonist is among the departed, for as long as they are remembered by name; empty for the living. */
    public Optional<UUID> departedId(com.minecolonies.api.colony.ICitizenData dead) {
        CalendarData.Clock clock = data.existing(ColonyKey.of(dead.getColony()));
        String citizen = me.bytefox.hearthvalley.colony.Citizens.key(dead);
        return clock == null ? Optional.empty() : clock.departed.stream().filter(one -> one.citizen.equals(citizen)).map(one -> one.id).findFirst();
    }

    /** The birthday of one of the departed as a day of the year, -1 if the colony no longer knows it. */
    public int birthday(ColonyKey colony, UUID departed) {
        CalendarData.Clock clock = data.existing(colony);
        return clock == null ? -1 : clock.departed.stream().filter(one -> one.id.equals(departed)).mapToInt(one -> one.born).findFirst().orElse(-1);
    }

    /** All that is known of the colony's past; it only reads. */
    public KnownPast knownPast(ColonyKey colony) {
        CalendarData.Clock clock = data.existing(colony);
        java.util.List<KnownPast.Dead> dead = clock == null ? java.util.List.of() : clock.departed.stream()
                .map(one -> new KnownPast.Dead(one.id, one.citizen, one.name, one.job, one.born, one.day, one.candle)).toList();
        Map<String, CalendarData.Settled> all = data.settled(colony);
        Map<String, KnownPast.Came> came = new java.util.TreeMap<>();
        Map<String, Integer> guessed = new java.util.TreeMap<>();
        all.forEach((citizen, settled) -> {
            if (settled.guessed()) {
                guessed.put(citizen, settled.day());
            } else {
                came.put(citizen, new KnownPast.Came(settled.day(), settled.grown()));
            }
        });
        return new KnownPast(came, dead, chronicle(colony).stream().flatMap(entry -> day(entry).stream()
                .mapToObj(day -> new KnownPast.Held(day, entry.event(), entry.names()))).toList(), guessed);
    }

    /** The calendar day of what a holiday is remembered for; empty for a holiday this server doesn't have, or no real year. */
    private java.util.OptionalInt day(Chronicle.Entry entry) {
        CalendarTable settings = table.get();
        return entry.year() < 1 ? java.util.OptionalInt.empty() : settings.holidays().stream().filter(one -> one.id().equals(entry.holiday()))
                .mapToInt(one -> (entry.year() - 1) * settings.yearDays() + one.season() * settings.seasonDays() + one.day() - 1).findFirst();
    }

    CalendarData data() {
        return data;
    }

    public CalendarTable table() {
        return table.get();
    }

    public void tick(MinecraftServer server) {
        if (server.getTickCount() % CHECK == 0) {
            check(server.getPlayerList().getPlayers());
        }
    }

    /** Every {@link #CHECK} ticks: each colony with a member on its land gets that much time today. */
    public void check(Collection<ServerPlayer> players) {
        Map<ColonyKey, IColony> inside = new LinkedHashMap<>();
        for (ServerPlayer player : players) {
            try {
                IColony colony = Colonies.at(player);
                if (colony != null && Colonies.role(player, colony) != Colonies.Role.OTHER) {
                    inside.putIfAbsent(ColonyKey.of(colony), colony);
                }
            } catch (RuntimeException e) {
                HearthValley.LOGGER.warn("Could not tell where {} is for the calendar", player.getName().getString(), e);
            }
        }
        inside.values().forEach(this::stayed);
    }

    private void stayed(IColony colony) {
        CalendarData.Clock clock = data.clock(ColonyKey.of(colony));
        long day = today.getAsLong();
        if (clock.nearOn != day) {
            clock.nearOn = day;
            clock.near = 0;
        }
        clock.near += CHECK;
        data.setDirty();
        if (clock.countedOn != day && clock.near >= table.get().nearTicks()) {
            start(colony, clock, clock.day + 1);
        }
    }

    private void start(IColony colony, CalendarData.Clock clock, int calendarDay) {
        clock.day = calendarDay;
        clock.countedOn = today.getAsLong();
        // The same day anew (a debug command) has a holiday anew; the last one stays till the next, to look back on.
        if (clock.festival.day == calendarDay) {
            replaced.accept(ColonyKey.of(colony), false);
            clock.festival = new Festival(-1);
            clock.honors.values().forEach(honors -> honors.removeIf(honor -> honor.day() == calendarDay));
            clock.departed.forEach(one -> one.unvisit(calendarDay));
        }
        CalendarDate date = new CalendarDate(calendarDay, table.get().seasonDays());
        // A new year: the one that ended is kept whole for its summary.
        if (clock.yearOf != date.year()) {
            if (clock.yearOf != 0) {
                clock.last = clock.year;
            }
            clock.year = new CalendarData.Tally();
            clock.yearOf = date.year();
        }
        if (holiday(ColonyKey.of(colony), date).isPresent()) {
            clock.year.holidays++;
        }
        data.setDirty();
        HearthValley.LOGGER.info("Colony {}: a new calendar day, {}", colony.getName(), date);
        events.post(new CalendarDayStarted(colony, date));
    }

    /** Today's date in the colony, once its calendar has begun. */
    public Optional<CalendarDate> date(ColonyKey colony) {
        CalendarData.Clock clock = data.existing(colony);
        return clock == null || clock.day < 0 ? Optional.empty() : Optional.of(new CalendarDate(clock.day, table.get().seasonDays()));
    }

    /**
     * Today's date in the colony if today is a calendar day: it began on the mod's day it is now. A day nobody came to
     * the colony keeps yesterday's date, but nothing happens on it again.
     */
    public Optional<CalendarDate> today(ColonyKey colony) {
        CalendarData.Clock clock = data.existing(colony);
        return clock == null || clock.day < 0 || clock.countedOn != today.getAsLong() ? Optional.empty()
                : Optional.of(new CalendarDate(clock.day, table.get().seasonDays()));
    }

    /** The holiday kept in the colony today, if any: the Night of Remembrance only once someone there has died. */
    public Optional<Holiday> holiday(ColonyKey colony) {
        return today(colony).flatMap(date -> holiday(colony, date));
    }

    /** What has happened on the holiday kept in the colony today; empty on any other day. */
    Optional<Festival> festival(ColonyKey colony) {
        return holiday(colony).map(holiday -> {
            CalendarData.Clock clock = data.clock(colony);
            if (clock.festival.day != clock.day) {
                replaced.accept(colony, false);
            }
            // Settling the last one may have asked for today's already.
            if (clock.festival.day != clock.day) {
                clock.festival = new Festival(clock.day);
                data.setDirty();
            }
            return clock.festival;
        });
    }

    /** The same for what there is to do on this one holiday: empty with the holidays switched off too. */
    Optional<Festival> festival(ColonyKey colony, String holiday) {
        return holiday(colony).filter(today -> festive() && today.id().equals(holiday)).flatMap(today -> festival(colony));
    }

    /** The holiday the colony kept last: today's, if it has been looked at, or one already over. */
    Festival lastFestival(ColonyKey colony) {
        CalendarData.Clock clock = data.existing(colony);
        return clock == null ? new Festival(-1) : clock.festival;
    }

    /** Which holiday {@link #lastFestival} is of. */
    Optional<Holiday> lastHoliday(ColonyKey colony) {
        int day = lastFestival(colony).day;
        return day < 0 ? Optional.empty() : table.get().holiday(new CalendarDate(day, table.get().seasonDays()));
    }

    /** Something a holiday is remembered for goes into this year of the colony's chronicle. */
    void record(IColony colony, String holiday, String event, java.util.List<String> names) {
        ColonyKey key = ColonyKey.of(colony);
        date(key).ifPresent(date -> {
            data.clock(key).chronicle.add(new Chronicle.Entry(date.year(), holiday, event, names));
            data.setDirty();
        });
    }

    /** The player did what there is to do on the colony's holiday today. */
    void did(IColony colony, String holiday, UUID player) {
        date(ColonyKey.of(colony)).ifPresent(date -> events.post(new HolidayDeedDone(colony, player, holiday, date)));
    }

    /** What the colony's holidays are remembered for, oldest first. */
    java.util.List<Chronicle.Entry> chronicle(ColonyKey colony) {
        CalendarData.Clock clock = data.existing(colony);
        return clock == null ? java.util.List.of() : clock.chronicle.entries();
    }

    /** The holiday the colony keeps on this date, if any. */
    public Optional<Holiday> holiday(ColonyKey colony, CalendarDate date) {
        CalendarData.Clock clock = data.existing(colony);
        boolean died = clock != null && clock.died;
        return table.get().holiday(date).filter(holiday -> !holiday.needs().equals("death") || died);
    }

    /** The holidays in the next {@code days} calendar days after today's date, soonest first, by how many days ahead. */
    public java.util.List<java.util.Map.Entry<Integer, Holiday>> upcoming(ColonyKey colony, int days) {
        java.util.List<java.util.Map.Entry<Integer, Holiday>> ahead = new java.util.ArrayList<>();
        date(colony).ifPresent(now -> {
            for (int in = 1; in <= days; in++) {
                int at = in;
                holiday(colony, new CalendarDate(now.day() + in, now.seasonDays())).ifPresent(h -> ahead.add(java.util.Map.entry(at, h)));
            }
        });
        return ahead;
    }

    /** What happened in the colony this calendar year, and the year before: arrived, born, died, birthdays, holidays. */
    public int[] year(ColonyKey colony, boolean last) {
        CalendarData.Clock clock = data.existing(colony);
        if (clock == null) {
            return new int[5];
        }
        CalendarData.Tally t = last ? clock.last : clock.year;
        return new int[] {t.arrived, t.born, t.died, t.birthdays, t.holidays};
    }

    /** The names of the colony's last departed, oldest first. */
    public java.util.List<String> departed(ColonyKey colony) {
        return remembered(colony).stream().map(one -> one.name).toList();
    }

    /** The colony's last departed, oldest first: those a mayor can take a candle for. */
    java.util.List<Departed> remembered(ColonyKey colony) {
        CalendarData.Clock clock = data.existing(colony);
        return clock == null ? java.util.List.of()
                : java.util.List.copyOf(clock.departed.subList(Math.max(0, clock.departed.size() - CalendarData.DEPARTED), clock.departed.size()));
    }

    /** Ticks the colony's members spent in it today, toward the next calendar day. */
    public long ticksToday(ColonyKey colony) {
        CalendarData.Clock clock = data.existing(colony);
        return clock == null || clock.nearOn != today.getAsLong() ? 0 : clock.near;
    }

    /** For {@code /hvdebug}: how the holiday kept last stands, as it is saved, and the past ones. */
    public String festivalState(IColony colony) {
        ColonyKey key = ColonyKey.of(colony);
        Festival festival = festival(key).orElseGet(() -> lastFestival(key));
        return (holiday(key).isPresent() ? "today " : "over ") + festival.save() + "; titles "
                + data.clock(key).honors + "; past " + chronicle(key);
    }

    /** For {@code /hvdebug}: today's holiday begins anew, what came of it so far forgotten; whether there is one today. */
    public boolean resetFestival(IColony colony) {
        ColonyKey key = ColonyKey.of(colony);
        Optional<Holiday> holiday = holiday(key);
        holiday.ifPresent(one -> {
            CalendarData.Clock clock = data.clock(key);
            replaced.accept(key, false);
            clock.festival = new Festival(clock.day);
            clock.honors.values().forEach(honors -> honors.removeIf(honor -> honor.day() == clock.day));
            clock.departed.forEach(departed -> departed.unvisit(clock.day));
            clock.chronicle.forget(date(key).orElseThrow().year(), one.id());
            data.setDirty();
        });
        return holiday.isPresent();
    }

    /** For {@code /hvdebug}: the next calendar day begins now, with everything it brings. */
    public void next(IColony colony) {
        CalendarData.Clock clock = data.clock(ColonyKey.of(colony));
        start(colony, clock, clock.day + 1);
    }

    /** For {@code /hvdebug}: today becomes this day of the season (0 spring … 3 winter, day from 1) in the current year. */
    public void set(IColony colony, int season, int dayOfSeason) {
        CalendarData.Clock clock = data.clock(ColonyKey.of(colony));
        CalendarTable settings = table.get();
        int yearStart = Math.max(0, clock.day) / settings.yearDays() * settings.yearDays();
        int day = Math.max(1, Math.min(settings.seasonDays(), dayOfSeason));
        start(colony, clock, yearStart + Math.floorMod(season, 4) * settings.seasonDays() + day - 1);
    }
}
