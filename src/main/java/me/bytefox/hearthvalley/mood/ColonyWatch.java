package me.bytefox.hearthvalley.mood;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.LongSupplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.colonyEvents.descriptions.IBuildingEventDescription;
import com.minecolonies.api.colony.colonyEvents.descriptions.ICitizenEventDescription;
import com.minecolonies.api.colony.colonyEvents.descriptions.IColonyEventDescription;
import com.minecolonies.api.entity.citizen.Skill;
import com.minecolonies.api.eventbus.events.colony.citizens.CitizenAddedModEvent.CitizenAddedSource;
import com.minecolonies.api.util.Tuple;
import me.bytefox.hearthvalley.bonus.ColonyLife;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.Guarded;
import me.bytefox.hearthvalley.feed.ColonyNews;
import me.bytefox.hearthvalley.feed.Feed;
import me.bytefox.hearthvalley.friendship.Occasions;

/**
 * What happens in a colony, as its mood takes it and its news tell it: a raid starting and ending, the new entries of
 * MineColonies' own event log (a death, a birth, a child grown up, a building finished or upgraded), newcomers, and
 * troubles (an outbreak of illness, a colony unhappy for long). Checked every few seconds and as the server stops; what
 * happened before it started isn't news, so what is there then is remembered first. Idea from Living Colonists
 * ({@code ColonyEvents}), without the colony chat. Server thread only.
 */
public final class ColonyWatch {
    /** How often the colonies are checked, in server ticks: five seconds. */
    public static final int CHECK_TICKS = 100;
    /** The share of grown-ups who must be ill before the colony worries: an outbreak, not the odd cold a healer sees to. */
    public static final double SICK_SHARE = 0.2;
    /** MineColonies' happiness (0-10) below which a colony, if it stays so for {@link #UNHAPPY_FOR}, is glum. */
    static final double UNHAPPY = 5;
    /** How long a colony must stay unhappy to be glum: half a game day, so a bad hour is just that. */
    static final long UNHAPPY_FOR = MoodTable.DAY / 2;

    private final ColonyMoods moods;
    private final LongSupplier now;
    private final BiFunction<IColony, String, Set<Integer>> mourners;
    private final ColonyNews news;
    /** Told what a colonist may be thanked for; none until the mod sets it. */
    private BiConsumer<ICitizenData, String> occasions = (citizen, kind) -> {
    };
    private final Guarded guarded = new Guarded("The colonies' mood");
    /** Since when each colony has been unhappy, in server ticks. */
    private final Map<ColonyKey, Long> unhappySince = new HashMap<>();
    private final Guarded learning = new Guarded("Praise for a new level");

    /** The colonist's job with its main skill, and the level they had in it. */
    private record Learned(String job, int level) {
    }

    /** What each colonist knew at the last look, by {@code colony:citizen:name}. */
    private final Map<String, Learned> learned = new HashMap<>();
    /** Who was ill at the last look, by {@code colony:citizen:name}. */
    private final Set<String> ill = new HashSet<>();
    private final Map<ColonyKey, Boolean> raided = new HashMap<>();
    private final Map<ColonyKey, Set<IColonyEventDescription>> seen = new HashMap<>();

    /** @param mourners who in the colony grieves for a dead colonist of this name, by citizen id */
    public ColonyWatch(ColonyMoods moods, LongSupplier now, BiFunction<IColony, String, Set<Integer>> mourners, Feed feed) {
        this.moods = moods;
        this.now = now;
        this.mourners = mourners;
        this.news = new ColonyNews(feed);
    }

    /** Who hears of what each colonist lived through: a raid, a child born, an illness over, a new level ({@link Occasions}' kinds). */
    public void occasions(BiConsumer<ICitizenData, String> occasions) {
        this.occasions = occasions;
    }

    public void tick(net.minecraft.server.MinecraftServer server) {
        if (server.getTickCount() % CHECK_TICKS == 0) {
            look();
        }
    }

    /** One look at every colony; the last one as the server stops, for the next start only remembers what it finds ({@link #begin}). */
    public void look() {
        for (IColony colony : Colonies.all()) {
            guarded.run(() -> check(colony));
        }
    }

