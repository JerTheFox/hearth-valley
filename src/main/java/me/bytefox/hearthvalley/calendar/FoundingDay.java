package me.bytefox.hearthvalley.calendar;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.buildings.IBuilding;
import me.bytefox.hearthvalley.api.event.CalendarDayStarted;
import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.bonds.Drift;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.feed.Feed;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.talk.TalkMenu;
import me.bytefox.hearthvalley.village.Loneliness;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * Founding Day: each mayor helps one newcomer settle in, whoever came or grew up in the last year, or without any one of
 * those with the fewest friends. They choose who is to help, a master of the newcomer's trade or a neighbor who knows
 * people, and go and ask them. In the evening there is a salute over the town hall and the year is summed up. Server
 * thread only.
 */
public final class FoundingDay implements HolidayActivity {
    static final String HOLIDAY = "founding";
    /** The titles of a craft handed on. */
    static final String PUPIL = HOLIDAY + ".pupil";
    static final String MENTOR = HOLIDAY + ".mentor";
    /** The mayor would find somebody to help the colonist: one who is new, or one without friends. */
    static final String HELP = "founding.help";
    static final String FRIENDS = "founding.friends";
    /** Who is to help, {@code founding.ask:<id>:<how>:<name>}. */
    static final String ASK = "founding.ask:";
    /** The mayor asks the helper: {@code founding.agree:<the newcomer>}, or {@code founding.introduce:<who lacks friends>}. */
    static final String AGREE = "founding.agree:";
    static final String INTRODUCE = "founding.introduce:";
    /** How: the master teaches the craft; the one who has lived here the longest, or gets along with them, shows them around. */
    static final String CRAFT = "craft";
    static final String ELDER = "elder";
    static final String CLOSE = "close";
    /** Why somebody is on the day's list; the first two with the season after a dot. */
    private static final String CAME = "came.";
    private static final String GROWN = "grown.";
    private static final String NEW = "new";
    private static final String LONELY = "lonely";
    /** Before the number of their friends in a note. */
    static final String WITH = "|";
    private static final String NOTE = "hearthvalley.holiday.founding.who.";
    static final int OFFERED = 3;
    /** From this rapport a colonist gets along with another. */
    private static final int ALONG = 10;
    private static final int CLOSER = 10;
    /** The helper's friends the newcomer meets, and how many newcomers a helper has time for. */
    private static final int MET = 2;
    private static final int MOST_HELPED = 2;
    /** The mayor's friendship with both. */
    private static final int THANKS = 2;
    /** Calendar days a pupil and a mentor have their titles. */
    static final int TITLE_DAYS = 24;
    /** How long the evening's salute goes on, in ticks: a minute. */
    static final int SALUTE = 1200;
    /** The format of what the day keeps, see {@link Festival#own}. */
    private static final int VERSION = 1;

    /** Whom a mayor has in mind, both by {@link Citizens#key} and by name, and whether the helper has agreed. */
    private record Help(String newcomer, String newcomerName, String helper, String helperName, boolean craft, boolean lonely, boolean agreed) {
        private CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putString("newcomer", newcomer);
            tag.putString("newcomerName", newcomerName);
            tag.putString("helper", helper);
            tag.putString("helperName", helperName);
            tag.putBoolean("craft", craft);
            tag.putBoolean("lonely", lonely);
            tag.putBoolean("agreed", agreed);
            return tag;
        }

