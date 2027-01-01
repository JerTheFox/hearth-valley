package me.bytefox.hearthvalley.book;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.ToIntBiFunction;
import java.util.function.ToIntFunction;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.api.FeedEntry;
import me.bytefox.hearthvalley.bonus.ColonyLife;
import me.bytefox.hearthvalley.bonus.Effect;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.gifts.GiftService;
import me.bytefox.hearthvalley.gifts.GiftSet;
import me.bytefox.hearthvalley.gifts.Taste;
import me.bytefox.hearthvalley.mood.ColonyWatch;
import me.bytefox.hearthvalley.needs.Need;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * What the mayor's book holds for a player: the colonists of the colonies they belong to, closest friends first, and
 * what they have learned of each one's tastes as they are now, with how much is still to learn. The data stays with
 * the player; the book is only a window, so a lost book is crafted again with nothing lost. Server thread only.
 */
public final class MayorBook {
    /**
     * A colonist on the friends' pages: their colony, name, job and friendship in half hearts (0-10); game days since
     * the player last talked to them (-1 never); what needs the mayor first ({@code grief}, {@code lonely}, {@code odds},
     * "" nothing); whether the friendship grew a level since the player last looked; whether it is their birthday
     * today and the player knows it; whether they are ill, or a child; and where they are, null when they aren't in the world now.
     */
    public record Friend(String colony, int colonyId, int citizenId, String name, String jobKey, int halfHearts, int days,
                         String status, boolean newLevel, boolean birthday, boolean sick, boolean child, Place place) {
    }

    /**
     * Where someone is, seen from the player when the book was opened: the building's lang key ("" under the open sky),
     * how many blocks away (-1 in another dimension) and which way, clockwise from 0 for north to 7 for northwest.
     */
    public record Place(String building, int away, int direction) {
    }

    /**
     * A colonist's page of the album: their set of tastes, by taste in {@code Taste} order, each item's id where the
     * player knows it and "" where they don't yet; this week's gifts so far, and in how many days one counts again (0
     * now); what the player can praise them for ("" nothing) and in how many days praise counts again; friends and
     * quarrels among the colonists by citizen id; the tastes the player hasn't looked at since learning them; their
     * birthday if the player knows it (year 0), else null; the id of their character, "" until the player has had to do
     * with them; and their number in the chronicle, by which their past is asked for, 0 if it doesn't have them yet.
     */
    public record Known(int colonyId, int citizenId, String name, List<List<String>> tastes, int giftsThisWeek, int giftIn,
                        String praise, int praiseIn, List<Integer> friends, List<Integer> odds, List<String> newTastes, Date birthday, String character, int past) {
        /** How much of their set the player knows. */
        public int known() {
            return (int) tastes.stream().flatMap(List::stream).filter(id -> !id.isEmpty()).count();
        }

        public int size() {
            return tastes.stream().mapToInt(List::size).sum();
        }
    }

    /**
     * Someone who needs the mayor: what it is ({@code NeedKind.key()}), the one it is about or the two of a quarrel, by
     * citizen id, how many days it has waited (0 not counted), and who says so in which line: the lang key after {@code
     * hearthvalley.line.}, its arguments the names of those it is about; -1 and "" when nobody does. The hidden ones are
     * those the player put aside: the page only counts them, until the player has them back.
     */
    public record Needed(String kind, List<Integer> who, int days, int speaker, String line, boolean hidden) {
        /** What the book says back to put it aside. */
        public String id() {
            return Need.id(kind, who);
        }
    }

    /**
     * A colony on the village page: its cohesion (0-100), its band and which way it went since the day began (-1, 0,
     * 1); MineColonies' happiness (0-10, -1 unknown); the colony's mood and the occasion
     * of the mood table it comes from ("" when calm); how many grown-ups, pairs of friends, quarrels and lonely; who
     * needs the mayor, most pressing first; yesterday's news, most important first, and today's, the important on top,
     * each with how many more there were than fit; the lonely, longest first, pairs at odds, worst first, and pairs of friends, closest first, by citizen id (cut
     * short at {@code VillageReport.LIST}); what colony life does to its work now and at each step.
     */
    public record Village(String colony, int colonyId, int cohesion, String band, int trend, double happiness, String mood, String why, int grownUps,
                          int friendPairs, int quarrelCount, int lonelyCount, List<Needed> needed,
                          List<FeedEntry> yesterday, int yesterdayMore, List<FeedEntry> today, int todayMore, List<Integer> lonely, List<List<Integer>> quarrels,
                          List<List<Integer>> friends, Effect effect, ColonyLife.Steps steps, Date date) {
    }

