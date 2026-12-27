package me.bytefox.hearthvalley.mood;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.api.event.ColonyMoodChanged;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;

/**
 * Every colony's mood. Time is the server's ticks. Not news for the feed, which has what
 * stirred it ({@link me.bytefox.hearthvalley.feed.ColonyNews}); colonists speak of the mood when asked for news. Server thread only.
 */
public final class ColonyMoods {
    private final Supplier<MoodTable> table;
    private final LongSupplier now;
    private final ModEvents events;
    private final Map<ColonyKey, ColonyMood> moods = new HashMap<>();
    /** The mood other mods know each colony to be in; calm if they were told of none. */
    private final Map<ColonyKey, Mood> told = new HashMap<>();

    public ColonyMoods(Supplier<MoodTable> table, LongSupplier now, ModEvents events) {
        this.table = table;
        this.now = now;
        this.events = events;
    }

    private ColonyMood of(ColonyKey colony) {
        return moods.computeIfAbsent(colony, id -> new ColonyMood(table));
    }

    /** An occasion of the mood table happened in the colony. */
    public void raise(IColony colony, String occasion, List<String> names, Set<Integer> close) {
        of(ColonyKey.of(colony)).raise(occasion, names, close, colony.getCitizenManager().getCitizens().size(),
                now.getAsLong());
    }

    /** An ongoing trouble of the mood table still lasts in the colony. */
    public void hold(IColony colony, String occasion, List<String> names) {
        of(ColonyKey.of(colony)).hold(occasion, names, now.getAsLong());
    }

    public void end(IColony colony, Mood mood) {
        of(ColonyKey.of(colony)).end(mood);
    }

    public ColonyMood.Leading leading(IColony colony) {
        return of(ColonyKey.of(colony)).leading(now.getAsLong());
    }

    /** Tells other mods when another mood leads in the colony than at the last look. */
    public void look(IColony colony) {
        ColonyKey key = ColonyKey.of(colony);
        ColonyMood.Leading leading = of(key).look(now.getAsLong());
        Mood before = told.getOrDefault(key, Mood.CALM);
        if (leading.mood() != before) {
            told.put(key, leading.mood());
            events.post(new ColonyMoodChanged(colony, before, leading.mood(), leading.occasion()));
        }
    }

    public boolean feels(IColony colony, int citizen, Mood mood) {
        return of(ColonyKey.of(colony)).feels(citizen, mood, now.getAsLong());
    }

    public List<String> describe(IColony colony) {
        return of(ColonyKey.of(colony)).describe(now.getAsLong());
    }

    /** A deleted colony's mood goes. */
    public void forget(ColonyKey colony) {
        moods.remove(colony);
        told.remove(colony);
    }

    /** The server stopped: the colonies start calm next time. */
    public void clear() {
        moods.clear();
        told.clear();
    }
}
