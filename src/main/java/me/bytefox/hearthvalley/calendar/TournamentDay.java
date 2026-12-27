package me.bytefox.hearthvalley.calendar;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.feed.Feed;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.friendship.Occasions;
import me.bytefox.hearthvalley.talk.TalkMenu;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * The Guards' Tournament: each mayor gives their ribbon to the guard they root for, which changes nothing about the odds.
 * In the evening the dice name the Champion of the Year, whom the level of their guard tower helps; from then until the
 * next holiday the favorite gives the ribbon back with how they did written on it. Server thread only.
 */
public final class TournamentDay implements HolidayActivity {
    static final String HOLIDAY = "tournament";
    /** The mayor gives the guard their ribbon, and takes it back after the evening. */
    static final String GIVE = "ribbon.give";
    static final String BACK = "ribbon.back";
    /** Whom the book points out: the most likely to win, one the mayor is friends with, and the least likely. */
    static final String STRONGEST = "strongest";
    static final String FRIEND = "friend";
    static final String DARK_HORSE = "dark_horse";
    static final String ONLY = "only";
    /** How a favorite did; {@link #OUT} is one who fell ill or was a guard no more. */
    static final String WON = "won";
    static final String LOST = "lost";
    static final String OUT = "out";
    /** Between a note's words and the numbers in them. */
    static final String WITH = "|";
    /** The rapport from which a guard is the mayor's friend, and how much more the favorite likes the mayor. */
    private static final int FRIENDS = 20;
    private static final int THANKS = 2;
    /** The format of what the day keeps, see {@link Festival#own}. */
    private static final int VERSION = 1;
    private static final String NOTE = "hearthvalley.holiday.tournament.guard.";
    /** The guard with this mayor's ribbon: no words, only their name and place under what the day says. */
    static final String YOURS = NOTE + "yours";

    /** A mayor's ribbon: the item's id, whose it is now by {@link Citizens#key} and by name, how they did ("" before the evening), and whether it is back. */
    private record Ribbon(UUID id, String citizen, String name, String outcome, boolean back) {
        private CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("id", id);
            tag.putString("citizen", citizen);
            tag.putString("name", name);
            tag.putString("outcome", outcome);
            tag.putBoolean("back", back);
            return tag;
        }