    /** The colony's calendar date: season 0 spring … 3 winter, day of the season from 1, year from 1. */
    public record Date(int season, int day, int year) {
    }

    /** The whole book, as the server sends it. */
    public record Contents(List<Friend> friends, List<Known> album, int albumPercent, List<Village> villages, List<Calendar> calendars,
                           List<Letter> letters, Board requests, Chronicle chronicle) {
    }

    /**
     * Whose chronicle the book has, 0 for no colony: its pages come one at a time, see {@link ChroniclePages}. {@code unread}
     * is the last season whose end the player hasn't read of, counted from the first spring; -1 for none.
     */
    public record Chronicle(int colonyId, int unread) {
        public static final Chronicle NONE = new Chronicle(0, -1);
    }

    /** What a request is to the reader: free to take, theirs, theirs and done, failed or closed today, or taken by another player. */
    public enum Standing {
        FREE, MINE, DONE, FAILED, CLOSED, OTHERS
    }

    /** One of those a request is about; {@code tomorrow}: they won't talk of it again today. */
    public record Side(int citizenId, String name, boolean done, boolean tomorrow) {
    }

    /**
     * A colonist's request: its kind's id, who asks; how many days are left after today, or {@link #NO_TERM}; what or whom it is about, how many,
     * its picture if it is a thing, and how many of them the reader has with them or has killed; the pay and whose trade the thing is
     * of (null for no thing); who took it, if another player; the people it is about; mistakes made and allowed; and
     * why it was closed ({@code Ending}).
     */
    public record Asked(int colonyId, Standing standing, String kind, int author, String name, int due, Component what, int count, ItemStack icon,
                        int have, List<ItemStack> money, Component whose, String taker, List<Side> people, int mistakes, int allowed, String ending) {
        /** Done already: it waits for its reward as long as it takes. */
        public static final int NO_TERM = -1;
    }

    /**
     * The requests, in the order they were asked, and the rules the page and the help name: how many a player can have
     * taken, how many days one waits to be taken, and for how many a colonist who was let down asks nothing.
     */
    public record Board(int most, int freeDays, int waryDays, List<Asked> all) {
        public static final Board NONE = new Board(0, 0, 0, List.of());
    }

    /**
     * A colony's calendar: today's date (null before the calendar begins), whether a calendar day began today, its holiday
     * ("" for none), the days in a season; the year's holidays and the birthdays the player knows, by day of the year;
     * this year so far and the last one whole ({@link Year}); the departed by name, oldest first; what the player can do
     * on today's holiday (null for nothing); what past holidays are remembered for, oldest first;
     * who has a title from a holiday now.
     */
    public record Calendar(String colony, int colonyId, Date date, boolean today, String holiday, int seasonDays, List<Day> holidays,
                           List<Birthday> birthdays, Year year, Year last, List<String> departed, Festivity festivity, List<Past> past, List<Title> titles) {
    }

    /**
     * A title a holiday gave a colonist until it comes round again, named {@code hearthvalley.holiday.<holiday>.title};
     * {@code percent} is how much faster they learn their job for it, 0 for no faster.
     */
    public record Title(int citizenId, String holiday, int percent) {
    }

    /**
     * What the player can do on today's holiday: {@code hearthvalley.holiday.<holiday>.<state>} says it, with the names of
     * these colonists in it.
     */
    public record Festivity(String state, List<Somebody> people) {
    }

    /** A colonist on a holiday's page; {@code note} is what they are there for, "" for nothing more to say. */
    public record Somebody(int citizenId, String name, String note) {
    }

    /** What a holiday of a past year is remembered for: {@code hearthvalley.feed.holiday.<event>} with the names in it. */
    public record Past(int year, String holiday, String event, List<String> names) {
    }

    /** A holiday by its id, on a day of the year (from 0). */
    public record Day(int day, String what) {
    }

    /** A colonist's birthday, on a day of the year (from 0). */
    public record Birthday(int day, int citizenId) {
    }

