package me.bytefox.hearthvalley.calendar;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import me.bytefox.hearthvalley.colony.ColonyKey;

/**
 * What a player did on a colony's past holidays, as its calendar keeps it: the chronicle of ten years by the names of then,
 * and of the last holiday what it kept for each player. A ribbon of an earlier tournament is written nowhere.
 */
public final class HolidayDeeds {
    /** Where the player's name is among the names of a chronicle's entry, by its event; {@code flowers} is of any outcome. */
    private static final Map<String, Integer> MAYOR = Map.of("flowers", 2, "fair.won", 3, "fair.alone", 3, "harvest.shared", 2,
            "founding.craft", 2, "founding.neighbors", 2, RemembranceDay.LIT, 1, ExchangeDay.FOUND, 1);

    private final ColonyCalendar calendar;

    public HolidayDeeds(ColonyCalendar calendar) {
        this.calendar = calendar;
    }

    public boolean broughtBouquet(ColonyKey colony, String name) {
        return calendar.chronicle(colony).stream().anyMatch(entry -> entry.holiday().equals(FlowerDay.HOLIDAY) && by(entry, name));
    }

    /** The seasons with a holiday the player took part in, 0 spring to 3 winter. */
    public Set<Integer> seasons(ColonyKey colony, UUID player, String name) {
        Set<String> holidays = new HashSet<>();
        calendar.chronicle(colony).stream().filter(entry -> by(entry, name)).forEach(entry -> holidays.add(entry.holiday()));
        Festival last = calendar.lastFestival(colony);
        if (TournamentDay.gave(last, player)) {
            holidays.add(TournamentDay.HOLIDAY);
        }
        if (ExchangeDay.hid(last, player)) {
            holidays.add(ExchangeDay.HOLIDAY);
        }
        Set<Integer> seasons = new HashSet<>();
        calendar.table().holidays().stream().filter(holiday -> holidays.contains(holiday.id())).forEach(holiday -> seasons.add(holiday.season()));
        return seasons;
    }

    private static boolean by(Chronicle.Entry entry, String name) {
        Integer at = MAYOR.get(entry.holiday().equals(FlowerDay.HOLIDAY) ? FlowerDay.HOLIDAY : entry.event());
        return at != null && entry.names().size() > at && entry.names().get(at).equals(name);
    }
}