    /** The server started and its colonies are read: what is in their logs, and a raid that goes on, isn't news. */
    public void begin() {
        for (IColony colony : Colonies.all()) {
            guarded.run(() -> remember(colony));
        }
    }

    /** What the colony has now isn't news, whatever comes after is: at the server's start, and as a colony is founded. */
    public void remember(IColony colony) {
        seen.put(ColonyKey.of(colony), entries(colony));
        raided.put(ColonyKey.of(colony), colony.getRaiderManager().isRaided());
    }

    private static Set<IColonyEventDescription> entries(IColony colony) {
        Set<IColonyEventDescription> entries = Collections.newSetFromMap(new IdentityHashMap<>());
        entries.addAll(colony.getEventDescriptionManager().getEventDescriptions());
        return entries;
    }

    /** One look at the colony. */
    public void check(IColony colony) {
        guarded.run(() -> raid(colony));
        log(colony);
        troubles(colony);
        moods.look(colony);
        learning.run(() -> levels(colony));
    }

    /**
     * Who gained a level in the main skill of their job since the last look. The first look at a colonist, and at a new
     * job, only remembers the level.
     */
    private void levels(IColony colony) {
        for (ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
            String who = Citizens.named(citizen);
            Skill skill = citizen.isChild() ? null : ColonyLife.mainSkill(citizen);
            if (skill == null) {
                learned.remove(who);
                continue;
            }
            String job = citizen.getJob().getJobRegistryEntry().getKey() + " " + skill;
            int level = citizen.getCitizenSkillHandler().getLevel(skill);
            Learned before = learned.put(who, new Learned(job, level));
            if (before != null && before.job().equals(job) && level > before.level()) {
                occasions.accept(citizen, Occasions.LEVEL);
            }
        }
    }

    private void raid(IColony colony) {
        boolean raid = colony.getRaiderManager().isRaided();
        Boolean before = raided.put(ColonyKey.of(colony), raid);
        if (before == null || before == raid && !raid) {
            return;
        }
        if (raid != before) {
            news.raid(colony, raid ? "raid" : "raid_over");
        }
        if (raid) {
            moods.hold(colony, "raid", List.of());
        } else {
            moods.end(colony, Mood.PANIC);
            moods.raise(colony, "raid_over", List.of(), Set.of());
            colony.getCitizenManager().getCitizens().stream().filter(citizen -> !citizen.isChild())
                    .forEach(citizen -> occasions.accept(citizen, Occasions.RAID));
        }
    }

    private void log(IColony colony) {
        List<IColonyEventDescription> log = colony.getEventDescriptionManager().getEventDescriptions();
        Set<IColonyEventDescription> before = seen.put(ColonyKey.of(colony), entries(colony));
        // MineColonies drops the oldest entries one by one: none left of those before is a colony read from a backup.
        if (before == null || !before.isEmpty() && log.stream().noneMatch(before::contains)) {
            return;
        }
        for (IColonyEventDescription entry : log) {
            if (!before.contains(entry)) {
                guarded.run(() -> happened(colony, entry));
            }
        }
    }

    /**
     * Someone came to live in the colony. MineColonies' log has the first settlers but not those hired at the tavern, so
     * this goes by its event. The first settlers are news, but no occasion for joy: the colony has only begun.
     */
    public void arrived(ICitizenData citizen, CitizenAddedSource source) {
        if (source == CitizenAddedSource.BORN || source == CitizenAddedSource.RESURRECTED) {
            return;
        }
        news.arrived(citizen);
        if (source != CitizenAddedSource.INITIAL) {
            moods.raise(citizen.getColony(), "newcomer", List.of(citizen.getName()), Set.of());
        }
    }