    /**
     * What a calendar year brought a colony: colonists who came to live there, children born, the dead, birthdays and
     * holidays kept; and the birthdays the player wished well.
     */
    public record Year(int arrived, int born, int died, int birthdays, int holidays, int wished) {
    }

    /**
     * A letter in the player's book: its author ("" for none), the lang key of its text, the holiday it speaks of ("" for
     * none), what came with it as SNBT, enchantments and all ("" for nothing), whether it was read and the present taken,
     * the calendar day it was written on, and the colony it came from.
     */
    public record Letter(int id, String author, String key, String holiday, String present, boolean read, boolean taken, Date date,
                         int colony) {
    }

    private final FriendshipService friendship;
    private final GiftService gifts;
    private final BiFunction<IColony, UUID, Village> village;
    private final BookNews news;
    private final BookPeople people;
    private final java.util.function.LongSupplier today;
    /** The calendar pages, known birthdays and letters; none until the mod sets them. */
    private BiFunction<IColony, UUID, Calendar> calendars = (colony, player) -> null;
    private BiFunction<ICitizenData, UUID, Date> birthdays = (citizen, player) -> null;
    private java.util.function.BiPredicate<ICitizenData, UUID> birthdayToday = (citizen, player) -> false;
    /** What the player can praise a colonist for, "" for nothing; none until the mod sets it. */
    private BiFunction<ICitizenData, UUID, String> praise = (citizen, player) -> "";
    private BiFunction<UUID, Set<ColonyKey>, List<Letter>> letters = (player, colonies) -> List.of();
    private Function<ICitizenData, String> characters = citizen -> "";
    private BiFunction<List<IColony>, ServerPlayer, Board> requests = (colonies, player) -> Board.NONE;
    private ToIntBiFunction<IColony, UUID> unread = (colony, player) -> -1;
    private Function<IColony, ToIntFunction<ICitizenData>> numbers = colony -> citizen -> 0;

    public MayorBook(FriendshipService friendship, GiftService gifts) {
        this(friendship, gifts, (colony, player) -> null);
    }

    public MayorBook(FriendshipService friendship, GiftService gifts, BiFunction<IColony, UUID, Village> village) {
        this(friendship, gifts, village, null, BookPeople.none(), () -> 0);
    }

    /**
     * @param village the village pages of a colony for a player; null leaves them out
     * @param news    what the player hasn't looked at yet; null for nothing new
     */
    public MayorBook(FriendshipService friendship, GiftService gifts, BiFunction<IColony, UUID, Village> village, BookNews news,
                     BookPeople people, java.util.function.LongSupplier today) {
        this.friendship = friendship;
        this.gifts = gifts;
        this.village = village;
        this.news = news;
        this.people = people;
        this.today = today;
    }

    /**
     * @param calendars a colony's calendar page for a player; null leaves it out
     * @param birthdays a colonist's birthday if the player knows it, else null
     * @param today     whether it is the colonist's birthday today and the player knows it
     * @param letters   the player's letters from these colonies (by id), newest first
     */
    public void calendar(BiFunction<IColony, UUID, Calendar> calendars, BiFunction<ICitizenData, UUID, Date> birthdays,
                         java.util.function.BiPredicate<ICitizenData, UUID> today, BiFunction<UUID, Set<ColonyKey>, List<Letter>> letters) {
        this.calendars = calendars;
        this.birthdays = birthdays;
        this.birthdayToday = today;
        this.letters = letters;
    }

    public void praise(BiFunction<ICitizenData, UUID, String> occasion) {
        this.praise = occasion;
    }

    /** @param characters the id of a colonist's character */
    public void characters(Function<ICitizenData, String> characters) {
        this.characters = characters;
    }

    public void requests(BiFunction<List<IColony>, ServerPlayer, Board> requests) {
        this.requests = requests;
    }

    /** @param unread the season of a colony's chronicle whose end a player hasn't read of, see {@link Chronicle} */
    public void chronicle(ToIntBiFunction<IColony, UUID> unread) {
        this.unread = unread;
    }

    /** @param numbers for a colony, the numbers its colonists have in its chronicle, 0 for none */
    public void numbers(Function<IColony, ToIntFunction<ICitizenData>> numbers) {
        this.numbers = numbers;
    }

