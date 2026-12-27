package me.bytefox.hearthvalley.calendar;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

/** What the holidays share inside the calendar's package, for the scenarios. */
public final class HolidayBase {
    private HolidayBase() {
    }

    /** What the holiday kept last has of its own. */
    public static CompoundTag own(ColonyCalendar calendar, IColony colony) {
        return own(calendar, colony, "fair", 1, (version, data) -> data).orElseGet(CompoundTag::new);
    }

    /** As its own class would read it, knowing the format up to {@code version}. */
    public static <T> Optional<T> own(ColonyCalendar calendar, IColony colony, String holiday, int version, BiFunction<Integer, CompoundTag, T> reader) {
        return calendar.lastFestival(ColonyKey.of(colony)).own(holiday, version, reader::apply);
    }

    public static void keep(ColonyCalendar calendar, IColony colony, String holiday, int version, CompoundTag data) {
        calendar.lastFestival(ColonyKey.of(colony)).own(holiday, version, data);
        calendar.data().setDirty();
    }

    /** A holiday saved before it had an evening. */
    public static void withoutEvening(ColonyCalendar calendar, IColony colony) {
        calendar.festival(ColonyKey.of(colony)).orElseThrow().evening = -1;
    }

    public static void grant(Honors honors, IColony colony, String title, ICitizenData citizen, int day, int days) {
        honors.grant(colony, title, citizen, day, days, null);
    }

    public static void award(Honors honors, IColony colony, String title, ICitizenData citizen, int day) {
        honors.award(colony, title, citizen, day, null);
    }

    /** Today's list of the mayor, or of all for null, chosen as told when there is none. */
    public static List<ICitizenData> list(ColonyCalendar calendar, IColony colony, UUID mayor, Predicate<ICitizenData> able,
                                          Supplier<List<ICitizenData>> choose) {
        return DayList.of(calendar, calendar.festival(ColonyKey.of(colony)).orElseThrow(), mayor, colony, able,
                () -> choose.get().stream().map(one -> new DayList.Listed(one, "")).toList()).stream().map(DayList.Listed::citizen).toList();
    }

    /** The mayor does what there is to do on the holiday. */
    public static void did(ColonyCalendar calendar, IColony colony, String holiday, UUID player) {
        calendar.did(colony, holiday, player);
    }

    public static boolean salute(Celebrations celebrations, IColony colony, BlockPos at, int ticks) {
        return celebrations.salute(colony, at, ticks);
    }

    public static CompoundTag save(ColonyCalendar calendar) {
        return calendar.data().save(new CompoundTag(), null);
    }

    public static CompoundTag save(HolidayNote note) {
        return note.save();
    }
}
