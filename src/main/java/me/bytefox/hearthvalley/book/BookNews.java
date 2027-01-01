package me.bytefox.hearthvalley.book;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.afterlife.Afterlife;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.ColonyDeleted;
import me.bytefox.hearthvalley.api.event.FriendshipLevelReached;
import me.bytefox.hearthvalley.api.event.TasteLearned;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;

/**
 * What is new in a player's book since they last looked: tastes just learned and a friendship grown a level, each with a
 * star. Opening the colonist's page makes it old, and so do {@link #DAYS} days the player plays. Also how far they have
 * read the chronicle, whose star waits for them however long it takes. Server thread only.
 */
public final class BookNews {
    /** The mark of a friendship grown a level, among the tastes' item ids. */
    public static final String LEVEL = "#level";
    /** So many days on, what wasn't looked at isn't new any more. */
    static final int DAYS = 3;

    private BookNewsData data = new BookNewsData();

    public BookNews(ModEvents events, Afterlife afterlife) {
        events.on(TasteLearned.class, learned -> data.add(key(learned.citizen(), learned.player()), learned.item()));
        events.on(FriendshipLevelReached.class, reached -> data.add(key(reached.citizen(), reached.player()), LEVEL));
        events.on(CitizenCameBack.class, back -> data.move(back.before(), back.after()));
        events.on(ColonyDeleted.class, deleted -> data.forget(deleted.colony()));
        afterlife.onForget(gone -> data.removeIf(gone));
        afterlife.onPark((from, to) -> data.move(from, to));
    }

    public void attach(BookNewsData data) {
        this.data = data;
    }

    /** Tastes of the colonist the player hasn't looked at yet, item ids. */
    public Set<String> newTastes(ICitizenData citizen, UUID player) {
        Set<String> tastes = new HashSet<>(data.unseen(key(citizen, player)));
        tastes.remove(LEVEL);
        return tastes;
    }

    /** Whether the friendship grew a level since the player last looked. */
    public boolean newLevel(ICitizenData citizen, UUID player) {
        return data.unseen(key(citizen, player)).contains(LEVEL);
    }

    /** The player looked at it: an item id, or {@link #LEVEL}. */
    public void seen(ICitizenData citizen, UUID player, String what) {
        data.remove(key(citizen, player), what);
    }

    /** Seasons are this long: for what was saved as seasons, before days were. */
    public void seasonDays(int days) {
        data.seasonDays(days);
    }

    /** The last day of the last season whose end the player has read of in the colony's chronicle; -1 for none. */
    int read(ColonyKey colony, UUID player) {
        return data.read(Citizens.key(colony.toString(), player));
    }

    void read(ColonyKey colony, UUID player, int day) {
        data.read(Citizens.key(colony.toString(), player), day);
    }

    /** A new game day: what is new to those who played the day that ended is a day older; for the others it waits. */
    public void newDay(Predicate<UUID> played) {
        data.age(key -> played.test(UUID.fromString(Citizens.playerOf(key))), DAYS);
    }

    private static String key(ICitizenData citizen, UUID player) {
        return Citizens.key(citizen, player);
    }
}
