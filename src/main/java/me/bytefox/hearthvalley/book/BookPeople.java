package me.bytefox.hearthvalley.book;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.bonds.Drift;

/**
 * What the mayor's book says of a colonist beside the friendship: whether they need the mayor now (in mourning,
 * lonely, at odds with someone) and whom among the colonists they are friends with or at odds with, closest first.
 */
public final class BookPeople {
    /** How many friends or quarrels a colonist's page names. */
    static final int NAMED = 4;

    private final ColonistBonds bonds;
    private final Predicate<ICitizenData> lonely;
    private final Predicate<ICitizenData> mourning;

    public BookPeople(ColonistBonds bonds, Predicate<ICitizenData> lonely, Predicate<ICitizenData> mourning) {
        this.bonds = bonds;
        this.lonely = lonely;
        this.mourning = mourning;
    }

    /** Nothing beside the friendship: for a book without the village's services. */
    public static BookPeople none() {
        return new BookPeople(null, citizen -> false, citizen -> false);
    }

    /**
     * What needs the mayor first: {@code grief}, {@code lonely}, {@code odds}, or "" for nothing.
     *
     * @param odds those they are at odds with, as {@link #odds} gives them
     */
    public String status(ICitizenData citizen, List<Integer> odds) {
        if (mourning.test(citizen)) {
            return "grief";
        }
        if (lonely.test(citizen)) {
            return "lonely";
        }
        return odds.isEmpty() ? "" : "odds";
    }

    /** Friends among the colonists by id, closest first. */
    public List<Integer> friends(ICitizenData citizen) {
        return named(citizen, true);
    }

    /** Those they are at odds with by id, worst first. */
    public List<Integer> odds(ICitizenData citizen) {
        return named(citizen, false);
    }

    private List<Integer> named(ICitizenData citizen, boolean friends) {
        if (bonds == null) {
            return List.of();
        }
        return bonds.relationsOf(citizen).entrySet().stream()
                .filter(entry -> friends ? entry.getValue() >= Drift.FRIENDS : entry.getValue() <= -Drift.FRIENDS)
                .filter(entry -> citizen.getColony().getCitizenManager().getCivilian(entry.getKey()) != null)
                .sorted(Comparator.comparingInt((Map.Entry<Integer, Integer> entry) -> Math.abs(entry.getValue())).reversed())
                .limit(NAMED)
                .map(Map.Entry::getKey).toList();
    }
}
