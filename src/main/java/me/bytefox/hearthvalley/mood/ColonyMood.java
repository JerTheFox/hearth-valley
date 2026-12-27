package me.bytefox.hearthvalley.mood;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * One colony's mood, at the pace of game days. Each occasion stirs a mood that fades over its own days; occasions of one
 * mood add up, so one new building is hardly felt and a busy day makes the colony proud. Below the table's
 * {@code calm} the colony is calm, and a mood that leads lasts until it has faded to half of that. A mood, once it
 * leads, holds for at least half a day: only one much stronger takes over sooner, or an urgent occasion (a raid, a
 * death) at once. An ongoing trouble (a raid, an outbreak) holds its mood while it lasts. Those an occasion touches
 * closely (a dead colonist's family) feel it twice as long. The village mourns a death by how many were close to the
 * dead, and only so long a week, however many die. A birth waits a raid out. Kept in memory: after a restart the colony
 * starts calm.
 * Idea from Living Colonists, without the model. Server thread only.
 */
public final class ColonyMood {
    /** How long a leading mood holds against a stronger one: half a game day. */
    static final long HOLD = MoodTable.DAY / 2;
    /** How much stronger a mood must be to take over before then. */
    static final double TAKE_OVER = 1.5;
    /** The most occasions of one mood add up to. */
    static final double MOST = 8;
    /** A mood that leads lasts until it has faded to this share of {@code calm}: it doesn't flicker in and out. */
    static final double LINGER = 0.5;

    /** The mood that leads now, how strongly it is felt, the strongest of what stirred it and who that was about last. */
    public record Leading(Mood mood, double intensity, String occasion, List<String> names) {
        static final Leading CALM = new Leading(Mood.CALM, 0, "", List.of());

        /** The mood as the lines about it are called: joy by what it came from ({@code joy.birth}), any other by its id. */
        public String words() {
            return mood == Mood.JOY ? mood.id() + "." + occasion : mood.id();
        }
    }

    private record Stir(String occasion, Mood mood, double strength, long at, long fade, List<String> names, Set<Integer> close,
                        MoodTable.Row row) {
        double intensity(long now, long fade) {
            return now < at ? 0 : strength * Math.max(0, 1 - (double) (now - at) / fade);
        }

        double intensity(long now) {
            return intensity(now, fade);
        }

        Stir at(long now) {
            return new Stir(occasion, mood, strength, now, fade, names, close, row);
        }
    }

    private final Supplier<MoodTable> table;
    private final List<Stir> stirs = new ArrayList<>();
    private Mood current = Mood.CALM;
    private long since;
    /** When the village mourned or is to mourn, from and until: the week's mourning is counted by them. */
    private final List<long[]> mournings = new ArrayList<>();

    public ColonyMood(Supplier<MoodTable> table) {
        this.table = table;
    }

    /** An occasion from the table happened, about {@code names}; {@code close} are colonists it touches closely. */
    public void raise(String occasion, List<String> names, Set<Integer> close, long now) {
        raise(occasion, names, close, 1, now);
    }

    /** The same in a colony of {@code residents}: the share of them who were close to the dead is how long it mourns. */
    public void raise(String occasion, List<String> names, Set<Integer> close, int residents, long now) {
        MoodTable.Row row = table.get().row(occasion);
        if (row.mood() == Mood.CALM || row.strength() <= 0) {
            return;
        }
        stirs.removeIf(stir -> stir.intensity(now, 2 * stir.fade()) <= 0);
        long fade = row.fadeTicks();
        if (row.mourning() != null) {
            long mourned = mourn(row.mourning(), close.size(), residents, now);
            if (mourned <= 0) {
                return;
            }
            // One mourning for all the dead: a second death makes it longer, not deeper.
            stirs.removeIf(stir -> stir.occasion().equals(occasion));
            // It leads until it has faded to the share of calm where a mood lets go.
            fade = Math.round(mourned / Math.max(0.01, 1 - table.get().calm() * LINGER / row.strength()));
        }
        stirs.add(new Stir(occasion, row.mood(), row.strength(), now, fade, List.copyOf(names), Set.copyOf(close), row));
        if (row.urgent() && row.mood() != current) {
            current = row.mood();
            since = now;
        }
    }

    /** How long the village mourns from now on for one more dead, within what is left of the week's mourning. */
    private long mourn(MoodTable.Mourning rule, int close, int residents, long now) {
        long week = now - 7 * MoodTable.DAY;
        mournings.removeIf(span -> span[1] <= week);
        long left = 0;
        long spent = 0;
        for (long[] span : mournings) {
            left = Math.max(left, span[1] - now);
            span[1] = Math.min(span[1], now);
            spent += span[1] - Math.max(span[0], week);
        }
        long mourned = Math.min(Math.max(left, rule.ticks(close, residents)), Math.round(rule.mostAWeek() * MoodTable.DAY) - spent);
        if (mourned > 0) {
            mournings.add(new long[] {now, now + mourned});
        }
        return mourned;
    }

    /**
     * An ongoing trouble still lasts: its mood stays as strong as when it began, and fades only once it's over. An
     * urgent one keeps what waits for its end as it was.
     */
    public void hold(String occasion, List<String> names, long now) {
        for (int i = 0; i < stirs.size(); i++) {
            Stir held = stirs.get(i);
            if (held.occasion().equals(occasion)) {
                stirs.set(i, held.at(now));
                if (held.row().urgent()) {
                    // Whatever was stirred since the last look waits from its own beginning.
                    stirs.replaceAll(stir -> stir.row().waits() ? stir.at(stir.at() + now - Math.max(held.at(), stir.at())) : stir);
                }
                return;
            }
        }
        raise(occasion, names, Set.of(), now);
    }

    /** A mood is over before its time: the raid has ended, the panic with it. */
    public void end(Mood mood) {
        stirs.removeIf(stir -> stir.mood() == mood);
    }

    public Leading leading(long now) {
        Map<Mood, Double> felt = felt(now);
        switchTo(leads(felt, now), now);
        return leading(current, felt, now);
    }

    /** What {@link #leading} would say now. Asking that starts the time a new mood holds for; this changes nothing. */
    Leading look(long now) {
        Map<Mood, Double> felt = felt(now);
        return leading(leads(felt, now), felt, now);
    }

    /** The mood that leads now: the current one, or another that takes over. */
    private Mood leads(Map<Mood, Double> felt, long now) {
        double calm = table.get().calm();
        Mood strongest = felt.entrySet().stream().filter(entry -> entry.getValue() >= calm)
                .max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(Mood.CALM);
        double held = felt.getOrDefault(current, 0.0);
        boolean over = current == Mood.CALM || held < calm * LINGER;
        return over || strongest != current && now - since >= HOLD && felt.getOrDefault(strongest, 0.0) > held * TAKE_OVER ? strongest : current;
    }

    private Leading leading(Mood mood, Map<Mood, Double> felt, long now) {
        if (mood == Mood.CALM) {
            return Leading.CALM;
        }
        Map<String, Double> causes = new HashMap<>();
        List<Stir> behind = stirs.stream().filter(stir -> stir.mood() == mood && stir.intensity(now) > 0).toList();
        behind.forEach(stir -> causes.merge(stir.occasion(), stir.intensity(now), Double::sum));
        Stir main = behind.stream().max(Comparator.<Stir>comparingDouble(stir -> causes.get(stir.occasion()))
                .thenComparingLong(Stir::at)).orElseThrow();
        return new Leading(mood, felt.get(mood), main.occasion(), main.names());
    }

    private void switchTo(Mood mood, long now) {
        if (mood != current) {
            current = mood;
            since = now;
        }
    }

    /** How strongly each mood is felt now: its occasions added up, to {@link #MOST} at most. */
    private Map<Mood, Double> felt(long now) {
        Map<Mood, Double> felt = new EnumMap<>(Mood.class);
        stirs.forEach(stir -> felt.merge(stir.mood(), stir.intensity(now), (a, b) -> Math.min(MOST, a + b)));
        return felt;
    }

    /** Whether the colonist still feels this mood: those it touched closely feel it twice as long. */
    public boolean feels(int citizen, Mood mood, long now) {
        return stirs.stream().filter(stir -> stir.mood() == mood)
                .mapToDouble(stir -> stir.intensity(now, stir.close().contains(citizen) ? 2 * stir.fade() : stir.fade()))
                .sum() >= table.get().calm();
    }

    /** For {@code /hvdebug mood}: every stir still felt at all, strongest first. */
    public List<String> describe(long now) {
        return stirs.stream().filter(stir -> stir.intensity(now) > 0)
                .sorted((a, b) -> Double.compare(b.intensity(now), a.intensity(now)))
                .map(stir -> String.format(java.util.Locale.ROOT, "%s %.1f (%s) %s", stir.mood().id(), stir.intensity(now),
                        stir.occasion(), stir.names()))
                .toList();
    }
}
