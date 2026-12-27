package me.bytefox.hearthvalley.calendar;

import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.colony.Citizens;

/**
 * The colonists a holiday points out to the mayors, chosen when somebody first looks and saved with the day. Whoever
 * can't take part any more is left out and nobody takes their place; once nobody is left, it is chosen anew.
 */
final class DayList {
    /** A colonist on the list and what for. */
    record Listed(ICitizenData citizen, String kind) {
    }

    private DayList() {
    }

    /**
     * @param mayor  whose list it is, null for the whole colony's
     * @param able   whether the colonist can still take part
     * @param choose who goes on it; empty if there is nobody
     */
    static List<Listed> of(ColonyCalendar calendar, Festival festival, UUID mayor, IColony colony, Predicate<ICitizenData> able,
                           Supplier<List<Listed>> choose) {
        List<Listed> left = left(festival, mayor, colony, able);
        if (left.isEmpty()) {
            List<Listed> chosen = choose.get();
            if (!chosen.isEmpty()) {
                festival.list(mayor, chosen.stream().map(one -> new Festival.Nominee(Citizens.key(one.citizen()), one.kind())).toList());
                calendar.data().setDirty();
                return left(festival, mayor, colony, able);
            }
        }
        return left;
    }

    private static List<Listed> left(Festival festival, UUID mayor, IColony colony, Predicate<ICitizenData> able) {
        return festival.list(mayor).stream().map(one -> new Listed(Citizens.of(colony, one.citizen()), one.kind()))
                .filter(one -> one.citizen() != null && able.test(one.citizen())).toList();
    }
}