        private static Help load(CompoundTag tag) {
            return new Help(tag.getString("newcomer"), tag.getString("newcomerName"), tag.getString("helper"), tag.getString("helperName"),
                    tag.getBoolean("craft"), tag.getBoolean("lonely"), tag.getBoolean("agreed"));
        }
    }

    /** What the day keeps: each mayor's pair, and whether the evening has been. */
    private record Kept(Map<UUID, Help> helps, boolean settled) {
        private Kept with(UUID mayor, Help help) {
            Map<UUID, Help> more = new LinkedHashMap<>(helps);
            more.put(mayor, help);
            return new Kept(more, settled);
        }

        private List<Help> agreed() {
            return helps.values().stream().filter(Help::agreed).toList();
        }

        private boolean done(UUID mayor) {
            return helps.containsKey(mayor) && helps.get(mayor).agreed();
        }

        private CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.put("helps", Festival.byMayor(helps, Help::save));
            tag.putBoolean("settled", settled);
            return tag;
        }

        private static Kept load(CompoundTag tag) {
            return new Kept(Festival.byMayor(tag.getCompound("helps"), (all, mayor) -> Help.load(all.getCompound(mayor))), tag.getBoolean("settled"));
        }
    }

    /** A colonist who could help, and how. */
    private record Helper(ICitizenData citizen, String how) {
    }

    /** A newcomer: the calendar day they came or grew up, and why they are on the list. */
    private record Newcomer(ICitizenData citizen, int day, String kind) {
    }

    private final ColonyCalendar calendar;
    private final ColonistBonds bonds;
    private final FriendshipService friendship;
    private final Loneliness village;
    private final Feed feed;
    /** Whether the colonist is somewhere the mayor can walk up to. */
    private final Predicate<ICitizenData> here;
    private final Honors honors;
    private final Celebrations celebrations;

    public FoundingDay(ColonyCalendar calendar, ColonistBonds bonds, FriendshipService friendship, Loneliness village, Feed feed, ModEvents events,
                       Predicate<ICitizenData> here, Honors honors, Celebrations celebrations) {
        this.calendar = calendar;
        this.bonds = bonds;
        this.friendship = friendship;
        this.village = village;
        this.feed = feed;
        this.here = here;
        this.honors = honors;
        this.celebrations = celebrations;
        events.on(CalendarDayStarted.class, started -> started.colony().getCitizenManager().getCitizens().stream().filter(one -> !one.isChild())
                .forEach(one -> settled(one, started.date().day())));
        HolidayEvening.on(events, HOLIDAY, "sum up the year", this::settle);
    }

    @Override
    public String holiday() {
        return HOLIDAY;
    }

    private Optional<Festival> today(IColony colony) {
        return calendar.festival(ColonyKey.of(colony), HOLIDAY);
    }

    private static Kept kept(Festival festival) {
        return festival.<Kept>own(HOLIDAY, VERSION, (version, data) -> Kept.load(data)).orElseGet(() -> new Kept(Map.of(), false));
    }

    private void keep(Festival festival, Kept kept) {
        festival.own(HOLIDAY, VERSION, kept.save());
        calendar.data().setDirty();
    }

    /** The grown-ups who can take part: those the mayor can walk up to, or with nobody near them all. */
    private List<ICitizenData> able(IColony colony) {
        List<ICitizenData> fit = colony.getCitizenManager().getCitizens().stream().filter(Citizens::fit).toList();
        List<ICitizenData> near = fit.stream().filter(here).toList();
        return near.isEmpty() ? fit : near;
    }

    /** Whom the book points out to the mayors: the newest first, or those with the fewest friends. */
    private List<DayList.Listed> newcomers(Festival festival, IColony colony) {
        List<ICitizenData> able = able(colony);
        if (able.size() < 2) {
            return List.of();
        }
        List<Help> agreed = kept(festival).agreed();
        List<ICitizenData> left = able.stream().filter(one -> agreed.stream().noneMatch(help -> help.newcomer().equals(Citizens.key(one)))).toList();
        return DayList.of(calendar, festival, null, colony, one -> left.stream().anyMatch(other -> other.getId() == one.getId()), () -> choose(festival, left));
    }

    private List<DayList.Listed> choose(Festival festival, List<ICitizenData> people) {
        List<DayList.Listed> newcomers = people.stream().flatMap(one -> newcomer(one, festival.day).stream())
                .sorted(Comparator.comparingInt(Newcomer::day).thenComparing(one -> one.citizen().getId()).reversed()).limit(OFFERED)
                .map(one -> new DayList.Listed(one.citizen(), one.kind())).toList();
        return !newcomers.isEmpty() ? newcomers : people.stream()
                .sorted(Comparator.<ICitizenData>comparingInt(one -> friends(one).size()).thenComparing(ICitizenData::getId)).limit(OFFERED)
                .map(one -> new DayList.Listed(one, LONELY)).toList();
    }

    /** The colonist as a newcomer, if they came or grew up in the year before this calendar day. */
    private Optional<Newcomer> newcomer(ICitizenData citizen, int today) {
        return settled(citizen, today).filter(settled -> today - settled.day() < calendar.table().yearDays()).map(settled -> {
            String season = CalendarDate.SEASONS[new CalendarDate(settled.day(), calendar.table().seasonDays()).season()];
            return new Newcomer(citizen, settled.day(), settled.guessed() || settled.day() >= today ? NEW : (settled.grown() ? GROWN : CAME) + season);
        });
    }

    /**
     * Since when the colonist lives here as a grown-up, empty for the founders. In a world from before that was kept it is
     * guessed, once: the game's days tell, but there are more of them than of the calendar's.
     */
    private Optional<CalendarData.Settled> settled(ICitizenData citizen, int today) {
        String key = Citizens.key(citizen);
        if (calendar.data().settled(key) == null && calendar.data().birth(key) != null && village.cameLater(citizen)) {
            calendar.data().settled(key, new CalendarData.Settled((int) Math.clamp(today - village.daysHere(citizen), 0, today), false, true));
        }
        return Optional.ofNullable(calendar.data().settled(key));
    }

    /** The colonist's friends in the colony, the best first. */
    private List<ICitizenData> friends(ICitizenData citizen) {
        return HolidayPeople.closest(bonds, citizen, Drift.FRIENDS).filter(one -> !one.isChild()).toList();
    }

    /** Who can help this one: a master of their trade unless it is friends they lack, the oldest inhabitant, whoever they get along with best. */
    private List<Helper> helpers(Festival festival, ICitizenData newcomer, boolean lonely) {
        List<Help> agreed = kept(festival).agreed();
        List<ICitizenData> left = new ArrayList<>(able(newcomer.getColony()));
        left.removeIf(one -> one.getId() == newcomer.getId()
                || agreed.stream().filter(help -> help.helper().equals(Citizens.key(one))).count() >= MOST_HELPED);
        List<Helper> helpers = new ArrayList<>();
        Stream.of(
                Map.entry(CRAFT, Comparator.comparingInt(HolidayPeople::skill)),
                Map.entry(ELDER, Comparator.comparingLong(village::since).reversed()),
                Map.entry(CLOSE, Comparator.<ICitizenData>comparingInt(one -> bonds.rapport(newcomer, one)))).forEach(kind -> left.stream()
                .filter(one -> switch (kind.getKey()) {
                    case CRAFT -> !lonely && teaches(one, newcomer);
                    case CLOSE -> bonds.rapport(newcomer, one) >= ALONG;
                    default -> true;
                }).max(kind.getValue().thenComparing(ICitizenData::getId, Comparator.reverseOrder())).ifPresent(one -> {
                    helpers.add(new Helper(one, kind.getKey()));
                    left.remove(one);
                }));
        return helpers;
    }

    /** Whether the one knows the other's trade better than they do. */
    private static boolean teaches(ICitizenData master, ICitizenData pupil) {
        return master.getJob() != null && pupil.getJob() != null
                && master.getJob().getJobRegistryEntry().getKey().equals(pupil.getJob().getJobRegistryEntry().getKey())
                && HolidayPeople.skill(master) > HolidayPeople.skill(pupil);
    }

    /** The day's entry of the colonist, if this mayor can still find them help. */
    private Optional<DayList.Listed> listed(ICitizenData citizen, UUID player) {
        IColony colony = citizen.getColony();
        return today(colony).filter(festival -> Colonies.mayors(colony).contains(player) && !kept(festival).done(player))
                .flatMap(festival -> newcomers(festival, colony).stream().filter(one -> one.citizen().getId() == citizen.getId()).findFirst());
    }

    /** What the mayor has in mind and can still ask for; empty if one of the two can't take part any more, or it's done. */
    private Optional<Help> planned(IColony colony, UUID player) {
        return today(colony).filter(festival -> Colonies.mayors(colony).contains(player)).flatMap(festival -> {
            Kept kept = kept(festival);
            Help help = kept.helps().get(player);
            if (help == null || help.agreed()) {
                return Optional.empty();
            }
            ICitizenData newcomer = Citizens.of(colony, help.newcomer());
            ICitizenData helper = Citizens.of(colony, help.helper());
            return newcomer != null && helper != null && Citizens.fit(newcomer) && Citizens.fit(helper) && (!help.craft() || teaches(helper, newcomer))
                    && kept.agreed().stream().noneMatch(one -> one.newcomer().equals(help.newcomer()))
                    && kept.agreed().stream().filter(one -> one.helper().equals(help.helper())).count() < MOST_HELPED ? Optional.of(help) : Optional.empty();
        });
    }

    /** The newcomer hears who is to help them; until that one is asked the mayor can think again. */
    private Optional<TalkMenu.Answer> plan(ICitizenData citizen, UUID player, int with) {
        return listed(citizen, player).flatMap(listed -> {
            Festival festival = today(citizen.getColony()).orElseThrow();
            boolean lonely = listed.kind().equals(LONELY);
            return helpers(festival, citizen, lonely).stream().filter(one -> one.citizen().getId() == with).findFirst().map(helper -> {
                boolean craft = helper.how().equals(CRAFT);
                keep(festival, kept(festival).with(player, new Help(Citizens.key(citizen), citizen.getName(), Citizens.key(helper.citizen()),
                        helper.citizen().getName(), craft, lonely, false)));
                return new TalkMenu.Answer("holiday.founding.hope." + (craft ? "craft" : lonely ? "lonely" : "neighbors"), helper.citizen().getName())
                        .noted(Component.translatable("hearthvalley.menu.founding.next", helper.citizen().getName()));
            });
        });
    }

    /** The helper agrees, as they always do. */
    private Optional<TalkMenu.Answer> agree(ICitizenData helper, UUID player, String mayor) {
        IColony colony = helper.getColony();
        return planned(colony, player).filter(help -> help.helper().equals(Citizens.key(helper))).map(help -> {
            Festival festival = today(colony).orElseThrow();
            ICitizenData newcomer = Citizens.of(colony, help.newcomer());
            keep(festival, kept(festival).with(player, new Help(help.newcomer(), newcomer.getName(), help.helper(), helper.getName(), help.craft(),
                    help.lonely(), true)));
            String how = help.craft() ? "craft" : "neighbors";
            List<ICitizenData> met = help.craft() ? List.of()
                    : friends(helper).stream().filter(one -> one.getId() != newcomer.getId()).limit(MET).toList();
            bonds.nudge(newcomer, helper, CLOSER);
            met.forEach(one -> bonds.nudge(newcomer, one, CLOSER));
            friendship.change(newcomer, player, THANKS);
            friendship.change(helper, player, THANKS);
            if (help.craft()) {
                honors.grant(colony, PUPIL, newcomer, festival.day, TITLE_DAYS, player);
                honors.grant(colony, MENTOR, helper, festival.day, TITLE_DAYS, player);
            }
            feed.add(ColonyKey.of(colony), "holiday.founding." + how, List.of(newcomer, helper), List.of(mayor));
            calendar.record(colony, HOLIDAY, "founding." + how, List.of(newcomer.getName(), helper.getName(), mayor));
            calendar.did(colony, HOLIDAY, player);
            celebrations.meet(player, newcomer, helper,
                    () -> celebrations.inTurn(List.of(new Celebrations.Words(newcomer, "holiday.founding.thanks", helper.getName()))));
            return new TalkMenu.Answer("holiday.founding.agree." + how, newcomer.getName())
                    .noted(Component.translatable("hearthvalley.menu.founding.agreed." + (help.craft() ? how : how + "." + met.size()),
                            Stream.concat(Stream.of(newcomer, helper), met.stream()).map(ICitizenData::getName).toArray()));
        });
    }

    /** The evening: the year in the book and the chat, and the salute; only the book if the day was over first. */
    private void settle(HolidayEvening evening) {
        IColony colony = evening.colony();
        ColonyKey key = ColonyKey.of(colony);
        Festival festival = calendar.lastFestival(key);
        Kept kept = kept(festival);
        if (festival.day != evening.date().day() || kept.settled()) {
            return;
        }
        keep(festival, new Kept(kept.helps(), true));
        int[] year = calendar.year(key, true);
        List<String> names = new ArrayList<>(List.of(String.valueOf(year[0]), String.valueOf(year[1]), String.valueOf(year[2])));
        Optional<String> master = best(key, evening.date().year() - 1, "fair");
        Optional<String> champion = best(key, evening.date().year() - 1, "tournament");
        master.ifPresent(names::add);
        champion.ifPresent(names::add);
        String event = "founding.year" + (master.isPresent() ? champion.isPresent() ? ".both" : ".master" : champion.isPresent() ? ".champion" : "");
        calendar.record(colony, HOLIDAY, event, names);
        if (evening.late()) {
            return;
        }
        celebrations.announce(colony, Component.translatable("hearthvalley.holiday.past." + event, names.toArray()));
        kept.agreed().forEach(help -> celebrations.announce(colony, Component.translatable(
                "hearthvalley.holiday.founding.announce." + (help.craft() ? "craft" : "neighbors"), help.newcomerName(), help.helperName())));
        IBuilding hall = colony.getServerBuildingManager().getTownHall();
        BlockPos at = hall == null ? colony.getCenter() : hall.getPosition();
        celebrations.afterMenus(colony, () -> celebrations.salute(colony, at, SALUTE));
    }

    /** Whom this holiday of that year named: the Craftsperson or the Champion of the Year. */
    private Optional<String> best(ColonyKey colony, int year, String holiday) {
        return calendar.chronicle(colony).stream().filter(one -> one.year() == year && one.holiday().equals(holiday) && !one.names().isEmpty())
                .map(one -> one.names().getFirst()).reduce((before, after) -> after);
    }

    @Override
    public List<String> options(ICitizenData citizen, UUID player) {
        List<String> options = new ArrayList<>();
        planned(citizen.getColony(), player).filter(help -> help.helper().equals(Citizens.key(citizen)))
                .ifPresent(help -> options.add((help.lonely() ? INTRODUCE : AGREE) + Citizens.of(citizen.getColony(), help.newcomer()).getName()));
        listed(citizen, player).filter(one -> !helpers(today(citizen.getColony()).orElseThrow(), citizen, one.kind().equals(LONELY)).isEmpty())
                .ifPresent(one -> options.add(one.kind().equals(LONELY) ? FRIENDS : HELP));
        return options;
    }

    /** The helpers, also in place of one who can't be asked any more: the menu asks again. */
    @Override
    public List<String> choices(ICitizenData citizen, UUID player, String option) {
        if (!option.equals(HELP) && !option.equals(FRIENDS) && !option.startsWith(ASK)) {
            return List.of();
        }
        List<Helper> helpers = listed(citizen, player).map(one -> helpers(today(citizen.getColony()).orElseThrow(), citizen, one.kind().equals(LONELY)))
                .orElse(List.of());
        if (option.startsWith(ASK) && helpers.stream().anyMatch(one -> one.citizen().getId() == HolidayActivity.chosen(option))) {
            return List.of();
        }
        return helpers.stream().map(one -> HolidayActivity.choice(ASK, one.citizen(), one.how())).toList();
    }

    @Override
    public Optional<TalkMenu.Answer> answer(ICitizenData citizen, ServerPlayer player, String option) {
        return option.startsWith(ASK) ? plan(citizen, player.getUUID(), HolidayActivity.chosen(option))
                : option.startsWith(AGREE) || option.startsWith(INTRODUCE) ? agree(citizen, player.getUUID(), player.getGameProfile().getName()) : Optional.empty();
    }

    @Override
    public MayorBook.Festivity page(IColony colony, UUID player) {
        Festival festival = today(colony).orElse(null);
        if (festival == null) {
            return null;
        }
        if (!Colonies.mayors(colony).contains(player)) {
            return new MayorBook.Festivity("guest", List.of());
        }
        if (kept(festival).done(player)) {
            return new MayorBook.Festivity("done", List.of());
        }
        Help help = planned(colony, player).orElse(null);
        if (help != null) {
            return new MayorBook.Festivity("ask", List.of(somebody(Citizens.of(colony, help.helper()), help.craft() ? "craft" : "neighbors"),
                    somebody(Citizens.of(colony, help.newcomer()), "again")));
        }
        List<DayList.Listed> people = newcomers(festival, colony);
        return new MayorBook.Festivity(people.isEmpty() ? "nobody" : people.getFirst().kind().equals(LONELY) ? LONELY : "choose",
                people.stream().map(one -> somebody(one.citizen(), one.kind() + WITH + friends(one.citizen()).size())).toList());
    }

    private static MayorBook.Somebody somebody(ICitizenData citizen, String note) {
        return HolidayPeople.somebody(citizen, NOTE + note);
    }

    @Override
    public String chat(MayorBook.Festivity today) {
        return HolidayActivity.counted(today, "choose", LONELY);
    }

    @Override
    public List<String> told(IColony colony, UUID player) {
        return today(colony).map(festival -> {
            Kept kept = kept(festival);
            Help help = kept.helps().get(player);
            return List.of("newcomers to help: " + HolidayPeople.names(newcomers(festival, colony).stream().map(DayList.Listed::citizen)),
                    help == null ? "you have asked nobody to help yet" : help.helperName() + (help.agreed() ? " agreed to help " : " is yet to be asked to help ")
                            + help.newcomerName(), "helped today by all mayors: " + kept.agreed().size());
        }).orElse(List.of());
    }

    @Override
    public String state(IColony colony, UUID player) {
        Festival festival = today(colony).orElse(null);
        if (festival == null) {
            return "";
        }
        Kept kept = kept(festival);
        Help help = kept.helps().get(player);
        return "founding: " + (kept.settled() ? "evening over" : "evening at " + festival.evening) + ", listed "
                + newcomers(festival, colony).stream().map(one -> one.citizen().getName() + "=" + one.kind()).toList() + ", "
                + (help == null ? "nobody asked" : (help.agreed() ? "agreed: " : "to ask: ") + help.helperName() + " for " + help.newcomerName()
                + (help.craft() ? ", craft" : ", neighbors")) + ", " + kept.agreed().size() + " helped in all";
    }
}
