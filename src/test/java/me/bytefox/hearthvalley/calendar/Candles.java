package me.bytefox.hearthvalley.calendar;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;

/** The candles of the scenarios' world, and what only the calendar's package may ask. */
public final class Candles implements CandleWorld {
    public final Map<BlockPos, Candle> blocks = new HashMap<>();
    /** Colonists who can't come now, and those who never get there. */
    public final Set<Integer> busy = new HashSet<>();
    public final Set<Integer> eating = new HashSet<>();
    public final Set<Integer> lost = new HashSet<>();
    /** Who was led to a candle, in order, each once. */
    public final Set<Integer> walked = new java.util.LinkedHashSet<>();
    /** Who has left all else for a candle. */
    public final Set<Integer> held = new HashSet<>();
    public boolean calm = true;
    /** How many times those who are far off have to be sent on before they are by a box. */
    public final Map<Integer, Integer> far = new HashMap<>();

    @Override
    public Candle look(IColony colony, BlockPos at) {
        return blocks.getOrDefault(at, Candle.GONE);
    }

    @Override
    public void light(IColony colony, BlockPos at) {
        blocks.put(at, Candle.LIT);
    }

    @Override
    public boolean calm(IColony colony) {
        return calm;
    }

    @Override
    public boolean busy(ICitizenData citizen) {
        return busy.contains(citizen.getId());
    }

    @Override
    public boolean eating(ICitizenData citizen) {
        return eating.contains(citizen.getId());
    }

    @Override
    public boolean walk(ICitizenData citizen, BlockPos at) {
        walked.add(citizen.getId());
        return !lost.contains(citizen.getId());
    }

    @Override
    public boolean approach(ICitizenData citizen, BlockPos box) {
        boolean there = walk(citizen, box);
        int left = far.getOrDefault(citizen.getId(), 0);
        far.put(citizen.getId(), Math.max(0, left - 1));
        return there && left == 0;
    }

    @Override
    public boolean held(ICitizenData citizen) {
        return held.contains(citizen.getId());
    }

    @Override
    public void hold(ICitizenData citizen, boolean hold) {
        if (hold) {
            held.add(citizen.getId());
        } else {
            held.remove(citizen.getId());
        }
    }

    /** As the block does it: put down, and lit if it is the day. */
    public boolean put(RemembranceDay day, Level level, BlockPos at, HolidayNote note, String by) {
        boolean lit = day.placed(level, at, note, by, note.mayor());
        blocks.put(at, lit ? Candle.LIT : Candle.OUT);
        return lit;
    }

    public void take(RemembranceDay day, Level level, BlockPos at) {
        blocks.remove(at);
        day.gone(level, at);
    }

    /** The names of those who come to the candle of this departed colonist, in order; those who hardly knew them with a {@code ?}. */
    public static List<String> close(ColonyCalendar calendar, IColony colony, String name) {
        return departed(calendar, colony, name).close.stream().map(one -> one.citizen().substring(one.citizen().lastIndexOf(':') + 1)
                + (one.barely() ? "?" : "")).toList();
    }

    public static UUID id(ColonyCalendar calendar, IColony colony, String name) {
        return departed(calendar, colony, name).id;
    }

    /** The names of all the departed. */
    public static List<String> departed(ColonyCalendar calendar, IColony colony) {
        return calendar.remembered(ColonyKey.of(colony)).stream().map(one -> one.name).toList();
    }

    private static Departed departed(ColonyCalendar calendar, IColony colony, String name) {
        return calendar.remembered(ColonyKey.of(colony)).stream().filter(one -> one.name.equals(name)).findFirst().orElseThrow();
    }

    public static int standing(ColonyCalendar calendar, IColony colony) {
        return calendar.data().clock(ColonyKey.of(colony)).candles.size();
    }

    public static boolean replaced(RemembranceDay day, HolidayNote note) {
        return day.replaced(note);
    }

    public static List<Component> words(HolidayNote note) {
        return CandleBlock.words(note);
    }

    public static Component day(HolidayNote note) {
        return CandleBlock.day(note);
    }

    /** Every one of the colony's departed gets a candle; how many times each candle is read in {@code check}. */
    public static int readings(ColonyCalendar calendar, IColony colony, Runnable check) {
        CalendarData.Clock clock = calendar.data().existing(ColonyKey.of(colony));
        CalendarData.StandingCandle candle = org.mockito.Mockito.mock(CalendarData.StandingCandle.class);
        java.util.concurrent.atomic.AtomicInteger readings = new java.util.concurrent.atomic.AtomicInteger();
        org.mockito.Mockito.when(candle.departed()).thenAnswer(invocation -> {
            readings.incrementAndGet();
            return clock.departed.getFirst().id;
        });
        clock.departed.forEach(one -> one.candle = true);
        clock.candles.put(GlobalPos.of(colony.getDimension(), new BlockPos(0, 5, 0)), candle);
        check.run();
        return readings.get();
    }

    /** A candle is put down for one of the departed, as the chronicle hears of it. */
    public static void light(RemembranceDay remembrance, com.minecolonies.api.colony.IColony colony, CalendarData data, java.util.UUID departed)
            throws ReflectiveOperationException {
        Departed one = data.existing(me.bytefox.hearthvalley.colony.ColonyKey.of(colony)).departed.stream().filter(gone -> gone.id.equals(departed))
                .findFirst().orElseThrow();
        var field = RemembranceDay.class.getDeclaredField("lit");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        var lit = (java.util.function.BiConsumer<com.minecolonies.api.colony.IColony, RemembranceDay.Lit>) field.get(remembrance);
        lit.accept(colony, new RemembranceDay.Lit(one.id, one.name, one.day, one.job, new java.util.UUID(0, 1)));
    }
}
