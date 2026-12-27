package me.bytefox.hearthvalley.bonds;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.afterlife.Afterlife;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.ColonistBondTurned;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.feed.Feed;
import me.bytefox.hearthvalley.personality.PersonalityService;
import me.bytefox.hearthvalley.research.Research;

/**
 * How colonists get along among themselves, -100 to 100 by pair. Once a game day, grown-ups who work or live together,
 * or live on the same street, drift closer or apart ({@link Drift}); becoming friends or falling out is news for the
 * feed and other mods. Server thread only.
 */
public final class ColonistBonds {
    /** How many nearest other homes are a home's street. */
    static final int STREET_HOUSES = 2;
    /** How far off a home can be and still be on the street, in blocks. */
    static final int STREET_REACH = 32;
    /** The share of the pair's moving days on which the Get-togethers research adds a step. */
    static final double GET_TOGETHERS = 0.5;
    private final Research research;
    private final PersonalityService personalities;
    private final Feed feed;
    private final ModEvents events;
    /** How well a pair clicks, -1 to 1, by {@link Citizens#seed}: {@link Drift#chemistry} in the game. */
    private final ToDoubleFunction<String> chemistry;
    private BondsData data = new BondsData();

    public ColonistBonds(PersonalityService personalities, Feed feed, ModEvents events, Afterlife afterlife,
                         ToDoubleFunction<String> chemistry) {
        this(personalities, feed, events, afterlife, chemistry, new Research());
    }

    public ColonistBonds(PersonalityService personalities, Feed feed, ModEvents events, Afterlife afterlife,
                         ToDoubleFunction<String> chemistry, Research research) {
        this.research = research;
        this.personalities = personalities;
        this.feed = feed;
        this.events = events;
        this.chemistry = chemistry;
        events.on(CitizenCameBack.class, back -> data.move(back.before(), back.after()));
        afterlife.onForget(citizen -> data.removeIf(citizen));
        afterlife.onPark((from, to) -> data.move(from, to));
    }

    public void attach(BondsData data) {
        this.data = data;
    }

    public int rapport(ICitizenData first, ICitizenData second) {
        return data.rapport(BondsData.pair(ColonyKey.of(first.getColony()), first.getId(), second.getId()));
    }

    /** Moves two colonists' rapport; crossing into friends or at odds is news. */
    public void nudge(ICitizenData first, ICitizenData second, int delta) {
        if (first.getId() == second.getId() || delta == 0) {
            return;
        }
        String pair = BondsData.pair(ColonyKey.of(first.getColony()), first.getId(), second.getId());
        int before = data.rapport(pair);
        int after = Math.max(-100, Math.min(100, before + delta));
        data.set(pair, after);
        Drift.crossed(before, after).ifPresent(turn -> {
            boolean friends = turn == Drift.Turn.FRIENDS;
            ICitizenData lower = first.getId() < second.getId() ? first : second;
            ICitizenData higher = lower == first ? second : first;
            feed.add(ColonyKey.of(first.getColony()), friends ? "bond.friends" : "bond.odds", List.of(lower, higher), List.of());
            events.post(new ColonistBondTurned(lower, higher, friends));
        });
    }

    /** The colonists this one has a history with, by id: their rapport. */
    public Map<Integer, Integer> relationsOf(ICitizenData citizen) {
        return new HashMap<>(data.relations(ColonyKey.of(citizen.getColony()), citizen.getId()));
    }

    /** A new game day: in every colony, grown-ups who work or live together drift. */
    public void newDay() {
        newDay(colony -> true);
    }

    /**
     * Each home's street: the {@link #STREET_HOUSES} nearest other homes within {@link #STREET_REACH} blocks. However
     * dense the village, a home has a few neighbours, not half of it.
     */
    private static Map<Object, java.util.Set<Object>> street(List<ICitizenData> grownUps) {
        Map<Object, net.minecraft.core.BlockPos> homes = new java.util.LinkedHashMap<>();
        for (ICitizenData citizen : grownUps) {
            var home = citizen.getHomeBuilding();
            var position = home == null ? null : home.getPosition();
            if (position != null) {
                homes.putIfAbsent(home, position);
            }
        }
        Map<Object, java.util.Set<Object>> street = new java.util.HashMap<>();
        homes.forEach((home, position) -> street.put(home, homes.entrySet().stream()
                .filter(other -> other.getKey() != home && other.getValue().distSqr(position) <= (double) STREET_REACH * STREET_REACH)
                .sorted(java.util.Comparator.comparingDouble(other -> other.getValue().distSqr(position)))
                .limit(STREET_HOUSES).map(Map.Entry::getKey).collect(java.util.stream.Collectors.toSet())));
        return street;
    }

    /** A new game day for the colonies one of whose mayors played today: a colony nobody played stands still. */
    public void newDay(Predicate<IColony> played) {
        Colonies.all().stream().filter(played).forEach(this::drift);
    }

    private void drift(IColony colony) {
        ColonyKey key = ColonyKey.of(colony);
        List<ICitizenData> grownUps = colony.getCitizenManager().getCitizens().stream().filter(citizen -> !citizen.isChild()).toList();
        // Each colonist's workplace and home looked up once, not once a pair: a hundred colonists are some five thousand pairs.
        int count = grownUps.size();
        Object[] work = new Object[count];
        Object[] home = new Object[count];
        boolean[] contrary = new boolean[count];
        for (int i = 0; i < count; i++) {
            work[i] = grownUps.get(i).getWorkBuilding();
            home[i] = grownUps.get(i).getHomeBuilding();
            contrary[i] = personalities.archetype(grownUps.get(i)).contrariness() >= Drift.CONTRARY;
        }
        Map<Object, java.util.Set<Object>> street = street(grownUps);
        for (int i = 0; i < count; i++) {
            for (int j = i + 1; j < count; j++) {
                boolean coworkers = work[i] != null && work[i].equals(work[j]);
                boolean housemates = home[i] != null && home[i].equals(home[j]);
                boolean neighbours = !housemates && home[i] != null && home[j] != null
                        && (street.getOrDefault(home[i], java.util.Set.of()).contains(home[j])
                        || street.getOrDefault(home[j], java.util.Set.of()).contains(home[i]));
                if (!coworkers && !housemates && !neighbours) {
                    continue;
                }
                ICitizenData first = grownUps.get(i);
                ICitizenData second = grownUps.get(j);
                boolean compatible = !contrary[i] || !contrary[j];
                String pair = BondsData.pair(key, first.getId(), second.getId());
                double clicks = chemistry.applyAsDouble(Citizens.seed(pair));
                double roll = Dice.random().nextDouble();
                int step = coworkers || housemates
                        ? Drift.daily(coworkers, housemates, compatible, clicks, data.rapport(pair), roll)
                        : Drift.street(compatible, clicks, data.rapport(pair), roll);
                // Get-togethers: half again as fast, one step more on half the days the pair moves.
                if (step != 0 && Dice.random().nextDouble() < GET_TOGETHERS * Math.min(1, research.level(colony, Research.GET_TOGETHERS))) {
                    step += Integer.signum(step);
                }
                nudge(first, second, step);
            }
        }
    }
}
