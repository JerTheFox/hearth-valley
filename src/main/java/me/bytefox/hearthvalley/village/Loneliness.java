package me.bytefox.hearthvalley.village;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.LongSupplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.afterlife.Afterlife;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.feed.Feed;
import me.bytefox.hearthvalley.friendship.FriendshipService;

/**
 * Who is lonely: a grown-up without a single neighbour they like and whom no mayor has talked to for a few days, but
 * never on their birthday. A
 * newcomer has that week to settle in first, those already there when the mod came two. Becoming lonely is news for the feed, at most once a week each.
 * Server thread only.
 */
public final class Loneliness {
    /**
     * Game days without a mayor's talk, praise or gift after which a colonist without friends is lonely: a week, so a
     * mayor who sees everyone once a week keeps them all company (decision of 04.11.2026; it was three days).
     */
    public static final int DAYS = 7;
    /**
     * Game days those already in the colony when the mod first looked at it have before they can be lonely: a big
     * colony can't all be visited in a newcomer's week.
     */
    public static final int SETTLING_IN = 14;
    /** Rapport with a neighbour that keeps loneliness away: someone they like. */
    static final int LIKES = 10;
    /** Game days before the same colonist's loneliness is news again: longer than a mayor's week. */
    static final int NEWS_EVERY = 14;
    /** Lonely colonists a colony hears of in a day: a big one the mod has just come to would hear of dozens at once. */
    public static final int NEWS_A_DAY = 3;

    private final FriendshipService friendship;
    private final ColonistBonds bonds;
    private final Feed feed;
    private final LongSupplier today;
    /** Whose birthday it is today: nobody is lonely on theirs; none until the mod sets it. */
    private java.util.function.Predicate<ICitizenData> birthday = citizen -> false;
    private VillageData data = new VillageData();
    /** Who was lonely at the last daily look, by {@code colony:citizen}; null before the first one after a start. */
    private Set<String> lonelyBefore;

    public Loneliness(FriendshipService friendship, ColonistBonds bonds, Feed feed, LongSupplier today,
                      ModEvents events, Afterlife afterlife) {
        this.friendship = friendship;
        this.bonds = bonds;
        this.feed = feed;
        this.today = today;
        events.on(CitizenCameBack.class, back -> data.move(back.before(), back.after()));
        afterlife.onForget(gone -> data.removeIf(gone));
        afterlife.onPark((from, to) -> data.move(from, to));
    }

    public void birthdays(java.util.function.Predicate<ICitizenData> today) {
        this.birthday = today;
    }

    /** A deleted colony's days in the village data go. */
    public void forget(ColonyKey colony) {
        data.forget(colony);
    }

    public void attach(VillageData data) {
        this.data = data;
    }

    /** The server stopped: in the next world whoever is lonely already isn't news. */
    public void clear() {
        lonelyBefore = null;
    }

    /** The colonist has been in the colony past a newcomer's first days. */
    public boolean settled(ICitizenData citizen) {
        long since = since(citizen);
        long colonyFirst = data.colonyFirstSeen(ColonyKey.of(citizen.getColony()), since);
        return today.getAsLong() - since >= (since == colonyFirst ? SETTLING_IN : DAYS);
    }

    /** Whether the colonist came after the mod first looked at the colony: before that nobody's coming is known. */
    public boolean cameLater(ICitizenData citizen) {
        long since = since(citizen);
        return since > data.colonyFirstSeen(ColonyKey.of(citizen.getColony()), since);
    }

    /** Game days since the colonist was first seen in the colony. */
    public long daysHere(ICitizenData citizen) {
        return today.getAsLong() - since(citizen);
    }

    /** The day the colonist was first seen in the colony. */
    public long since(ICitizenData citizen) {
        return data.firstSeen(Citizens.key(citizen), today.getAsLong());
    }

    public boolean isLonely(ICitizenData citizen) {
        return !birthday.test(citizen) && lonelyAsEver(citizen);
    }

    /** Lonely, a birthday aside: the village remembers them for a day, and the day after they are as alone as before. */
    private boolean lonelyAsEver(ICitizenData citizen) {
        if (citizen.isChild() || !settled(citizen)) {
            return false;
        }
        long today = this.today.getAsLong();
        long contact = friendship.lastContact(citizen);
        if (contact >= 0 && today - contact <= DAYS) {
            return false;
        }
        return bonds.relationsOf(citizen).values().stream().noneMatch(rapport -> rapport >= LIKES);
    }

    public List<ICitizenData> lonely(IColony colony) {
        return colony.getCitizenManager().getCitizens().stream().filter(this::isLonely).toList();
    }

    /** A new game day: who became lonely since yesterday goes into the feed (not right after a start, as it isn't new). */
    public void newDay() {
        Set<String> now = new HashSet<>();
        for (IColony colony : Colonies.all()) {
            List<ICitizenData> news = new java.util.ArrayList<>();
            for (ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
                if (!lonelyAsEver(citizen)) {
                    continue;
                }
                String key = Citizens.key(citizen);
                now.add(key);
                if (birthday.test(citizen)) {
                    continue;
                }
                Long told = data.lonelyNews(key);
                long day = today.getAsLong();
                if (lonelyBefore != null && !lonelyBefore.contains(key) && (told == null || day - told >= NEWS_EVERY)) {
                    news.add(citizen);
                }
            }
            // Those alone the longest; the others aren't news later either, or a big colony would hear of them for weeks.
            news.sort(java.util.Comparator.comparingLong(citizen -> Math.max(friendship.lastContact(citizen), since(citizen))));
            news.stream().limit(NEWS_A_DAY).forEach(citizen -> {
                feed.add(ColonyKey.of(colony), "lonely", List.of(citizen), List.of());
                data.lonelyNews(Citizens.key(citizen), today.getAsLong());
            });
        }
        lonelyBefore = now;
    }
}
