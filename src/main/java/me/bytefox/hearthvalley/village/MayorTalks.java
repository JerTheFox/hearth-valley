package me.bytefox.hearthvalley.village;

import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.api.event.TalkedToday;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;

/**
 * How much each colony's mayors have talked with its people lately, for its cohesion: one count for all of them, up to a
 * few different people a day and a few talks a week with one person, whoever of the mayors it was. Only days a mayor
 * played pass, so nothing is forgotten while everyone is away. Kept in {@link VillageData}. Server thread only.
 */
public final class MayorTalks {
    private static final int WEEK_DAYS = 7;

    private final Supplier<CohesionTable> table;
    private VillageData data = new VillageData();

    public MayorTalks(Supplier<CohesionTable> table) {
        this.table = table;
    }

    /** Counts the talks of the colonies' mayors as they happen; a guest's don't count. */
    public void listen(ModEvents events) {
        events.on(TalkedToday.class, talk -> {
            IColony colony = talk.citizen().getColony();
            if (!talk.citizen().isChild() && Colonies.mayors(colony).contains(talk.player())) {
                talked(ColonyKey.of(colony), talk.citizen().getId());
            }
        });
    }

    public void attach(VillageData data) {
        this.data = data;
    }

    void talked(ColonyKey colony, int citizen) {
        CohesionTable.Talks rules = table.get().talks();
        List<List<Integer>> days = data.talks(colony);
        List<Integer> today = days.getLast();
        long thisWeek = days.subList(Math.max(0, days.size() - WEEK_DAYS), days.size()).stream().filter(day -> day.contains(citizen)).count();
        if (today.size() < rules.aDay() && !today.contains(citizen) && thisWeek < rules.aWeekWithOne()) {
            today.add(citizen);
            data.setDirty();
        }
    }

    /** The talks that counted over the last days. */
    public int count(ColonyKey colony) {
        List<List<Integer>> days = data.talks(colony);
        return days.subList(Math.max(0, days.size() - table.get().talks().days()), days.size()).stream().mapToInt(List::size).sum();
    }

    /** A new day, for the colonies a mayor played on the one that ended. */
    public void newDay(Predicate<IColony> played) {
        Colonies.all().stream().filter(played).forEach(colony -> newDay(ColonyKey.of(colony)));
    }

    void newDay(ColonyKey colony) {
        data.newTalkDay(colony, Math.max(WEEK_DAYS, table.get().talks().days()));
    }
}
