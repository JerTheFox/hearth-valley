package me.bytefox.hearthvalley.calendar;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What the calendar knows of a colony's past, for the chronicle of a village older than it. Days are the colony's calendar
 * days.
 *
 * @param came    by {@link me.bytefox.hearthvalley.colony.Citizens#key}, the dead whose data still waits among them
 * @param dead    oldest first
 * @param held    what the holidays are remembered for, oldest first
 * @param guessed the day of those who came nobody knows when, though the mod has guessed it: never to be told, only to doubt by
 */
public record KnownPast(Map<String, Came> came, List<Dead> dead, List<Held> held, Map<String, Integer> guessed) {
    /** The day somebody came to live here, or, if {@code grown}, grew up here. */
    public record Came(int day, boolean grown) {
    }

    /**
     * @param citizen the key they had, while they can still be brought back; "" after
     * @param born    their birthday as a day of the year, -1 for unknown
     * @param day     the day they died, -1 for unknown
     * @param candle  whether a mayor has ever taken a candle for them
     */
    public record Dead(UUID id, String citizen, String name, String job, int born, int day, boolean candle) {
    }

    /** @param event as the holiday's page has it, {@code fair.won}; {@code names} are of then and go into its words */
    public record Held(int day, String event, List<String> names) {
    }
}
