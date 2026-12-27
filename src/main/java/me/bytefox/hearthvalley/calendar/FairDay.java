package me.bytefox.hearthvalley.calendar;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.api.event.CalendarDayStarted;
import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.feed.Feed;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.friendship.Occasions;
import me.bytefox.hearthvalley.talk.TalkMenu;
import me.bytefox.hearthvalley.village.Loneliness;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * The Summer Fair: the village nominates three colonists for Craftsperson of the Year, each for a reason of their own, and
 * the first of its mayors to choose names one of them. The other two congratulate the winner, who has the title and
 * learns their job faster until the next fair. If no mayor has chosen by the next calendar day, the village names one
 * itself. Server thread only.
 */
public final class FairDay implements HolidayActivity {
    /**
     * The player names the colonist Craftsperson of the Year, {@code fair.best:<how much faster they will learn, in per
     * cent>}, with {@link #JOBLESS} after it for one who has no job yet.
     */
    static final String BEST = "fair.best:";
    static final String JOBLESS = ":jobless";
    static final String HOLIDAY = "fair";
    /** What a colonist is nominated for: the best at their job; long at work without praise; the last to come to the colony. */
    static final String MASTER = "master";
    static final String OVERLOOKED = "overlooked";
    static final String NEWCOMER = "newcomer";
    /** In place of those there are none of: someone with another trade, or without any. */
    static final String CRAFT = "craft";
    static final String HELPER = "helper";
    static final int NOMINEES = 3;
    /** How much closer the others grow to the winner. */
    static final int CONGRATULATED = 10;

    private final ColonyCalendar calendar;
    private final ColonistBonds bonds;
    private final FriendshipService friendship;
    private final Occasions occasions;
    private final Loneliness village;
    private final Feed feed;
    /** Whether the colonist is somewhere the mayor can walk up to. */
    private final Predicate<ICitizenData> here;
    private final Honors honors;
    private final Celebrations celebrations;

    public FairDay(ColonyCalendar calendar, ColonistBonds bonds, FriendshipService friendship, Occasions occasions, Loneliness village,
                   Feed feed, ModEvents events, Predicate<ICitizenData> here, Honors honors, Celebrations celebrations) {
        this.honors = honors;
        this.celebrations = celebrations;
        this.calendar = calendar;
        this.bonds = bonds;
        this.friendship = friendship;
        this.occasions = occasions;
        this.village = village;
        this.feed = feed;
        this.here = here;
        events.on(CalendarDayStarted.class, started -> {
            try {
                close(started.colony(), started.date());
                nominees(started.colony());
            } catch (RuntimeException e) {
                HearthValley.LOGGER.warn("Could not keep the fair in colony {}", started.colony().getName(), e);
            }
        });
    }

    @Override
    public String holiday() {
        return HOLIDAY;
    }

    /** The colony's fair, while it is on. */
    private Optional<Festival> today(IColony colony) {
        return calendar.festival(ColonyKey.of(colony), HOLIDAY);
    }

    /** Who is nominated today, those still there and well; see {@link DayList}. */
    List<DayList.Listed> nominees(IColony colony) {
        return today(colony).map(festival -> DayList.of(calendar, festival, null, colony, Citizens::fit, () -> choose(colony))).orElse(List.of());
    }

    /** Three colonists with different trades where there are such, and without last year's winner if someone can stand in. */
    private List<DayList.Listed> choose(IColony colony) {
        List<ICitizenData> all = colony.getCitizenManager().getCitizens().stream().filter(Citizens::fit).toList();
        List<ICitizenData> near = all.stream().filter(here).toList();
        List<ICitizenData> people = near.size() >= NOMINEES ? near : all;
        Set<String> last = lastWinners(colony);
        List<ICitizenData> fresh = people.stream().filter(citizen -> !last.contains(citizen.getName())).toList();
        List<DayList.Listed> nominees = new ArrayList<>();
        Comparator<ICitizenData> mastery = Comparator.comparingInt(HolidayPeople::skill);
        Comparator<ICitizenData> unthanked = Comparator.comparingInt(occasions::unthanked);
        Comparator<ICitizenData> latest = Comparator.comparingLong(village::since).thenComparingInt(ICitizenData::getId);
        Predicate<ICitizenData> works = citizen -> citizen.getJob() != null;
        add(nominees, fresh, works, mastery, MASTER);
        add(nominees, fresh, works.and(occasions::overlooked), unthanked, OVERLOOKED);
        add(nominees, fresh, works.and(village::cameLater), latest, NEWCOMER);
        while (nominees.size() < NOMINEES && (add(nominees, fresh, works.and(citizen -> newTrade(nominees, citizen)), unthanked, CRAFT)
                || add(nominees, fresh, works.negate(), latest, HELPER)
                || add(nominees, fresh, works, unthanked, CRAFT)
                || add(nominees, people, works, mastery, nominees.isEmpty() ? MASTER : CRAFT)
                || add(nominees, people, works.negate(), latest, HELPER))) {
            // One more until there are three or nobody is left.
        }
        return nominees;
    }

