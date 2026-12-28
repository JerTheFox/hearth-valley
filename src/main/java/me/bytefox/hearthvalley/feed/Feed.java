package me.bytefox.hearthvalley.feed;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Predicate;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.api.FeedEntry;
import me.bytefox.hearthvalley.api.event.FeedEntryAdded;
import me.bytefox.hearthvalley.api.event.FriendshipLevelReached;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;

/**
 * Each colony's feed: what happened to its people, from friendships and quarrels, loneliness and milestones with the
 * mayor to what MineColonies tells ({@link ColonyNews}). Read by "any news?", the village tab's "today", later the
 * chronicle. Kept for two weeks of game days. Server thread only.
 */
public final class Feed {
    /** Game days an entry is kept. */
    public static final int KEEP_DAYS = 14;

    /** Ends the kind of an entry about several colonists or buildings. */
    static final String MANY = ".many";

    /** The kind of an entry as if it were about one. */
    public static String one(String kind) {
        return kind.endsWith(MANY) ? kind.substring(0, kind.length() - MANY.length()) : kind;
    }

    /**
     * How many an entry is about.
     *
     * @throws IllegalArgumentException for one that should say and doesn't, or with a number there can't be
     */
    static int number(FeedEntry entry) {
        if (!entry.kind().endsWith(MANY)) {
            return 1;
        }
        int number = entry.names().isEmpty() ? 0 : Integer.parseInt(entry.names().getLast());
        if (number < 1 || number == Integer.MAX_VALUE) {
            throw new IllegalArgumentException(entry.kind() + " of " + entry.names());
        }
        return number;
    }

    private final LongSupplier today;
    private final ModEvents events;
    private FeedData data = new FeedData();

    public Feed(LongSupplier today, ModEvents events) {
        this.today = today;
        this.events = events;
        events.on(FriendshipLevelReached.class, this::milestone);
        events.on(me.bytefox.hearthvalley.api.event.ColonyDeleted.class, deleted -> data.forget(deleted.colony()));
    }

    public void attach(FeedData data) {
        this.data = data;
    }

    /** Something happened to these colonists; {@code others} are names that come after theirs (a player, the dead). */
    public void add(ColonyKey colony, String kind, List<ICitizenData> who, List<String> others) {
        List<String> names = new ArrayList<>(who.stream().map(ICitizenData::getName).toList());
        names.addAll(others);
        FeedEntry entry = new FeedEntry(kind, today.getAsLong(), colony, who.stream().map(ICitizenData::getId).toList(), names);
        data.add(colony, entry);
        events.post(new FeedEntryAdded(entry));
    }

    /**
     * One more of what a day may bring many of. The first makes an entry with the {@code name}; with the next it becomes
     * {@code <kind>.many}, its only name how many there are.
     */
    void count(ColonyKey colony, String kind, List<ICitizenData> who, String name) {
        long day = today.getAsLong();
        FeedEntry same = data.entries(colony).stream().filter(entry -> entry.day() == day && one(entry.kind()).equals(kind)).findFirst().orElse(null);
        if (same == null) {
            FeedEntry entry = new FeedEntry(kind, day, colony, who.stream().map(ICitizenData::getId).toList(), List.of(name));
            data.add(colony, entry);
            events.post(new FeedEntryAdded(entry));
            return;
        }
        int before = number(same);
        List<Integer> citizens = new ArrayList<>(same.citizens());
        who.forEach(citizen -> citizens.add(citizen.getId()));
        data.replace(colony, same, new FeedEntry(kind + MANY, day, colony, citizens, List.of(String.valueOf(before + 1))));
    }

    /**
     * What has no names and may happen again the same day: the last time takes the place of those before, and from the
     * second on the entry is {@code <kind>.many}, its only name how many there were.
     */
    void again(ColonyKey colony, String kind) {
        long day = today.getAsLong();
        Predicate<FeedEntry> same = entry -> entry.day() == day && one(entry.kind()).equals(kind);
        int before = data.entries(colony).stream().filter(same).mapToInt(Feed::number).sum();
        data.removeIf(entry -> entry.colony().equals(colony) && same.test(entry));
        add(colony, before == 0 ? kind : kind + MANY, List.of(), before == 0 ? List.of() : List.of(String.valueOf(before + 1)));
    }

    /** Whether today's news has the beginning of something and not yet its end. */
    boolean goesOn(ColonyKey colony, String kind, String end) {
        long day = today.getAsLong();
        return data.entries(colony).stream().filter(entry -> entry.day() == day).map(entry -> one(entry.kind()))
                .filter(one -> one.equals(kind) || one.equals(end)).reduce((before, last) -> last).filter(kind::equals).isPresent();
    }

    /** What has no names and is told once a day: the last time it happened takes the place of those before. */
    void renew(ColonyKey colony, String kind) {
        long day = today.getAsLong();
        data.removeIf(entry -> entry.colony().equals(colony) && entry.day() == day && entry.kind().equals(kind));
        add(colony, kind, List.of(), List.of());
    }

    /**
     * A colonist and a mayor reached a level of friendship. A mayor who looks after everyone reaches a level with many
     * on one day: those make one entry, {@code milestone.<level>.many} with the first colonist's name, the mayor's and
     * how many, instead of a page of the same line.
     */
    private void milestone(FriendshipLevelReached reached) {
        ColonyKey colony = ColonyKey.of(reached.citizen().getColony());
        String kind = "milestone." + reached.level();
        String mayor = playerName(reached.citizen(), reached.player());
        long day = today.getAsLong();
        FeedEntry same = data.entries(colony).stream()
                .filter(entry -> entry.day() == day && entry.kind().startsWith(kind)
                        && entry.names().size() > 1 && entry.names().get(1).equals(mayor))
                .findFirst().orElse(null);
        if (same == null) {
            add(colony, kind, List.of(reached.citizen()), List.of(mayor));
            return;
        }
        List<Integer> citizens = new ArrayList<>(same.citizens());
        citizens.add(reached.citizen().getId());
        data.replace(colony, same, new FeedEntry(kind + MANY, day, colony, citizens,
                List.of(same.names().get(0), mayor, String.valueOf(citizens.size()))));
    }

    /** The colony's entries of the last {@code days} days (1: today), newest first. */
    public List<FeedEntry> recent(ColonyKey colony, int days) {
        long from = today.getAsLong() - days + 1;
        return data.entries(colony).stream().filter(entry -> entry.day() >= from)
                .sorted(Comparator.comparingLong(FeedEntry::day).reversed()).toList();
    }

    /** The same, and of one day the last to happen first. */
    public List<FeedEntry> latest(ColonyKey colony, int days) {
        return recent(colony, days).reversed().stream().sorted(Comparator.comparingLong(FeedEntry::day).reversed()).toList();
    }

    /** A new day: entries older than two weeks go. */
    public void newDay() {
        long oldest = today.getAsLong() - KEEP_DAYS;
        data.removeIf(entry -> entry.day() < oldest);
    }

    private static String playerName(ICitizenData citizen, UUID player) {
        var level = citizen.getColony().getWorld();
        var online = level == null || level.getServer() == null ? null : level.getServer().getPlayerList().getPlayer(player);
        return online != null ? online.getGameProfile().getName() : player.toString();
    }
}
