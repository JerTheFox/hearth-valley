package me.bytefox.hearthvalley.village;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.bonds.Drift;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.friendship.Presence;

/**
 * The colony's cohesion, 0 to 100: one number about its people, beside MineColonies' happiness (which is about food and
 * homes). Its mayors (owner and officers, together) raise it by being close to some of its people, by talking with them
 * and by what they do for them, whatever the colony's size: nobody left unvisited takes anything away. Friendships
 * between colonists raise it too. Only grudges against the mayors and requests left without an answer or failed lower it. The
 * weights are {@link CohesionTable}'s. Server thread only.
 */
public final class Cohesion {
    /** Game days since a mayor was last in the game within which their feelings count: a mayor long gone doesn't. */
    public static final int ACTIVE_DAYS = 14;

    /**
     * The cohesion and what it's made of: pairs of friends and those with a grudge, how fond of the active mayors the
     * circle closest to them is on average (0-100), the mayors' talks that counted lately, how the requests of late
     * ended, and the points each part comes to. Pairs of quarrellers and the lonely are only told of: they take nothing away.
     */
    public record Score(int value, String band, int grownUps, int friends, int quarrels, int lonely, int grudges,
                        int fondness, int talks, CohesionTable.Outcomes requests, CohesionTable.Points points) {
    }

    private final Supplier<CohesionTable> table;
    private final ColonistBonds bonds;
    private final FriendshipService friendship;
    private final Loneliness loneliness;
    private final LongSupplier today;
    private final Presence presence;
    private final MayorTalks talks;
    /** How the requests of the colony's people ended over the last four weeks: none until somebody counts them. */
    private Function<IColony, CohesionTable.Outcomes> requests = colony -> CohesionTable.Outcomes.NONE;

    public Cohesion(Supplier<CohesionTable> table, ColonistBonds bonds, FriendshipService friendship, Loneliness loneliness,
                    LongSupplier today, Presence presence, MayorTalks talks) {
        this.table = table;
        this.bonds = bonds;
        this.friendship = friendship;
        this.loneliness = loneliness;
        this.today = today;
        this.presence = presence;
        this.talks = talks;
    }

    /** Where the requests are counted. */
    public void requests(Function<IColony, CohesionTable.Outcomes> requests) {
        this.requests = requests;
    }

    /** Whether the rapport with a mayor is a grudge. */
    public boolean grudge(double rapport) {
        return rapport <= table.get().grudges().from();
    }

    /**
     * The colony's mayors who have been in the game within {@link #ACTIVE_DAYS}: a mayor long gone doesn't count while
     * others play. If none has played lately, all of them: the colony waits for them as it was.
     */
    public Set<UUID> active(Set<UUID> mayors) {
        long now = today.getAsLong();
        Set<UUID> active = mayors.stream().filter(mayor -> presence.active(mayor, now, ACTIVE_DAYS))
                .collect(java.util.stream.Collectors.toSet());
        return active.isEmpty() ? mayors : active;
    }

    public Score score(IColony colony) {
        CohesionTable weights = table.get();
        List<ICitizenData> grownUps = colony.getCitizenManager().getCitizens().stream().filter(citizen -> !citizen.isChild()).toList();
        Set<UUID> active = active(Colonies.mayors(colony));
        int friends = 0;
        int quarrels = 0;
        // Only the pairs with a history: in a colony of a hundred, most of its five thousand pairs have none.
        Set<Integer> grown = new java.util.HashSet<>();
        grownUps.forEach(citizen -> grown.add(citizen.getId()));
        for (ICitizenData citizen : grownUps) {
            for (var relation : bonds.relationsOf(citizen).entrySet()) {
                if (relation.getKey() > citizen.getId() && grown.contains(relation.getKey())) {
                    friends += relation.getValue() >= Drift.FRIENDS ? 1 : 0;
                    quarrels += relation.getValue() <= -Drift.FRIENDS ? 1 : 0;
                }
            }
        }
        int lonely = 0;
        int grudges = 0;
        for (ICitizenData citizen : grownUps) {
            lonely += loneliness.isLonely(citizen) ? 1 : 0;
            // A grudge by the average of the mayors still playing, so one mayor's quarrel is weighed with the others'
            // friendship.
            grudges += grudge(friendship.average(citizen, active).orElse(0)) ? 1 : 0;
        }
        // Warmth by the mayor each is closest to, so another mayor never takes it away.
        double fondness = grownUps.stream().mapToInt(citizen -> friendship.warmest(citizen, active)).boxed()
                .sorted(java.util.Comparator.reverseOrder()).limit(weights.fondness().circle())
                .mapToInt(Integer::intValue).average().orElse(0);
        int talked = talks.count(ColonyKey.of(colony));
        CohesionTable.Outcomes ended = requests.apply(colony);
        CohesionTable.Points points = weights.points(grownUps.size(), fondness, talked, friends, ended, grudges);
        int value = (int) Math.round(points.value());
        return new Score(value, weights.band(value), grownUps.size(), friends, quarrels, lonely, grudges,
                (int) Math.round(fondness), talked, ended, points);
    }
}
