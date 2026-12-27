package me.bytefox.hearthvalley.calendar;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;

import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.bonus.Bonuses;
import me.bytefox.hearthvalley.bonus.ColonyLife;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.feed.Feed;
import me.bytefox.hearthvalley.gifts.GiftService;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.friendship.Occasions;
import me.bytefox.hearthvalley.village.Loneliness;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.bus.api.IEventBus;

/**
 * The holidays that have something for a mayor to do: the one place that names them. A new one adds its
 * {@link HolidayActivity} to {@link #all}, its {@link HolidayWords} to {@link #WORDS} and whatever only it needs.
 */
public final class HolidayActivities {
    private static final List<HolidayWords> WORDS = List.of(new FlowerWords(), new FairWords(), new TournamentWords(), new HarvestWords(),
            new FoundingWords(), new RemembranceWords(), new ExchangeWords());

    /** The titles the holidays give and for how many calendar days, {@link Honors#YEAR} for one a colony has once. */
    public static final Map<String, Integer> TITLES = new TreeMap<>(Map.of(FairDay.HOLIDAY, Honors.YEAR, TournamentDay.HOLIDAY, Honors.YEAR,
            FoundingDay.PUPIL, FoundingDay.TITLE_DAYS, FoundingDay.MENTOR, FoundingDay.TITLE_DAYS));

    /** For a holiday with nothing to do. */
    private record Plain(String holiday) implements HolidayWords {
        @Override
        public Component todo() {
            return null;
        }
    }

    /** The bouquets the mayors carry at the Flower Festival. */
    private final FlowerDay flowers;
    /** The Summer Fair's nominees and the Craftsperson of the Year. */
    private final FairDay fair;
    /** The mayors' ribbons at the Guards' Tournament and the Champion of the Year. */
    private final TournamentDay tournament;
    /** The treats colonists share at the Harvest Festival. */
    private final HarvestDay harvest;
    /** Whom the mayors help settle in on Founding Day, and the evening's salute. */
    private final FoundingDay founding;
    /** The mayors' candles on the Night of Remembrance, and those who come to them. */
    private final RemembranceDay remembrance;
    private final CandleVisits visits;
    /** The boxes the mayors hide at the Gift Exchange. */
    private final ExchangeDay exchange;
    private final Honors honors;

    public HolidayActivities(ColonyCalendar calendar, ColonistBonds bonds, FriendshipService friendship, Occasions occasions, Loneliness village,
                             Feed feed, ModEvents events, Honors honors, Celebrations celebrations, GiftService gifts,
                             Function<UUID, Inventory> inventories) {
        this(calendar, bonds, friendship, occasions, village, feed, events, honors, celebrations, gifts, HolidayWorld.real(inventories));
    }

    /** The same in another world than the game's own, as the tests' stage has it. */
    public HolidayActivities(ColonyCalendar calendar, ColonistBonds bonds, FriendshipService friendship, Occasions occasions, Loneliness village,
                             Feed feed, ModEvents events, Honors honors, Celebrations celebrations, GiftService gifts,
                             HolidayWorld world) {
        Function<UUID, Inventory> inventories = world.inventories();
        this.honors = honors;
        flowers = new FlowerDay(calendar, bonds, friendship, feed, events, world.here(), new HolidayHands(inventories, world.bouquets()), celebrations);
        fair = new FairDay(calendar, bonds, friendship, occasions, village, feed, events, world.here(), honors, celebrations);
        tournament = new TournamentDay(calendar, friendship, occasions, feed, events, world.here(), new HolidayHands(inventories, world.ribbons()),
                honors, celebrations);
        harvest = new HarvestDay(calendar, bonds, friendship, feed, world.here(), inventories, celebrations);
        founding = new FoundingDay(calendar, bonds, friendship, village, feed, events, world.here(), honors, celebrations);
        CandleWorld candles = world.candleWorld();
        remembrance = new RemembranceDay(calendar, bonds, events, new HolidayHands(inventories, world.candles()), celebrations, candles);
        visits = new CandleVisits(calendar, celebrations, candles);
        exchange = new ExchangeDay(calendar, bonds, friendship, gifts, feed, events, inventories, new HolidayHands(inventories, world.boxes()),
                celebrations, world.boxWorld(), candles);
    }

    public RemembranceDay remembrance() {
        return remembrance;
    }

    public CandleVisits visits() {
        return visits;
    }

    public ExchangeDay exchange() {
        return exchange;
    }

    public List<HolidayActivity> all() {
        return List.of(flowers, fair, tournament, harvest, founding, remembrance, exchange);
    }

    /** What the holidays' titles do for the colonists. */
    public void titles(ColonyLife life) {
        honors.learns(FairDay.HOLIDAY, Bonuses.MASTER_XP);
        honors.strengthens(TournamentDay.HOLIDAY, Bonuses.CHAMPION_HEALTH);
        honors.learns(FoundingDay.PUPIL, Bonuses.PUPIL_XP);
        honors.work(life);
    }

    /** The holidays' own items. */
    public void register(IEventBus modBus, IEventBus gameBus) {
        HolidayItem.register(gameBus);
        BouquetItem.register(modBus, gameBus, flowers::passed);
        RibbonItem.register(modBus);
        CandleBlock.register(modBus, remembrance);
        GiftBoxBlock.register(modBus, exchange);
    }

    /** How the holiday looks to the player; by its lines alone if it has no words of its own. */
    public static HolidayWords words(String holiday) {
        return WORDS.stream().filter(words -> words.holiday().equals(holiday)).findFirst().orElseGet(() -> new Plain(holiday));
    }

    /** How the talk menu shows an option a holiday brings; null for the usual ones. */
    public static HolidayWords.Choice choice(String option) {
        return WORDS.stream().map(words -> words.choice(option)).filter(Objects::nonNull).findFirst().orElse(null);
    }
}