        private static Ribbon load(CompoundTag tag) {
            return new Ribbon(tag.getUUID("id"), tag.getString("citizen"), tag.getString("name"), tag.getString("outcome"),
                    tag.contains("back", Tag.TAG_BYTE) && tag.getBoolean("back"));
        }
    }

    /** What the day keeps: the ribbons by mayor, whether the evening has been, and the champion, "" for none. */
    private record Kept(Map<UUID, Ribbon> ribbons, boolean settled, String champion, String name) {
        private static final Kept NOTHING = new Kept(Map.of(), false, "", "");

        private Kept with(UUID mayor, Ribbon ribbon) {
            Map<UUID, Ribbon> more = new LinkedHashMap<>(ribbons);
            more.put(mayor, ribbon);
            return new Kept(more, settled, champion, name);
        }

        private CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.put("ribbons", Festival.byMayor(ribbons, Ribbon::save));
            tag.putBoolean("settled", settled);
            tag.putString("champion", champion);
            tag.putString("name", name);
            return tag;
        }

        private static Kept load(CompoundTag tag) {
            return new Kept(Festival.byMayor(tag.getCompound("ribbons"), (all, mayor) -> Ribbon.load(all.getCompound(mayor))),
                    tag.getBoolean("settled"), tag.getString("champion"), tag.getString("name"));
        }
    }

    private final ColonyCalendar calendar;
    private final FriendshipService friendship;
    private final Occasions occasions;
    private final Feed feed;
    /** Whether the colonist is somewhere the mayor can walk up to. */
    private final Predicate<ICitizenData> here;
    private final HolidayHands hands;
    private final Honors honors;
    private final Celebrations celebrations;

    public TournamentDay(ColonyCalendar calendar, FriendshipService friendship, Occasions occasions, Feed feed, ModEvents events,
                         Predicate<ICitizenData> here, HolidayHands hands, Honors honors, Celebrations celebrations) {
        this.calendar = calendar;
        this.friendship = friendship;
        this.occasions = occasions;
        this.feed = feed;
        this.here = here;
        this.hands = hands;
        this.honors = honors;
        this.celebrations = celebrations;
        HolidayEvening.on(events, HOLIDAY, "hold the tournament", this::settle);
    }

    @Override
    public String holiday() {
        return HOLIDAY;
    }

    private Optional<Festival> today(IColony colony) {
        return calendar.festival(ColonyKey.of(colony), HOLIDAY);
    }

    /** The tournament held last, today's too, until the next holiday. */
    private Optional<Festival> last(IColony colony) {
        ColonyKey key = ColonyKey.of(colony);
        return today(colony).or(() -> calendar.festive() && calendar.lastHoliday(key).filter(one -> one.id().equals(HOLIDAY)).isPresent()
                ? Optional.of(calendar.lastFestival(key)) : Optional.empty());
    }

    /** Whether the player gave a guard a ribbon on this day, a tournament or not. */
    static boolean gave(Festival festival, UUID player) {
        return festival.keeps(HOLIDAY) && kept(festival).ribbons().containsKey(player);
    }

    private static Kept kept(Festival festival) {
        return festival.<Kept>own(HOLIDAY, VERSION, (version, data) -> Kept.load(data)).orElse(Kept.NOTHING);
    }

    private void keep(Festival festival, Kept kept) {
        festival.own(HOLIDAY, VERSION, kept.save());
        calendar.data().setDirty();
    }

    /** Whether the ribbons can't be given any more: the evening has come. */
    private static boolean over(Festival festival) {
        return festival.evened || kept(festival).settled();
    }

    /** Whoever can compete: a guard of any kind in good health, not one still in training. */
    private static boolean competes(ICitizenData citizen) {
        return citizen.getJob() != null && citizen.getJob().isGuard() && Citizens.fit(citizen);
    }

    private static List<ICitizenData> guards(IColony colony) {
        return colony.getCitizenManager().getCitizens().stream().filter(TournamentDay::competes).toList();
    }

    /** How many of the dice's chances are the guard's: the level of the building they serve in. */
    private static int strength(ICitizenData guard) {
        try {
            return guard.getWorkBuilding() == null ? 1 : Math.max(1, guard.getWorkBuilding().getBuildingLevel());
        } catch (RuntimeException | LinkageError e) {
            return 1;
        }
    }

    /** The guards the book points out to this mayor today; any other will do as well. */
    private List<DayList.Listed> favorites(Festival festival, IColony colony, UUID player) {
        // With nobody near them they are all somewhere in the colony.
        boolean near = guards(colony).stream().anyMatch(here);
        Predicate<ICitizenData> able = citizen -> competes(citizen) && (!near || here.test(citizen));
        return DayList.of(calendar, festival, player, colony, able, () -> choose(guards(colony).stream().filter(able).toList(), player));
    }

    private List<DayList.Listed> choose(List<ICitizenData> guards, UUID player) {
        if (guards.size() == 1) {
            return List.of(new DayList.Listed(guards.getFirst(), ONLY));
        }
        Comparator<ICitizenData> stronger = Comparator.comparingInt(TournamentDay::strength).thenComparingInt(HolidayPeople::skill)
                .thenComparing(ICitizenData::getId, Comparator.reverseOrder());
        List<ICitizenData> left = new ArrayList<>(guards);
        List<DayList.Listed> chosen = new ArrayList<>();
        left.stream().max(stronger).ifPresent(one -> chosen.add(new DayList.Listed(one, STRONGEST)));
        chosen.forEach(one -> left.remove(one.citizen()));
        left.stream().filter(one -> friendship.rapport(one, player) >= FRIENDS)
                .max(Comparator.<ICitizenData>comparingInt(one -> friendship.rapport(one, player)).thenComparing(stronger)).ifPresent(one -> {
                    chosen.add(new DayList.Listed(one, FRIEND));
                    left.remove(one);
                });
        left.stream().min(stronger).ifPresent(one -> chosen.add(new DayList.Listed(one, DARK_HORSE)));
        return chosen;
    }

    /** Whether the mayor can give this guard their ribbon now: they have one a year. */
    boolean mayGive(ICitizenData guard, UUID player) {
        IColony colony = guard.getColony();
        return competes(guard) && here.test(guard) && Colonies.mayors(colony).contains(player)
                && today(colony).filter(festival -> !over(festival) && !kept(festival).ribbons().containsKey(player)).isPresent();
    }

    boolean give(ICitizenData guard, UUID player) {
        if (!mayGive(guard, player)) {
            return false;
        }
        Festival festival = today(guard.getColony()).orElseThrow();
        keep(festival, kept(festival).with(player, new Ribbon(UUID.randomUUID(), Citizens.key(guard), guard.getName(), "", false)));
        friendship.change(guard, player, THANKS);
        calendar.did(guard.getColony(), HOLIDAY, player);
        celebrations.afterMenu(player, () -> celebrations.ribbon(guard));
        return true;
    }

    /** The player's ribbon this colonist has to give back: the evening is over, or the whole day. */
    private Optional<Ribbon> waiting(ICitizenData citizen, UUID player) {
        return last(citizen.getColony()).filter(festival -> over(festival) || festival.evening < 0 && today(citizen.getColony()).isEmpty())
                .map(festival -> kept(festival).ribbons().get(player))
                .filter(ribbon -> !ribbon.back() && ribbon.citizen().equals(Citizens.key(citizen)));
    }

    /** The favorite gives the ribbon back; how they did, and whether it is in the mayor's hands and not at their feet. */
    private Optional<Map.Entry<String, Boolean>> back(ICitizenData citizen, UUID player, String mayor) {
        return waiting(citizen, player).map(ribbon -> {
            IColony colony = citizen.getColony();
            Festival festival = last(colony).orElseThrow();
            String outcome = ribbon.outcome().isEmpty() ? OUT : ribbon.outcome();
            keep(festival, kept(festival).with(player, new Ribbon(ribbon.id(), ribbon.citizen(), ribbon.name(), outcome, true)));
            HolidayNote note = HolidayNote.of(ribbon.id(), ColonyKey.of(colony), new CalendarDate(festival.day, calendar.table().seasonDays()), player,
                    Map.of(RibbonItem.WORN, ribbon.name(), RibbonItem.MAYOR, mayor, RibbonItem.OUTCOME, outcome));
            return Map.entry(outcome, hands.give(player, note));
        });
    }

    /** The evening: the dice name the champion, the colony hears who it is and each mayor how their favorite did. */
    private void settle(HolidayEvening evening) {
        IColony colony = evening.colony();
        ColonyKey key = ColonyKey.of(colony);
        Festival festival = calendar.lastFestival(key);
        Kept before = kept(festival);
        if (festival.day != evening.date().day() || before.settled()) {
            return;
        }
        List<ICitizenData> guards = guards(colony);
        ICitizenData champion = draw(guards);
        Map<UUID, Ribbon> ribbons = new LinkedHashMap<>();
        before.ribbons().forEach((mayor, ribbon) -> ribbons.put(mayor, new Ribbon(ribbon.id(), ribbon.citizen(), ribbon.name(),
                champion != null && ribbon.citizen().equals(Citizens.key(champion)) ? WON
                        : guards.stream().anyMatch(guard -> ribbon.citizen().equals(Citizens.key(guard))) ? LOST : OUT, ribbon.back())));
        keep(festival, new Kept(ribbons, true, champion == null ? "" : Citizens.key(champion), champion == null ? "" : champion.getName()));
        if (champion != null) {
            honors.award(colony, HOLIDAY, champion, festival.day, null);
            occasions.happened(champion, Occasions.TOURNAMENT);
            feed.add(key, "holiday.tournament.winner", List.of(champion), List.of());
            calendar.record(colony, HOLIDAY, "tournament.winner", List.of(champion.getName()));
            celebrations.announce(colony, Component.translatable("hearthvalley.holiday.tournament.announce" + (guards.size() == 1 ? ".alone" : ""),
                    champion.getName()));
        }
        ribbons.forEach((mayor, ribbon) -> celebrations.tell(mayor,
                Component.translatable("hearthvalley.holiday.tournament.favorite."
                        + (Citizens.of(colony, ribbon.citizen()) == null ? "gone" : ribbon.outcome()), ribbon.name())));
        if (champion != null && !evening.late()) {
            celebrations.afterMenus(colony, () -> celebrations.triumph(champion, () -> celebrations.congratulate(champion,
                    new Celebrations.Words(champion, "holiday.tournament." + (guards.size() == 1 ? "alone" : "champion")), "holiday.tournament.cheer")));
        }
    }

    /** One of them by the dice, each with as many chances as their {@link #strength}; null for nobody. */
    private static ICitizenData draw(List<ICitizenData> guards) {
        if (guards.isEmpty()) {
            return null;
        }
        int roll = Dice.random().nextInt(guards.stream().mapToInt(TournamentDay::strength).sum());
        for (ICitizenData guard : guards) {
            roll -= strength(guard);
            if (roll < 0) {
                return guard;
            }
        }
        return guards.getLast();
    }

    @Override
    public List<String> options(ICitizenData citizen, UUID player) {
        return waiting(citizen, player).isPresent() ? List.of(BACK) : mayGive(citizen, player) ? List.of(GIVE) : List.of();
    }

    @Override
    public Optional<TalkMenu.Answer> answer(ICitizenData citizen, ServerPlayer player, String option) {
        if (option.equals(GIVE) && give(citizen, player.getUUID())) {
            return Optional.of(new TalkMenu.Answer("holiday.tournament.ribbon"));
        }
        return !option.equals(BACK) ? Optional.empty() : back(citizen, player.getUUID(), player.getGameProfile().getName())
                .map(ribbon -> new TalkMenu.Answer("holiday.tournament.back." + ribbon.getKey())
                        .noted(ribbon.getValue() ? null : Component.translatable("hearthvalley.menu.ribbon.dropped")));
    }

    @Override
    public MayorBook.Festivity page(IColony colony, UUID player) {
        Festival festival = today(colony).orElse(null);
        if (festival == null) {
            return null;
        }
        Kept kept = kept(festival);
        Ribbon ribbon = kept.ribbons().get(player);
        ICitizenData favorite = ribbon == null || ribbon.back() ? null : Citizens.of(colony, ribbon.citizen());
        if (over(festival)) {
            // Named first, and last, or only: whoever has something left to give back is who to look for.
            List<MayorBook.Somebody> people = new ArrayList<>();
            if (!kept.name().isEmpty()) {
                ICitizenData champion = Citizens.of(colony, kept.champion());
                people.add(new MayorBook.Somebody(champion == null ? -1 : champion.getId(), kept.name(), ""));
            }
            if (favorite != null) {
                people.add(HolidayPeople.somebody(favorite, YOURS));
            }
            return new MayorBook.Festivity(favorite != null ? kept.name().isEmpty() ? "back.none" : "back" : kept.name().isEmpty() ? "nobody" : "done", people);
        }
        if (!Colonies.mayors(colony).contains(player)) {
            return new MayorBook.Festivity("guest", List.of());
        }
        if (ribbon != null) {
            return favorite == null ? new MayorBook.Festivity("gone", List.of(new MayorBook.Somebody(-1, ribbon.name(), "")))
                    : new MayorBook.Festivity("given", List.of(HolidayPeople.somebody(favorite, YOURS)));
        }
        int all = guards(colony).stream().mapToInt(TournamentDay::strength).sum();
        List<MayorBook.Somebody> people = favorites(festival, colony, player).stream().map(one -> HolidayPeople.somebody(one.citizen(),
                NOTE + one.kind() + WITH + strength(one.citizen()) + WITH + all)).toList();
        return new MayorBook.Festivity(people.isEmpty() ? "nobody" : "choose", people);
    }

    @Override
    public String chat(MayorBook.Festivity today) {
        return HolidayActivity.counted(today, "choose");
    }

    @Override
    public List<String> told(IColony colony, UUID player) {
        return last(colony).map(festival -> {
            Kept kept = kept(festival);
            Ribbon ribbon = kept.ribbons().get(player);
            return List.of(kept.settled() ? "champion of the tournament: " + (kept.name().isEmpty() ? "nobody" : kept.name()) : "the tournament is this evening",
                    "guards who can compete: " + HolidayPeople.names(guards(colony).stream()),
                    ribbon == null ? "you gave nobody your ribbon" : "you gave " + ribbon.name() + " your ribbon" + (ribbon.back() ? " and have it back" : ""));
        }).orElse(List.of());
    }

    @Override
    public String state(IColony colony, UUID player) {
        Festival festival = last(colony).orElse(null);
        if (festival == null) {
            return "";
        }
        Kept kept = kept(festival);
        Ribbon ribbon = kept.ribbons().get(player);
        StringBuilder out = new StringBuilder("tournament: ").append(kept.settled() ? "champion " + (kept.name().isEmpty() ? "nobody"
                : kept.name() + " " + kept.champion()) : "evening at " + festival.evening).append(", guards");
        guards(colony).forEach(guard -> out.append(' ').append(guard.getName()).append('=').append(strength(guard)));
        return out.append(", ribbon ").append(ribbon == null ? "not given" : "with " + ribbon.name() + " " + ribbon.citizen() + " "
                + (ribbon.outcome().isEmpty() ? "before the evening" : ribbon.outcome()) + (ribbon.back() ? ", taken back" : "")).toString();
    }
}
