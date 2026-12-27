package me.bytefox.hearthvalley.calendar;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.api.event.BouquetGiven;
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
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * The Flower Festival's bouquet: each mayor takes one from a colonist to a neighbour of the mayor's choice, someone they
 * don't get along with, someone who could be a friend or someone they hardly know, and the two grow closer.
 * Server thread only.
 */
public final class FlowerDay implements HolidayActivity {
    /** Whom the colonist's bouquet is for, {@code bouquet.for:<id>:<how they get along>:<name>}. */
    static final String BOUQUET = "bouquet";
    static final String BOUQUET_FOR = "bouquet.for:";
    /** The bouquet the player has for the colonist: {@code bouquet.give:<whose>}. */
    static final String BOUQUET_GIVE = "bouquet.give:";
    /** It isn't with the player, greyed: {@code bouquet.missing:<who makes another>}; and its giver is asked for another. */
    static final String BOUQUET_MISSING = "bouquet.missing:";
    static final String BOUQUET_LOST = "bouquet.lost";
    static final String HOLIDAY = "flowers";
    /** Neighbours a giver names, at most. */
    static final int OFFERED = 3;
    /** How much closer the bouquet brings the two, and where a quarrel gets to at least; strangers know each other then. */
    static final int CLOSER = 10;
    static final int PEACE = -20;
    /** Colonists the book names to get a bouquet from. */
    static final int GIVERS = 3;
    /** The mayor's friendship with both. */
    static final int THANKS = 2;

    /** Someone a colonist could send their bouquet to. */
    record Offer(ICitizenData to, String kind) {
    }

    /** A bouquet handed to the mayor for a colonist; not {@code inHand}: it lies by them, there was no room. */
    record Taken(ICitizenData to, String kind, boolean inHand) {
    }

    /** A bouquet that found its way: {@code event} is what became of the two. */
    record Given(ICitizenData from, String kind, String event) {
    }

    private final ColonyCalendar calendar;
    private final ColonistBonds bonds;
    private final FriendshipService friendship;
    private final Feed feed;
    private final ModEvents events;
    /** Whether the colonist is somewhere the mayor can walk up to. */
    private final Predicate<ICitizenData> here;
    private final HolidayHands hands;
    private final Celebrations celebrations;

    public FlowerDay(ColonyCalendar calendar, ColonistBonds bonds, FriendshipService friendship, Feed feed, ModEvents events, Predicate<ICitizenData> here,
                     HolidayHands hands, Celebrations celebrations) {
        this.celebrations = celebrations;
        this.hands = hands;
        this.calendar = calendar;
        this.bonds = bonds;
        this.friendship = friendship;
        this.feed = feed;
        this.events = events;
        this.here = here;
    }

    @Override
    public String holiday() {
        return HOLIDAY;
    }

    /** The colony's day of bouquets, while it is on. */
    private Optional<Festival> today(IColony colony) {
        return calendar.festival(ColonyKey.of(colony), HOLIDAY);
    }

    private static boolean delivered(Festival festival, UUID player) {
        Festival.Bouquet bouquet = festival.bouquets.get(player);
        return bouquet != null && bouquet.delivered();
    }

    /** Whom the colonist could send a bouquet with this mayor; nobody once the mayor has brought theirs. */
    List<Offer> offers(ICitizenData giver, UUID player) {
        IColony colony = giver.getColony();
        Festival festival = today(colony).orElse(null);
        return festival == null || delivered(festival, player) || !Colonies.mayors(colony).contains(player) || !here.test(giver)
                ? List.of() : offers(festival, giver);
    }

