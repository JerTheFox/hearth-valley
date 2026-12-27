package me.bytefox.hearthvalley.advancements;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import me.bytefox.hearthvalley.api.FeedEntry;
import me.bytefox.hearthvalley.book.Handover;
import me.bytefox.hearthvalley.calendar.Birthdays;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.calendar.HolidayDeeds;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.feed.Feed;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.gifts.GiftService;
import me.bytefox.hearthvalley.letters.Letters;
import net.minecraft.server.level.ServerPlayer;

/**
 * What a player did before the advancements came, or while out of the game, as far as the world's saved data still tells:
 * whom they comforted, a guard who stood up for them and a loved gift of more than a week ago are written nowhere.
 */
public final class PastDeeds {
    private final Handover handover;
    private final FriendshipService friendship;
    private final GiftService gifts;
    private final Letters letters;
    private final Birthdays birthdays;
    private final HolidayDeeds holidays;
    private final Feed feed;

    public PastDeeds(Handover handover, FriendshipService friendship, GiftService gifts, Letters letters, Birthdays birthdays,
                     HolidayDeeds holidays, Feed feed) {
        this.handover = handover;
        this.friendship = friendship;
        this.gifts = gifts;
        this.letters = letters;
        this.birthdays = birthdays;
        this.holidays = holidays;
        this.feed = feed;
    }

    public Set<Achievement.Step> of(ServerPlayer player) {
        UUID id = player.getUUID();
        // Holidays and the feed keep names alone.
        String name = player.getGameProfile().getName();
        List<ColonyKey> colonies = Colonies.all().stream().map(ColonyKey::of).toList();
        Set<Achievement.Step> done = new HashSet<>();
        add(done, handover.handed(id), Achievement.ROOT);
        add(done, friendship.everTalked(id), Achievement.FIRST_TALK);
        add(done, friendship.everReached(id, Achievements.FRIEND), Achievement.FIRST_FRIEND);
        add(done, friendship.everReached(id, Achievements.BEST), Achievement.BEST_FRIEND);
        add(done, letters.of(id).stream().anyMatch(letter -> !letter.author().isEmpty()), Achievement.FRIEND_LETTER);
        add(done, colonies.stream().flatMap(colony -> feed.recent(colony, Feed.KEEP_DAYS).stream()).anyMatch(entry -> helped(entry, name)),
                Achievement.CARE);
        add(done, gifts.everLearned(id), Achievement.LEARN_TASTE);
        add(done, gifts.latelyLoved(id), Achievement.LOVED_GIFT);
        add(done, birthdays.everGreeted(id), Achievement.BIRTHDAY);
        for (ColonyKey colony : colonies) {
            add(done, holidays.broughtBouquet(colony, name), Achievement.BOUQUET);
            holidays.seasons(colony, id, name).forEach(season -> done.add(Achievement.ALL_SEASONS.step(CalendarDate.SEASONS[season])));
        }
        return done;
    }

    /** The feed's line of a friend's help: the colonist, then the player. */
    private static boolean helped(FeedEntry entry, String name) {
        return entry.kind().equals("care") && entry.names().size() > 1 && entry.names().getLast().equals(name);
    }

    private static void add(Set<Achievement.Step> done, boolean did, Achievement achievement) {
        if (did) {
            done.add(achievement.step());
        }
    }
}
