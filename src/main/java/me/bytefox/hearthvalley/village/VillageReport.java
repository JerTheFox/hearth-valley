package me.bytefox.hearthvalley.village;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.LongSupplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.api.FeedEntry;
import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.bonds.Drift;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.feed.Feed;
import me.bytefox.hearthvalley.feed.FeedKinds;
import me.bytefox.hearthvalley.feed.Importance;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.bonus.ColonyLife;
import me.bytefox.hearthvalley.mood.ColonyMood;
import me.bytefox.hearthvalley.mood.ColonyMoods;

/**
 * The village pages of the mayor's book for one colony: the summary with the day's trend, who needs the mayor, the news
 * of yesterday and today, and who is lonely, at odds or friends. Server thread only.
 */
public final class VillageReport {
    /** Today's news besides the deaths sent to the book, at most: more than its page holds, the rest are counted on it. */
    public static final int TODAY = 24;
    /** Deaths of one day sent to the book, at most, over the other news: neither push the others out. */
    public static final int DEATHS = 24;
    /** Yesterday's news besides the deaths, the most important first, at most. */
    public static final int YESTERDAY = 6;
    /** People or pairs in a list sent to the book, at most: more than its pages hold, the rest are counted. */
    public static final int LIST = 48;
    private final Cohesion cohesion;
    private final Loneliness loneliness;
    private final ColonistBonds bonds;
    private final Feed feed;
    private final FriendshipService friendship;
    private final ColonyMoods moods;
    private final ColonyLife life;
    private final LongSupplier today;
    /** The colony's calendar date by colony id, once its calendar has begun. */
    private final java.util.function.Function<ColonyKey, java.util.Optional<me.bytefox.hearthvalley.calendar.CalendarDate>> dates;
    /** Who in the colony needs the player; nobody until the mod sets it. */
    private BiFunction<IColony, UUID, List<MayorBook.Needed>> needed = (colony, player) -> List.of();
    private VillageData data = new VillageData();

    public VillageReport(Cohesion cohesion, Loneliness loneliness, ColonistBonds bonds, Feed feed, FriendshipService friendship,
                         ColonyMoods moods, ColonyLife life, LongSupplier today,
                         java.util.function.Function<ColonyKey, java.util.Optional<me.bytefox.hearthvalley.calendar.CalendarDate>> dates) {
        this.cohesion = cohesion;
        this.loneliness = loneliness;
        this.bonds = bonds;
        this.feed = feed;
        this.friendship = friendship;
        this.moods = moods;
        this.life = life;
        this.today = today;
        this.dates = dates;
    }

    public void needed(BiFunction<IColony, UUID, List<MayorBook.Needed>> needed) {
        this.needed = needed;
    }

    public void attach(VillageData data) {
        this.data = data;
    }

    /** A new day: each colony's cohesion now is what tomorrow's trend is measured against. */
    public void newDay() {
        Colonies.all().forEach(colony -> data.put(ColonyKey.of(colony), cohesion.score(colony).value()));
    }

    private record Pair(ICitizenData first, ICitizenData second, int rapport) {
        List<Integer> ids() {
            return List.of(first.getId(), second.getId());
        }
    }

    /** The first {@link #DEATHS} deaths and the first {@code others} of the rest, in the order they are in. */
    private static List<FeedEntry> told(List<FeedEntry> news, int others) {
        List<FeedEntry> told = new ArrayList<>();
        int deaths = 0;
        for (FeedEntry entry : news) {
            boolean death = entry.kind().equals("death");
            if (death ? deaths < DEATHS : told.size() - deaths < others) {
                told.add(entry);
                deaths += death ? 1 : 0;
            }
        }
        return told;
    }

    public MayorBook.Village report(IColony colony, UUID player) {
        Cohesion.Score score = cohesion.score(colony);
        Integer before = data.yesterday(ColonyKey.of(colony));
        int trend = before == null ? 0 : Integer.signum(score.value() - before);
        List<ICitizenData> grownUps = colony.getCitizenManager().getCitizens().stream().filter(citizen -> !citizen.isChild()).toList();
        List<Pair> pairs = new ArrayList<>();
        // Only the pairs with a history, as cohesion counts them.
        java.util.Map<Integer, ICitizenData> grown = new java.util.HashMap<>();
        grownUps.forEach(citizen -> grown.put(citizen.getId(), citizen));
        for (ICitizenData citizen : grownUps) {
            for (var relation : bonds.relationsOf(citizen).entrySet()) {
                ICitizenData other = grown.get(relation.getKey());
                if (other != null && relation.getKey() > citizen.getId()) {
                    pairs.add(new Pair(citizen, other, relation.getValue()));
                }
            }
        }
        List<Pair> quarrels = pairs.stream().filter(pair -> pair.rapport() <= -Drift.FRIENDS).sorted(Comparator.comparingInt(Pair::rapport)).toList();
        List<Pair> friends = pairs.stream().filter(pair -> pair.rapport() >= Drift.FRIENDS)
                .sorted(Comparator.comparingInt(Pair::rapport).reversed()).toList();
        // The longest without a mayor's visit first; someone nobody ever talked to, longest of all.
        List<ICitizenData> lonely = loneliness.lonely(colony).stream().sorted(Comparator.comparingLong(friendship::lastContact)).toList();

        long now = today.getAsLong();
        List<FeedEntry> recent = feed.recent(ColonyKey.of(colony), 2).stream().filter(FeedKinds::tellable).toList();
        Comparator<FeedEntry> weightiest = Comparator.comparingInt((FeedEntry entry) -> Importance.of(entry.kind())).reversed();
        List<FeedEntry> yesterday = recent.stream().filter(entry -> entry.day() == now - 1).sorted(weightiest).toList();
        // Today: the important news pinned on top, the rest as it came.
        List<FeedEntry> todays = recent.stream().filter(entry -> entry.day() == now).toList();
        List<FeedEntry> today = new ArrayList<>(todays.stream().filter(entry -> Importance.important(entry.kind())).sorted(weightiest).toList());
        today.addAll(todays.stream().filter(entry -> !Importance.important(entry.kind())).toList());
        List<FeedEntry> yesterdayTold = told(yesterday, YESTERDAY);
        List<FeedEntry> todayTold = told(today, TODAY);

        double happiness;
        try {
            happiness = colony.getOverallHappiness();
        } catch (RuntimeException | LinkageError e) {
            happiness = -1;
        }
        ColonyMood.Leading mood = moods.leading(colony);
        return new MayorBook.Village(colony.getName(), colony.getID(), score.value(), score.band(), trend, happiness, mood.mood().id(), mood.occasion(),
                score.grownUps(),
                score.friends(), score.quarrels(), score.lonely(), needed.apply(colony, player), yesterdayTold, yesterday.size() - yesterdayTold.size(),
                todayTold, today.size() - todayTold.size(),
                lonely.stream().limit(LIST).map(ICitizenData::getId).toList(),
                quarrels.stream().limit(LIST).map(Pair::ids).toList(),
                friends.stream().limit(LIST).map(Pair::ids).toList(), life.effect(colony, score), life.steps(colony),
                dates.apply(ColonyKey.of(colony)).map(date -> new MayorBook.Date(date.season(), date.dayOfSeason(), date.year())).orElse(null));
    }
}