    private void happened(IColony colony, IColonyEventDescription entry) {
        String type = entry.getEventTypeId().getPath();
        if (entry instanceof ICitizenEventDescription citizen) {
            String name = citizen.getCitizenName();
            switch (type) {
                case "citizen_died" -> {
                    Set<Integer> close = new HashSet<>(family(colony, name));
                    close.addAll(mourners.apply(colony, name));
                    moods.raise(colony, "death", List.of(name), close);
                    news.died(colony, name);
                }
                case "citizen_born" -> {
                    Set<Integer> parents = family(colony, name);
                    moods.raise(colony, "birth", List.of(name), parents);
                    news.born(colony, name);
                    colony.getCitizenManager().getCitizens().stream().filter(other -> parents.contains(other.getId()))
                            .forEach(parent -> occasions.accept(parent, Occasions.CHILD));
                }
                case "citizen_grown_up" -> moods.raise(colony, "grown_up", List.of(name), Set.of());
                default -> {
                }
            }
        } else if (entry instanceof IBuildingEventDescription building) {
            // Decorations, fields and every node of a mine are logged as built too.
            if ((type.equals("building_built") || type.equals("building_upgraded"))
                    && colony.getServerBuildingManager().getBuilding(building.getEventPos()) != null) {
                moods.raise(colony, type, List.of(building.getBuildingName()), Set.of());
                news.finished(colony, type, building.getBuildingName());
            }
        }
    }

    /**
     * Those a colonist's death or birth touches closely: their children, their parents (as MineColonies keeps parents,
     * by name) and their partner.
     */
    private static Set<Integer> family(IColony colony, String name) {
        Set<Integer> close = new HashSet<>();
        List<ICitizenData> all = colony.getCitizenManager().getCitizens();
        for (ICitizenData citizen : all) {
            Tuple<String, String> parents = citizen.getParents();
            if (parents != null && (name.equals(parents.getA()) || name.equals(parents.getB()))) {
                close.add(citizen.getId());
            }
            if (citizen.getName().equals(name) && parents != null) {
                all.stream().filter(other -> other.getName().equals(parents.getA()) || other.getName().equals(parents.getB()))
                        .forEach(other -> close.add(other.getId()));
            }
            ICitizenData partner = citizen.getPartner();
            if (partner != null && partner.getName().equals(name)) {
                close.add(citizen.getId());
            }
        }
        return Set.copyOf(close);
    }

    private void troubles(IColony colony) {
        for (ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
            // By name too: a dead colonist's id goes to the next newcomer, who wasn't ill.
            String who = Citizens.named(citizen);
            if (sick(citizen)) {
                ill.add(who);
            } else if (ill.remove(who)) {
                occasions.accept(citizen, Occasions.WELL);
            }
        }
        List<ICitizenData> grownUps = colony.getCitizenManager().getCitizens().stream().filter(citizen -> !citizen.isChild()).toList();
        if (grownUps.isEmpty()) {
            return;
        }
        List<String> sick = grownUps.stream().filter(ColonyWatch::sick).map(ICitizenData::getName).toList();
        if (sick.size() >= Math.max(1, SICK_SHARE * grownUps.size())) {
            moods.hold(colony, "illness", sick);
        }
        // Hunger and the homeless are MineColonies' own business, and its happiness weighs them with all the rest: a
        // colony that stays unhappy for half a day is glum.
        double happiness;
        try {
            happiness = colony.getOverallHappiness();
        } catch (RuntimeException | LinkageError e) {
            return;
        }
        if (happiness >= UNHAPPY) {
            unhappySince.remove(ColonyKey.of(colony));
        } else if (now.getAsLong() - unhappySince.computeIfAbsent(ColonyKey.of(colony), id -> now.getAsLong()) >= UNHAPPY_FOR) {
            moods.hold(colony, "unhappy", List.of());
        }
    }

    public static boolean sick(ICitizenData citizen) {
        try {
            return citizen.getCitizenDiseaseHandler() != null && citizen.getCitizenDiseaseHandler().isSick();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** A deleted colony: what was watched there goes. */
    public void forget(ColonyKey colony) {
        raided.remove(colony);
        seen.remove(colony);
        unhappySince.remove(colony);
        ill.removeIf(who -> Citizens.isIn(who, colony));
        learned.keySet().removeIf(who -> Citizens.isIn(who, colony));
    }

    /** The server stopped: next time, what is already in the logs isn't news. */
    public void clear() {
        raided.clear();
        seen.clear();
        unhappySince.clear();
        ill.clear();
        learned.clear();
    }
}