    private List<Offer> offers(Festival festival, ICitizenData giver) {
        if (!Citizens.fit(giver)) {
            return List.of();
        }
        Map<Integer, Integer> relations = bonds.relationsOf(giver);
        List<ICitizenData> others = new ArrayList<>(giver.getColony().getCitizenManager().getCitizens().stream()
                .filter(other -> other.getId() != giver.getId() && Citizens.fit(other) && here.test(other) && !brought(festival, giver, other))
                .toList());
        Comparator<ICitizenData> closer = Comparator.comparingInt(other -> relations.getOrDefault(other.getId(), 0));
        List<Offer> offers = new ArrayList<>();
        others.stream().filter(other -> relations.getOrDefault(other.getId(), 0) <= -HolidayPeople.ACQUAINTED).min(closer)
                .ifPresent(other -> offers.add(new Offer(other, HolidayPeople.QUARREL)));
        others.stream().filter(other -> relations.getOrDefault(other.getId(), 0) >= HolidayPeople.ACQUAINTED
                && relations.getOrDefault(other.getId(), 0) < Drift.FRIENDS).max(closer).ifPresent(other -> offers.add(new Offer(other, HolidayPeople.WARM)));
        // The rest are those with the fewest acquaintances, the newest first.
        Map<Integer, Long> knows = new HashMap<>();
        others.removeIf(other -> Math.abs(relations.getOrDefault(other.getId(), 0)) >= HolidayPeople.ACQUAINTED);
        others.forEach(other -> knows.put(other.getId(),
                bonds.relationsOf(other).values().stream().filter(rapport -> Math.abs(rapport) >= HolidayPeople.ACQUAINTED).count()));
        others.stream().sorted(Comparator.<ICitizenData>comparingLong(other -> knows.get(other.getId()))
                        .thenComparing(ICitizenData::getId, Comparator.reverseOrder()))
                .limit(OFFERED - offers.size()).forEach(other -> offers.add(new Offer(other, HolidayPeople.STRANGER)));
        return offers;
    }

    /**
     * Whom the book sends the mayor to for a bouquet, any other grown-up will do as well: one who is in a quarrel, one who
     * gets along with somebody and one who barely knows a neighbor, or whoever there is.
     */
    private List<DayList.Listed> givers(Festival festival, IColony colony) {
        return DayList.of(calendar, festival, null, colony, giver -> here.test(giver) && !offers(festival, giver).isEmpty(), () -> {
            List<ICitizenData> people = people(colony).filter(Citizens::fit).toList();
            Map<ICitizenData, List<String>> kinds = new LinkedHashMap<>();
            people.forEach(giver -> kinds.put(giver, kinds(festival, giver, people)));
            kinds.values().removeIf(List::isEmpty);
            List<DayList.Listed> givers = new ArrayList<>();
            for (String kind : List.of(HolidayPeople.QUARREL, HolidayPeople.WARM, HolidayPeople.STRANGER)) {
                kinds.entrySet().stream().filter(one -> one.getValue().contains(kind)).findFirst().ifPresent(one -> {
                    givers.add(new DayList.Listed(one.getKey(), kind));
                    kinds.remove(one.getKey());
                });
            }
            kinds.entrySet().stream().limit(GIVERS - givers.size()).forEach(one -> givers.add(new DayList.Listed(one.getKey(), one.getValue().getFirst())));
            return givers;
        });
    }

    /** What the colonist's bouquets could do, as in {@link #offers(Festival, ICitizenData)}, without choosing for whom. */
    private List<String> kinds(Festival festival, ICitizenData giver, List<ICitizenData> people) {
        Map<Integer, Integer> relations = bonds.relationsOf(giver);
        Set<String> kinds = new HashSet<>();
        people.stream().filter(other -> other.getId() != giver.getId() && !brought(festival, giver, other)).forEach(other -> {
            int rapport = relations.getOrDefault(other.getId(), 0);
            if (rapport < Drift.FRIENDS) {
                kinds.add(HolidayPeople.along(rapport));
            }
        });
        return Stream.of(HolidayPeople.QUARREL, HolidayPeople.WARM, HolidayPeople.STRANGER).filter(kinds::contains).toList();
    }