    /** The first of those who fit and aren't nominated yet, someone with a trade not among them yet before the others. */
    private static boolean add(List<DayList.Listed> nominees, List<ICitizenData> people, Predicate<ICitizenData> fits, Comparator<ICitizenData> first,
                               String kind) {
        Optional<ICitizenData> one = people.stream()
                .filter(citizen -> nominees.stream().noneMatch(other -> other.citizen().getId() == citizen.getId())).filter(fits)
                .max(Comparator.<ICitizenData, Boolean>comparing(citizen -> newTrade(nominees, citizen)).thenComparing(first));
        one.ifPresent(citizen -> nominees.add(new DayList.Listed(citizen, kind)));
        return one.isPresent();
    }

    private static boolean newTrade(List<DayList.Listed> nominees, ICitizenData citizen) {
        return nominees.stream().noneMatch(other -> trade(other.citizen()).equals(trade(citizen)));
    }

    /** The translation key of the colonist's job, or of having none. */
    private static String trade(ICitizenData citizen) {
        return citizen.getJob() == null ? "hearthvalley.chat.no_job" : citizen.getJob().getJobRegistryEntry().getTranslationKey();
    }

    /** Who won last year, by name: the chronicle remembers no more of them. */
    private Set<String> lastWinners(IColony colony) {
        ColonyKey key = ColonyKey.of(colony);
        int year = calendar.date(key).map(CalendarDate::year).orElse(0);
        Set<String> names = new HashSet<>();
        calendar.chronicle(key).stream().filter(entry -> entry.holiday().equals(HOLIDAY) && entry.year() == year - 1)
                .forEach(entry -> names.add(entry.names().getFirst()));
        return names;
    }

    /** What the colonist is at today's fair for; empty for someone who isn't. */
    Optional<String> kind(ICitizenData citizen) {
        return nominees(citizen.getColony()).stream().filter(one -> one.citizen().getId() == citizen.getId()).map(DayList.Listed::kind).findFirst();
    }

    /** What this mayor can choose the colonist for now; empty once a mayor of the colony has chosen. */
    Optional<String> offer(ICitizenData citizen, UUID player) {
        return today(citizen.getColony()).filter(festival -> festival.winner == null
                && Colonies.mayors(citizen.getColony()).contains(player)).flatMap(festival -> kind(citizen));
    }

    /**
     * The mayor names the colonist Craftsperson of the Year: praise that doesn't wait for a week to pass, the title and
     * its experience till the next fair, and the other nominees grow closer to them. The colony hears of it, and sees it
     * once the mayor has closed the menu. False if the mayor can't choose them.
     */
    boolean win(ICitizenData citizen, UUID player, String mayor) {
        Optional<String> kind = offer(citizen, player);
        if (kind.isEmpty()) {
            return false;
        }
        IColony colony = citizen.getColony();
        Festival festival = today(colony).orElseThrow();
        List<ICitizenData> others = nominees(colony).stream().map(DayList.Listed::citizen).filter(other -> other.getId() != citizen.getId()).toList();
        others.forEach(other -> bonds.nudge(other, citizen, CONGRATULATED));
        // Any other mayor may praise them for it too.
        occasions.happened(citizen, Occasions.FAIR);
        festival.winner = new Festival.Winner(Citizens.key(citizen), citizen.getName());
        honors.award(colony, HOLIDAY, citizen, festival.day, player);
        friendship.thankedNow(citizen, player);
        occasions.thanked(citizen, player);
        feed.add(ColonyKey.of(colony), "holiday.fair.won", List.of(citizen), List.of(mayor));
        List<String> names = new ArrayList<>(List.of(citizen.getName(), trade(citizen), kindKey(kind.get()), mayor));
        if (!others.isEmpty()) {
            names.add(String.join(", ", others.stream().map(ICitizenData::getName).toList()));
        }
        calendar.record(colony, HOLIDAY, others.isEmpty() ? "fair.alone" : "fair.won", names);
        calendar.did(colony, HOLIDAY, player);
        celebrations.announce(colony, citizen.getJob() == null
                ? Component.translatable("hearthvalley.holiday.fair.announce.jobless", mayor, citizen.getName())
                : Component.translatable("hearthvalley.holiday.fair.announce", mayor, Component.translatable(trade(citizen)), citizen.getName()));
        celebrations.afterMenu(player, () -> celebrations.craft(citizen, () -> celebrations.congratulate(citizen, others, "holiday.fair.cheer")));
        return true;
    }

