package me.bytefox.hearthvalley.needs;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.needs.facts.ColonyFacts;

/**
 * What a detector looks at: the colony and what was read of it, the settings, the day, since when things have
 * been waiting, and the mayor who asks.
 */
public record NeedInput(IColony colony, ColonyFacts facts, NeedsTable table, long today, Waits waits, UUID player) {
    /** How many whole game days the thing has been waiting. */
    public int days(String what) {
        return (int) Math.max(0, today - waits.since(what, today));
    }

    /** Whether the thing has been waiting at least this many game days, and since yesterday at the latest. */
    public boolean waited(String what, double days) {
        return days(what) >= Math.max(1, days);
    }

    /** The grown-ups, by id. */
    public List<ColonyFacts.Citizen> adults() {
        return facts.citizens().stream().filter(citizen -> !citizen.child()).sorted(Comparator.comparingInt(ColonyFacts.Citizen::id)).toList();
    }

    /** The first hut of a kind ({@code minecolonies:warehouse}) that stands, or null. */
    public ColonyFacts.Pos built(String type) {
        return facts.huts(type).stream().filter(ColonyFacts.Hut::built).map(ColonyFacts.Hut::pos).findFirst().orElse(null);
    }

    /** Since which day something has been waiting: the morning it was first noted, kept with the world. */
    public interface Waits {
        long since(String what, long today);
    }
}