    private static boolean brought(Festival festival, ICitizenData one, ICitizenData other) {
        return festival.bouquets.values().stream().anyMatch(bouquet -> bouquet.brought(Citizens.key(one), Citizens.key(other)));
    }

    /** The mayor takes the colonist's bouquet for the one they named, instead of any taken before; empty if they didn't. */
    Optional<Taken> take(ICitizenData giver, UUID player, int to) {
        Festival festival = today(giver.getColony()).orElse(null);
        return offers(giver, player).stream().filter(one -> one.to().getId() == to).findFirst().map(offer -> {
            Festival.Bouquet before = festival.bouquets.get(player);
            String from = Citizens.key(giver);
            String whom = Citizens.key(offer.to());
            // The same bouquet again is still that one.
            if (before == null || !before.from().equals(from) || !before.to().equals(whom)) {
                if (before != null) {
                    hands.takeAll(player, before.id());
                }
                before = new Festival.Bouquet(UUID.randomUUID(), from, whom, offer.kind(), false);
                festival.bouquets.put(player, before);
            }
            return hand(before, giver, offer.to(), player);
        });
    }

    /** The giver makes the mayor another bouquet for the same colonist, once the one they took isn't with them. */
    Optional<Taken> replace(ICitizenData giver, UUID player) {
        return lost(giver, player).map(to -> hand(today(giver.getColony()).orElseThrow().bouquets.get(player), giver, to, player));
    }

    private Taken hand(Festival.Bouquet bouquet, ICitizenData from, ICitizenData to, UUID player) {
        calendar.data().setDirty();
        ColonyKey colony = ColonyKey.of(from.getColony());
        return new Taken(to, bouquet.kind(), hands.hold(player, bouquet.id()) || hands.give(player, HolidayNote.of(bouquet.id(), colony,
                calendar.date(colony).orElseThrow(), player, Map.of(BouquetItem.FROM, from.getName(), BouquetItem.TO, to.getName()))));
    }