    private static String kindKey(String kind) {
        return "hearthvalley.holiday.fair.kind." + kind;
    }

    /** The fair is over and no mayor chose: the village names one of the nominees, whom any mayor may praise for it. */
    private void close(IColony colony, CalendarDate date) {
        ColonyKey key = ColonyKey.of(colony);
        Festival last = calendar.lastFestival(key);
        // Other holidays keep a list there as well, see DayList.
        boolean fair = calendar.lastHoliday(key).filter(one -> one.id().equals(HOLIDAY)).isPresent();
        if (!fair || last.nominees.isEmpty() || last.day == date.day() || last.winner != null || !calendar.festive()) {
            return;
        }
        ICitizenData master = last.nominees.stream().map(one -> Citizens.of(colony, one.citizen()))
                .filter(Objects::nonNull).filter(citizen -> citizen.getJob() != null).findFirst().orElse(null);
        // Once: tomorrow there is no fair to look back on.
        last.nominees.clear();
        calendar.data().setDirty();
        if (master != null) {
            feed.add(key, "holiday.fair.master", List.of(master), List.of());
            occasions.happened(master, Occasions.FAIR);
            honors.award(colony, HOLIDAY, master, last.day, null);
            celebrations.announce(colony, Component.translatable("hearthvalley.holiday.fair.announce.village",
                    Component.translatable(trade(master)), master.getName()));
            calendar.record(colony, HOLIDAY, "fair.master", List.of(master.getName(), trade(master)));
        }
    }

    @Override
    public List<String> options(ICitizenData citizen, UUID player) {
        return offer(citizen, player).map(kind -> BEST + honors.percent(HOLIDAY) + (citizen.getJob() == null ? JOBLESS : "")).stream().toList();
    }

    @Override
    public Optional<TalkMenu.Answer> answer(ICitizenData citizen, ServerPlayer player, String option) {
        String mayor = player.getGameProfile().getName();
        return option.startsWith(BEST) && win(citizen, player.getUUID(), mayor) ? Optional.of(new TalkMenu.Answer("praise.fair")
                .noted(Component.translatable("hearthvalley.feed.holiday.fair.won", citizen.getName(), mayor))) : Optional.empty();
    }

    @Override
    public List<String> told(IColony colony, UUID player) {
        return today(colony).map(festival -> List.of("Worker of the Year: " + (festival.winner == null ? "nobody is chosen yet" : festival.winner.name()),
                "nominees: " + HolidayPeople.names(nominees(colony).stream().map(DayList.Listed::citizen)))).orElse(List.of());
    }

    /** The nominees and what each is there for, and the winner. */
    @Override
    public String state(IColony colony, UUID player) {
        return today(colony).map(festival -> "fair: " + (festival.winner == null ? "nobody chosen" : "winner " + festival.winner.name()) + ", nominees "
                + nominees(colony).stream().map(one -> one.citizen().getName() + "=" + one.kind()).toList()).orElse("");
    }

    /** With how many were nominated. */
    @Override
    public String chat(MayorBook.Festivity today) {
        String state = HolidayActivity.super.chat(today);
        return !state.equals("choose") ? state : state + "." + (today == null || today.people().isEmpty() ? NOMINEES : today.people().size());
    }

    @Override
    public MayorBook.Festivity page(IColony colony, UUID player) {
        Festival festival = today(colony).orElse(null);
        if (festival == null) {
            return null;
        }
        Festival.Winner winner = festival.winner;
        if (winner != null) {
            ICitizenData citizen = Citizens.of(colony, winner.citizen());
            return new MayorBook.Festivity("done", List.of(new MayorBook.Somebody(citizen == null ? -1 : citizen.getId(), winner.name(), "")));
        }
        List<MayorBook.Somebody> people = nominees(colony).stream()
                .map(one -> HolidayPeople.somebody(one.citizen(), kindKey(one.kind()))).toList();
        return new MayorBook.Festivity(!Colonies.mayors(colony).contains(player) ? "guest" : people.isEmpty() ? "nobody" : "choose", people);
    }
}
