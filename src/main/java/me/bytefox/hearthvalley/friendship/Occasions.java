package me.bytefox.hearthvalley.friendship;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import com.minecolonies.api.colony.workorders.IWorkOrder;
import com.minecolonies.api.colony.workorders.WorkOrderType;
import me.bytefox.hearthvalley.afterlife.Afterlife;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.ColonistCared;
import me.bytefox.hearthvalley.api.event.ColonistDied;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.events.ModEvents;

/**
 * What a player can thank a colonist for: help to that very player, something in the colonist's life (a new level, a child,
 * getting well, a building finished, the fair won), a raid lived through, or long honest work. An occasion waits a week or until the player's thanks,
 * which close all there are; other players thank on their own. Long work doesn't grow old. Server thread only.
 */
public final class Occasions {
    public static final String HELP = "help";
    public static final String CHILD = "child";
    public static final String WELL = "well";
    public static final String LEVEL = "level";
    public static final String BUILT = "built";
    public static final String FAIR = "fair";
    public static final String TOURNAMENT = "tournament";
    public static final String RAID = "raid";
    public static final String WORK = "work";
    /** What can be handed out by hand; {@link #WORK} is counted. */
    public static final List<String> KINDS = List.of(HELP, LEVEL, CHILD, WELL, BUILT, FAIR, TOURNAMENT, RAID);
    /** Help worth thanks, of {@link ColonistCared}'s kinds: a kind word or a close friend's cheer isn't. */
    private static final Set<String> HELPED = Set.of("cure", "bandage", "heal", "potion", "food", "repair", "boost", ColonistCared.DEFEND);

    private final Supplier<FriendshipLevels> levels;
    private final LongSupplier today;
    private OccasionData data = new OccasionData();

    public Occasions(Supplier<FriendshipLevels> levels, LongSupplier today, ModEvents events, Afterlife afterlife) {
        this.levels = levels;
        this.today = today;
        events.on(ColonistCared.class, cared -> {
            if (HELPED.contains(cared.kind())) {
                helped(cared.citizen(), cared.player());
            }
        });
        events.on(ColonistDied.class, died -> data.removeIf(Citizens.key(died.citizen())::equals));
        events.on(CitizenCameBack.class, back -> data.move(back.before(), back.after()));
        afterlife.onForget(gone -> data.removeIf(gone));
        afterlife.onPark((from, to) -> data.move(from, to));
    }

    public void attach(OccasionData data) {
        this.data = data;
    }

    /** Something happened that any mayor may thank the colonist for. */
    public void happened(ICitizenData citizen, String kind) {
        data.add(Citizens.key(citizen), kind, today.getAsLong());
    }

    /** A builder finished a work order: a new building or an upgrade is worth thanks, a repair or a removal isn't. */
    public void finished(IColony colony, IWorkOrder order) {
        if (order.getWorkOrderType() != WorkOrderType.BUILD && order.getWorkOrderType() != WorkOrderType.UPGRADE
                || order.getClaimedBy() == null) {
            return;
        }
        IBuilding hut = colony.getServerBuildingManager().getBuilding(order.getClaimedBy());
        if (hut != null) {
            hut.getAllAssignedCitizen().forEach(builder -> happened(builder, BUILT));
        }
    }

    /** The colonist helped the player, who may thank them for it. */
    public void helped(ICitizenData citizen, UUID player) {
        String key = Citizens.key(citizen, player);
        OccasionData.Deed last = data.deeds(key).get(HELP);
        // A guard's help comes with every blow: once a day is enough, unless it has been thanked for.
        if (last == null || last.day() != today.getAsLong() || last.order() <= data.closed(key).order()) {
            data.add(key, HELP, today.getAsLong());
        }
    }

    /** What the player can thank the colonist for now, the most personal and then the latest first. */
    public List<String> all(ICitizenData citizen, UUID player) {
        String who = Citizens.key(citizen);
        String key = Citizens.key(who, player);
        OccasionData.Closed closed = data.closed(key);
        long since = today.getAsLong() - levels.get().occasionDays();
        record Reason(String kind, OccasionData.Deed deed) {
        }
        List<Reason> reasons = new ArrayList<>();
        for (String about : List.of(key, who)) {
            data.deeds(about).forEach((kind, deed) -> {
                if (deed.day() > since && deed.order() > closed.order()) {
                    reasons.add(new Reason(kind, deed));
                }
            });
        }
        reasons.sort(Comparator.<Reason>comparingInt(reason -> reason.kind().equals(HELP) ? 0 : reason.kind().equals(RAID) ? 2 : 1)
                .thenComparing(reason -> -reason.deed().order()));
        List<String> kinds = new ArrayList<>(reasons.stream().map(Reason::kind).toList());
        if (citizen.getJob() != null && !citizen.isChild() && data.worked(who) - closed.worked() >= levels.get().workDays()) {
            kinds.add(WORK);
        }
        return kinds;
    }

    /** What happened of late that a present can be for, thanked for or not, the latest first. Long work isn't an event. */
    public List<Happening> lately(ICitizenData citizen, UUID player) {
        String who = Citizens.key(citizen);
        long since = today.getAsLong() - levels.get().occasionDays();
        return Stream.of(Citizens.key(who, player), who).flatMap(about -> data.deeds(about).entrySet().stream())
                .filter(deed -> deed.getValue().day() > since)
                .sorted(Comparator.comparingLong(deed -> -deed.getValue().order()))
                .map(deed -> new Happening(deed.getKey(), deed.getValue().day())).toList();
    }

    public Optional<String> reason(ICitizenData citizen, UUID player) {
        return all(citizen, player).stream().findFirst();
    }

    /** Days at work since any mayor last thanked the colonist. */
    public int unthanked(ICitizenData citizen) {
        String who = Citizens.key(citizen);
        return data.worked(who) - data.thankedAt(who);
    }

    /** Whether they have worked long enough without anyone's thanks to be worth them for that alone. */
    public boolean overlooked(ICitizenData citizen) {
        return unthanked(citizen) >= levels.get().workDays();
    }

    /** The player thanked the colonist: for everything there was. */
    public void thanked(ICitizenData citizen, UUID player) {
        data.close(Citizens.key(citizen, player), Citizens.key(citizen));
    }

    /** A new game day: one more day of work for those with a job in the colonies that were {@code played}. */
    public void newDay(Predicate<IColony> played) {
        for (IColony colony : Colonies.all()) {
            if (!played.test(colony)) {
                continue;
            }
            for (ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
                if (!citizen.isChild() && citizen.getJob() != null) {
                    data.workedADay(Citizens.key(citizen));
                }
            }
        }
        data.letGo(today.getAsLong() - levels.get().occasionDays());
    }
}
