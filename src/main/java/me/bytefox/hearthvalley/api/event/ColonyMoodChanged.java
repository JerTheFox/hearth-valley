package me.bytefox.hearthvalley.api.event;

import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.mood.Mood;

/**
 * Another mood leads in a colony now, or it is calm again. Looked at every five seconds, so a mood that came and went in
 * between isn't told. After a restart every colony is calm, and nothing tells of that. Experimental until 1.0.
 *
 * @param occasion what stirred the mood most, by the name it has in {@code moods.json} ("death", "raid"); "" for calm
 */
public record ColonyMoodChanged(IColony colony, Mood before, Mood after, String occasion) {
}