    /** The book over every colony the player has a place in (the stand's and debug's view). */
    public Contents contents(ServerPlayer player) {
        return contents(player, Colonies.all());
    }

    /** The book of one colony, the one it belongs to. */
    public Contents contents(ServerPlayer player, IColony colony) {
        return contents(player, List.of(colony));
    }

    private Contents contents(ServerPlayer player, List<IColony> colonies) {
        UUID id = player.getUUID();
        Set<ColonyKey> shown = new java.util.HashSet<>();
        List<IColony> theirs = new ArrayList<>();
        List<Friend> friends = new ArrayList<>();
        List<Known> album = new ArrayList<>();
        List<Village> villages = new ArrayList<>();
        List<Calendar> pages = new ArrayList<>();
        Map<Friend, Integer> rapport = new LinkedHashMap<>();
        int learned = 0;
        int toLearn = 0;
        for (IColony colony : colonies) {
            if (Colonies.role(player, colony) == Colonies.Role.OTHER) {
                continue;
            }
            shown.add(ColonyKey.of(colony));
            theirs.add(colony);
            Village page = village.apply(colony, id);
            if (page != null) {
                villages.add(page);
            }
            Calendar calendar = calendars.apply(colony, id);
            if (calendar != null) {
                pages.add(calendar);
            }
            Function<ICitizenData, Place> places = Whereabouts.of(colony, player);
            ToIntFunction<ICitizenData> pasts = numbers.apply(colony);
            for (ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
                int rapportOf = friendship.rapport(citizen, id);
                long contact = friendship.lastContact(citizen, Set.of(id));
                List<Integer> odds = people.odds(citizen);
                Friend friend = new Friend(colony.getName(), colony.getID(), citizen.getId(), citizen.getName(), jobKey(citizen),
                        FriendshipService.halfHearts(rapportOf), contact < 0 ? -1 : (int) Math.max(0, today.getAsLong() - contact),
                        people.status(citizen, odds), news != null && news.newLevel(citizen, id), birthdayToday.test(citizen, id),
                        ColonyWatch.sick(citizen), citizen.isChild(), places.apply(citizen));
                friends.add(friend);
                rapport.put(friend, rapportOf);
                // Their set as it is now, a new job's half too; what the player learned shows where it still is.
                GiftSet set = gifts.set(citizen);
                Set<String> learnt = gifts.known(citizen, id).keySet();
                List<List<String>> tastes = new ArrayList<>();
                for (Taste taste : Taste.values()) {
                    tastes.add(set.of(taste).stream().map(item -> learnt.contains(item) ? item : "").toList());
                }
                Known albumPage = new Known(colony.getID(), citizen.getId(), citizen.getName(), List.copyOf(tastes),
                        gifts.countedThisWeek(citizen, id), (int) gifts.nextGiftIn(citizen, id), praise.apply(citizen, id),
                        (int) friendship.thanksIn(citizen, id), people.friends(citizen), odds,
                        // Only what the page shows: a mark on anything else could never be looked at.
                        news == null ? List.of() : news.newTastes(citizen, id).stream()
                                .filter(item -> learnt.contains(item) && set.taste(item).isPresent()).toList(), birthdays.apply(citizen, id),
                        contact < 0 ? "" : characters.apply(citizen), pasts.applyAsInt(citizen));
                album.add(albumPage);
                learned += albumPage.known();
                toLearn += albumPage.size();
            }
        }
        friends.sort(Comparator.comparingInt((Friend friend) -> -rapport.get(friend)));
        int percent = toLearn == 0 ? 0 : Math.round(100f * learned / toLearn);
        return new Contents(List.copyOf(friends), List.copyOf(album), percent, List.copyOf(villages), List.copyOf(pages),
                List.copyOf(letters.apply(id, shown)), requests.apply(theirs, player),
                theirs.isEmpty() ? Chronicle.NONE : new Chronicle(theirs.getFirst().getID(), unread.applyAsInt(theirs.getFirst(), id)));
    }

    public static String jobKey(ICitizenData citizen) {
        try {
            return citizen.getJob() == null ? "" : citizen.getJob().getJobRegistryEntry().getTranslationKey();
        } catch (RuntimeException | LinkageError e) {
            return "";
        }
    }
}