    /** Whether the festival a bouquet is from has passed in its colony, a deleted one's too. */
    public boolean passed(HolidayNote note) {
        try {
            ColonyKey colony = ColonyKey.parse(note.colony());
            return calendar.today(colony).filter(date -> date.day() == note.day()).isEmpty()
                    || calendar.holiday(colony).filter(holiday -> holiday.id().equals(HOLIDAY)).isEmpty();
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** Whether the bouquet the mayor took is with them. */
    private boolean holds(IColony colony, UUID player) {
        return today(colony).map(festival -> festival.bouquets.get(player)).filter(bouquet -> hands.hold(player, bouquet.id())).isPresent();
    }

    /** Who sent the bouquet the mayor has with them for the colonist, if there is one. */
    Optional<ICitizenData> sender(ICitizenData to, UUID player) {
        return carriedTo(to, player).filter(from -> holds(to.getColony(), player));
    }

    /** Who can make another bouquet for the colonist, when the mayor took one for them and it isn't with them; "" for nobody at hand. */
    Optional<String> missing(ICitizenData to, UUID player) {
        return carriedTo(to, player).filter(from -> !holds(to.getColony(), player)).map(from -> here.test(from) ? from.getName() : "");
    }

    private Optional<ICitizenData> carriedTo(ICitizenData to, UUID player) {
        return today(to.getColony()).flatMap(festival -> carried(festival, to.getColony(), player))
                .filter(pair -> pair.get(1).getId() == to.getId()).map(List::getFirst);
    }

    /** Whom the colonist's bouquet was for, when the mayor who took it doesn't have it with them. */
    Optional<ICitizenData> lost(ICitizenData from, UUID player) {
        IColony colony = from.getColony();
        return today(colony).flatMap(festival -> carried(festival, colony, player))
                .filter(pair -> pair.get(0).getId() == from.getId() && here.test(from) && !holds(colony, player)).map(List::getLast);
    }

    @Override
    public List<String> told(IColony colony, UUID player) {
        return today(colony).map(festival -> {
            Festival.Bouquet bouquet = festival.bouquets.get(player);
            return bouquet == null ? "you have taken no bouquet yet" : "your bouquet is from " + HolidayPeople.name(colony, bouquet.from()) + " to "
                    + HolidayPeople.name(colony, bouquet.to()) + ", " + (bouquet.delivered() ? "and you brought it"
                    : hands.hold(player, bouquet.id()) ? "and you have it with you" : "but you don't have it with you");
        }).stream().toList();
    }

    /** The bouquet the player took and whether it is with them. */
    @Override
    public String state(IColony colony, UUID player) {
        Festival.Bouquet bouquet = today(colony).map(festival -> festival.bouquets.get(player)).orElse(null);
        return bouquet == null ? "no bouquet" : "bouquet " + bouquet.from() + " -> " + bouquet.to() + " " + bouquet.kind() + ", "
                + (bouquet.delivered() ? "brought" : hands.hold(player, bouquet.id()) ? "with you" : "not with you");
    }

    /** The giver and whom the mayor's bouquet is for, while it can still be brought. */
    private static Optional<List<ICitizenData>> carried(Festival festival, IColony colony, UUID player) {
        Festival.Bouquet bouquet = festival.bouquets.get(player);
        if (bouquet == null || bouquet.delivered() || !Colonies.mayors(colony).contains(player)
                || festival.bouquets.values().stream().anyMatch(other -> other.brought(bouquet.from(), bouquet.to()))) {
            return Optional.empty();
        }
        ICitizenData from = Citizens.of(colony, bouquet.from());
        ICitizenData to = Citizens.of(colony, bouquet.to());
        return from == null || to == null || !Citizens.fit(to) ? Optional.empty() : Optional.of(List.of(from, to));
    }

    /** The mayor brings the colonist the bouquet: the two are closer, both like the mayor more, and the year remembers it. */
    Optional<Given> give(ICitizenData to, UUID player, String mayor) {
        return sender(to, player).map(from -> {
            IColony colony = to.getColony();
            Festival festival = today(colony).orElseThrow();
            Festival.Bouquet bouquet = festival.bouquets.get(player);
            hands.take(player, bouquet.id());
            festival.bouquets.put(player, new Festival.Bouquet(bouquet.id(), bouquet.from(), bouquet.to(), bouquet.kind(), true));
            int before = bonds.rapport(from, to);
            int after = Math.max(before + CLOSER, bouquet.kind().equals(HolidayPeople.QUARREL) ? PEACE : HolidayPeople.ACQUAINTED);
            bonds.nudge(from, to, after - before);
            String event = HOLIDAY + "." + (before <= -Drift.FRIENDS ? "peace" : after >= Drift.FRIENDS && before < Drift.FRIENDS ? "friends"
                    : bouquet.kind().equals(HolidayPeople.STRANGER) ? "met" : "closer");
            friendship.change(from, player, THANKS);
            friendship.change(to, player, THANKS);
            // New friends are in the feed already.
            if (!event.endsWith("friends")) {
                feed.add(ColonyKey.of(colony), "holiday." + event, List.of(from, to), List.of(mayor));
            }
            calendar.record(colony, HOLIDAY, event, List.of(from.getName(), to.getName(), mayor));
            events.post(new BouquetGiven(from, to, player, event.substring(HOLIDAY.length() + 1)));
            calendar.did(colony, HOLIDAY, player);
            celebrations.afterMenu(player, () -> show(from, to));
            return new Given(from, bouquet.kind(), event);
        });
    }

    /** Whoever has the bouquet now, and its sender if they are near enough to see it, are glad for all to see. */
    private void show(ICitizenData from, ICitizenData to) {
        List<Celebrations.Words> words = new ArrayList<>(List.of(new Celebrations.Words(to, "holiday.flowers.thanks", from.getName())));
        celebrations.petals(to);
        if (celebrations.together(from, to)) {
            celebrations.petals(from);
            words.add(new Celebrations.Words(from, "holiday.flowers.sent", to.getName()));
        }
        celebrations.inTurn(words);
    }

    @Override
    public List<String> options(ICitizenData citizen, UUID player) {
        List<String> options = new ArrayList<>();
        sender(citizen, player).ifPresent(from -> options.add(BOUQUET_GIVE + from.getName()));
        missing(citizen, player).ifPresent(from -> options.add(BOUQUET_MISSING + from));
        if (lost(citizen, player).isPresent()) {
            options.add(BOUQUET_LOST);
        }
        if (!offers(citizen, player).isEmpty()) {
            options.add(BOUQUET);
        }
        return options;
    }

    @Override
    public List<String> choices(ICitizenData citizen, UUID player, String option) {
        return option.equals(BOUQUET) ? offers(citizen, player).stream()
                .map(offer -> HolidayActivity.choice(BOUQUET_FOR, offer.to(), offer.kind())).toList() : List.of();
    }

    @Override
    public Optional<TalkMenu.Answer> answer(ICitizenData citizen, ServerPlayer player, String option) {
        if (option.startsWith(BOUQUET_GIVE)) {
            return give(citizen, player.getUUID(), player.getGameProfile().getName())
                    .map(given -> new TalkMenu.Answer("holiday.flowers.receive." + given.kind(), given.from().getName())
                            .noted(Component.translatable("hearthvalley.feed.holiday." + given.event(), given.from().getName(), citizen.getName(),
                                    player.getGameProfile().getName())));
        }
        if (option.equals(BOUQUET_LOST)) {
            return replace(citizen, player.getUUID()).map(taken -> handed("holiday.flowers.again", taken));
        }
        if (option.startsWith(BOUQUET_FOR)) {
            return take(citizen, player.getUUID(), HolidayActivity.chosen(option)).map(taken -> handed("holiday.flowers.send." + taken.kind(), taken));
        }
        return Optional.empty();
    }

    private static TalkMenu.Answer handed(String occasion, Taken taken) {
        return new TalkMenu.Answer(occasion, taken.to().getName()).noted(Component.translatable(
                "hearthvalley.menu.bouquet." + (taken.inHand() ? "taken" : "dropped"), taken.to().getName()));
    }

    /** Whom the player's bouquet is for notices it: they have brought it to them. */
    @Override
    public Optional<String> opening(ICitizenData citizen, UUID player) {
        return sender(citizen, player).map(from -> "holiday.flowers.meet");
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
        if (delivered(festival, player)) {
            return new MayorBook.Festivity("done", List.of());
        }
        // Whom it is for comes first: that is who to look for.
        boolean holds = holds(colony, player);
        return carried(festival, colony, player).filter(pair -> holds || here.test(pair.get(0)))
                .map(pair -> holds ? new MayorBook.Festivity("carry", List.of(somebody(pair.get(1), "to"), somebody(pair.get(0), "from")))
                        : new MayorBook.Festivity("lost", List.of(somebody(pair.get(0), "from"), somebody(pair.get(1), "to"))))
                .orElseGet(() -> {
                    List<MayorBook.Somebody> givers = givers(festival, colony).stream().map(one -> HolidayPeople.somebody(one.citizen(),
                            "hearthvalley.holiday.flowers.giver." + one.kind())).toList();
                    return new MayorBook.Festivity(givers.isEmpty() ? "nobody" : "choose", givers);
                });
    }

    @Override
    public String chat(MayorBook.Festivity today) {
        return HolidayActivity.counted(today, "choose");
    }

    private static MayorBook.Somebody somebody(ICitizenData citizen, String part) {
        return HolidayPeople.somebody(citizen, "hearthvalley.holiday.flowers.carry." + part);
    }

    private Stream<ICitizenData> people(IColony colony) {
        return colony.getCitizenManager().getCitizens().stream().filter(here);
    }
}
