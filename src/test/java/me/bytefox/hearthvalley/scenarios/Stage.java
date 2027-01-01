package me.bytefox.hearthvalley.scenarios;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.permissions.IPermissions;
import com.minecolonies.api.colony.permissions.Rank;
import com.mojang.authlib.GameProfile;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.advancements.Achievements;
import me.bytefox.hearthvalley.advancements.Awards;
import me.bytefox.hearthvalley.afterlife.Afterlife;
import me.bytefox.hearthvalley.afterlife.AfterlifeData;
import me.bytefox.hearthvalley.bonds.BondsData;
import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.bonus.ColonyLife;
import me.bytefox.hearthvalley.book.BookNews;
import me.bytefox.hearthvalley.book.Handover;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.Birthdays;
import me.bytefox.hearthvalley.calendar.BouquetNotes;
import me.bytefox.hearthvalley.calendar.Boxes;
import me.bytefox.hearthvalley.calendar.CalendarBarks;
import me.bytefox.hearthvalley.calendar.CalendarData;
import me.bytefox.hearthvalley.calendar.CalendarPages;
import me.bytefox.hearthvalley.calendar.CalendarTable;
import me.bytefox.hearthvalley.calendar.CandleVisits;
import me.bytefox.hearthvalley.calendar.Candles;
import me.bytefox.hearthvalley.calendar.Celebrations;
import me.bytefox.hearthvalley.calendar.ColonyCalendar;
import me.bytefox.hearthvalley.calendar.ExchangeDay;
import me.bytefox.hearthvalley.calendar.FairDay;
import me.bytefox.hearthvalley.calendar.FlowerDay;
import me.bytefox.hearthvalley.calendar.FoundingDay;
import me.bytefox.hearthvalley.calendar.HarvestDay;
import me.bytefox.hearthvalley.calendar.HolidayActivity;
import me.bytefox.hearthvalley.calendar.HolidayCustoms;
import me.bytefox.hearthvalley.calendar.HolidayWorld;
import me.bytefox.hearthvalley.calendar.Holidays;
import me.bytefox.hearthvalley.calendar.Honors;
import me.bytefox.hearthvalley.calendar.MorningNotice;
import me.bytefox.hearthvalley.calendar.RemembranceDay;
import me.bytefox.hearthvalley.calendar.TournamentDay;
import me.bytefox.hearthvalley.care.Care;
import me.bytefox.hearthvalley.care.CareTable;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.chronicle.VillageChronicle;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.content.ContentLibrary;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.feed.Feed;
import me.bytefox.hearthvalley.feed.FeedData;
import me.bytefox.hearthvalley.friendship.FriendshipData;
import me.bytefox.hearthvalley.friendship.FriendshipLevels;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.friendship.Occasions;
import me.bytefox.hearthvalley.friendship.Presence;
import me.bytefox.hearthvalley.gifts.GiftData;
import me.bytefox.hearthvalley.gifts.GiftService;
import me.bytefox.hearthvalley.gifts.GiftTastes;
import me.bytefox.hearthvalley.grief.Grief;
import me.bytefox.hearthvalley.growth.GrowingUp;
import me.bytefox.hearthvalley.letters.LetterData;
import me.bytefox.hearthvalley.letters.Letters;
import me.bytefox.hearthvalley.letters.PresentLists;
import me.bytefox.hearthvalley.memory.HelpMemoryData;
import me.bytefox.hearthvalley.mood.ColonyMoods;
import me.bytefox.hearthvalley.mood.MoodTable;
import me.bytefox.hearthvalley.needs.Needs;
import me.bytefox.hearthvalley.needs.NeedsTable;
import me.bytefox.hearthvalley.parts.Outside;
import me.bytefox.hearthvalley.parts.Parts;
import me.bytefox.hearthvalley.parts.RequestPart;
import me.bytefox.hearthvalley.parts.Tables;
import me.bytefox.hearthvalley.personality.Archetype;
import me.bytefox.hearthvalley.personality.Archetypes;
import me.bytefox.hearthvalley.personality.PersonalityData;
import me.bytefox.hearthvalley.personality.PersonalityService;
import me.bytefox.hearthvalley.requests.RequestData;
import me.bytefox.hearthvalley.requests.RequestTable;
import me.bytefox.hearthvalley.requests.RequestThings;
import me.bytefox.hearthvalley.requests.Payment;
import me.bytefox.hearthvalley.requests.HuntTargets;
import me.bytefox.hearthvalley.requests.RequestWorld;
import me.bytefox.hearthvalley.requests.RewardWorld;
import me.bytefox.hearthvalley.research.Research;
import me.bytefox.hearthvalley.talk.TalkMenu;
import me.bytefox.hearthvalley.village.Cohesion;
import me.bytefox.hearthvalley.village.CohesionTable;
import me.bytefox.hearthvalley.village.Loneliness;
import me.bytefox.hearthvalley.village.MayorTalks;
import me.bytefox.hearthvalley.village.VillageReport;
import me.bytefox.hearthvalley.voice.Barks;
import me.bytefox.hearthvalley.voice.Catchphrases;
import me.bytefox.hearthvalley.voice.Pacer;
import me.bytefox.hearthvalley.voice.Speech;
import me.bytefox.hearthvalley.voice.SpeechOutput;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.mockito.MockedStatic;

/**
 * A colony on a server for scenario tests: MineColonies, the server and the player stood in by Mockito, the mod's
 * services real (they join as they are carried over). Ticks are advanced by the test; what is handed to the server
 * thread runs on the next tick, as in the game.
 */
final class Stage implements AutoCloseable {
    static final int COLONY_ID = 1;
    static final ColonyKey COLONY = new ColonyKey(COLONY_ID, Level.OVERWORLD);

    final IColony colony;
    final List<ICitizenData> citizens = new ArrayList<>();
    /** Every colony of the server, the stage's own first. */
    final List<IColony> colonies = new CopyOnWriteArrayList<>();
    final ServerPlayer player;
    /** What each player carries. */
    private final java.util.Map<UUID, net.minecraft.world.entity.player.Inventory> inventories = new java.util.HashMap<>();

    net.minecraft.world.entity.player.Inventory inventory(UUID player) {
        return inventories.computeIfAbsent(player, id -> {
            var owner = mock(net.minecraft.world.entity.player.Player.class);
            var inventory = new net.minecraft.world.entity.player.Inventory(owner);
            when(owner.getInventory()).thenReturn(inventory);
            return inventory;
        });
    }

    /** What the player saw in chat, as plain text. */
    final List<String> chat = new ArrayList<>();
    /** The keys of the lines in {@link #chat}: a woman's form of one is read there by its English words. */
    final List<String> spoken = new ArrayList<>();
    /** Warnings and errors the mod logged. */
    final List<String> warnings = new CopyOnWriteArrayList<>();
    /** The mod's bus, as the services use it; empty when the stage opens and when it closes. */
    final ModEvents events = emptied();
    /** The player isn't in the game these days: their friendships wait. */
    boolean offline;
    /** What players did on holidays, as {@code fair 1} and the player's id: the holiday, its season, who. */
    final List<String> deeds = new ArrayList<>();
    /** More players in the game. */
    final List<ServerPlayer> others = new ArrayList<>();
    /** Players in the colony's permissions and their ranks, the player its owner. */
    private final java.util.Map<UUID, Integer> ranks = new java.util.HashMap<>();
    /** The gift tastes the mod reads, as the server's file has them; a test can swap them. */
    java.util.function.Supplier<GiftTastes> tastes = () -> BUNDLED_TASTES;
    private static final GiftTastes BUNDLED_TASTES = GiftTastes.parse(ContentLibrary.bundled(GiftTastes.FILE));
    /** The server's calendar.json; a test can swap it. */
    CalendarTable calendarTable = CalendarTable.parse(ContentLibrary.bundled(CalendarTable.FILE));
    /** The players' advancements: none here, unless a test brings the game's own. */
    Awards awards = mock(Awards.class);
    /** The server's say on colony life in the work. */
    ColonyLife.Settings bonuses = ColonyLife.Settings.DEFAULT;
    /** Who started typing, by name, in order. */
    final List<String> typing = new CopyOnWriteArrayList<>();
    /** Whose dots went without words, by name, in order. */
    final List<String> stopped = new CopyOnWriteArrayList<>();
    /** What the world showed of the holidays: {@code salute 3}, {@code petals 1}. */
    final List<String> sights = new ArrayList<>();
    /** Colonists out of the mayor's reach today, by id; the others are close by. */
    final java.util.Set<Integer> faraway = new java.util.HashSet<>();
    /** Whose request was shown anew, by id, in order. */
    final List<Integer> requestsShown = new ArrayList<>();
    /** Colonists too far from the players to talk of a request, by id. */
    final java.util.Set<Integer> requestsFar = new java.util.HashSet<>();
    /** Who is around when a player needs care. */
    final List<Care.Near> near = new ArrayList<>();
    /** Colonists in their beds, by id. */
    final java.util.Set<Integer> asleep = new java.util.HashSet<>();
    /** Players who have been to the Nether. */
    final java.util.Set<UUID> beenToNether = new java.util.HashSet<>();
    /** Whether MineColonies took the window of the requests. */
    boolean requestWindow = true;
    /** Whether there are any monsters in the world. */
    boolean monsters = true;
    /** What colonists ask to hunt; a test can swap it. */
    HuntTargets huntTargets = HUNT_TARGETS;
    private static final HuntTargets HUNT_TARGETS = HuntTargets.parse(ContentLibrary.bundled(HuntTargets.FILE));
    /** What colonists ask to bring and give to take to others; a test can swap it. */
    RequestThings requestThings = REQUEST_THINGS;
    private static final RequestThings REQUEST_THINGS = RequestThings.parse(ContentLibrary.bundled(RequestThings.FILE));
    /** What requests are paid in. */
    Payment.Settings payment = Payment.Settings.DEFAULT;
    /** The coins there are, by id, as if Create: Numismatics were installed; empty without it. */
    final java.util.Map<String, net.minecraft.world.item.Item> coins = new java.util.HashMap<>();
    /** What the recipes say is made of the thing asked for, or it of them. */
    final java.util.Set<net.minecraft.world.item.Item> kin = new java.util.HashSet<>();
    private static final RequestTable REQUESTS = RequestTable.parse(ContentLibrary.bundled(RequestTable.FILE));
    final Candles candles = new Candles();
    final Boxes boxes = new Boxes();

    /** The mod itself, made as the game makes it; what follows is its parts by the names the tests know them by. */
    final Parts parts = new Parts(new StandIn(), events);

    {
        events.on(me.bytefox.hearthvalley.api.event.HolidayDeedDone.class, deed -> deeds.add(deed.holiday() + " " + deed.date().season() + " " + deed.player()));
    }
    private final java.util.Map<String, SavedData> files = new java.util.HashMap<>();

    {
        parts.attach(new Parts.Files() {
            @Override
            public <T extends SavedData> T open(SavedData.Factory<T> factory, String name) {
                T data = factory.constructor().get();
                files.put(name, data);
                return data;
            }
        });
    }

    final PersonalityData personalityData = (PersonalityData) files.get(PersonalityData.NAME);
    final FeedData feedData = (FeedData) files.get(FeedData.NAME);
    final GiftData giftData = (GiftData) files.get(GiftData.NAME);
    final BondsData bondsData = (BondsData) files.get(BondsData.NAME);
    final CalendarData calendarData = (CalendarData) files.get(CalendarData.NAME);
    final LetterData letterData = (LetterData) files.get(LetterData.NAME);
    final RequestData requestData = (RequestData) files.get(RequestData.NAME);
    final HelpMemoryData memoryData = (HelpMemoryData) files.get(HelpMemoryData.NAME);
    final FriendshipData friendshipData = new FriendshipData();
    private final AfterlifeData afterlifeData = new AfterlifeData();

    final Afterlife afterlife = parts.people.afterlife;
    final PersonalityService personalities = parts.people.personalities;
    /** Colonists ask for these kinds of requests alone, instead of the mod's own. */
    void errands(me.bytefox.hearthvalley.requests.Errand... kinds) throws ReflectiveOperationException {
        Field all = me.bytefox.hearthvalley.requests.Errands.class.getDeclaredField("all");
        all.setAccessible(true);
        ((java.util.Map<?, ?>) all.get(requests.errands)).clear();
        for (var kind : kinds) {
            requests.errands.add(kind);
        }
    }

    /** Who has been in the game today; the player is, each day, unless {@link #offline}. */
    final Presence presence = parts.people.presence;
    final FriendshipService friendship = parts.people.friendship;
    final Occasions occasions = parts.people.occasions;
    final GiftService gifts = parts.people.gifts;
    final Pacer pacer = parts.voices.pacer;
    final Speech speech = parts.voices.speech;
    final Feed feed = parts.village.feed;
    /** Research levels of the mod's branch, set by hand in a test. */
    final Research research = parts.village.research;
    final ColonistBonds bonds = parts.village.bonds;
    final Loneliness loneliness = parts.village.loneliness;
    final MayorTalks mayorTalks = parts.village.mayorTalks;
    final Cohesion cohesion = parts.village.cohesion;
    final ColonyMoods moods = parts.village.moods;
    final Grief grief = parts.village.grief;
    final ColonyCalendar calendar = parts.feasts.calendar;
    final Birthdays birthdays = parts.feasts.birthdays;
    final HolidayCustoms customs = parts.feasts.customs;
    final Celebrations celebrations = parts.feasts.celebrations;
    final Honors honors = parts.feasts.honors;
    /** Any other a test adds takes part from then on. */
    final List<HolidayActivity> activities = parts.feasts.all;
    final FlowerDay flowers = activity(FlowerDay.class);
    final FairDay fair = activity(FairDay.class);
    final TournamentDay tournament = activity(TournamentDay.class);
    final HarvestDay harvest = activity(HarvestDay.class);
    final FoundingDay founding = activity(FoundingDay.class);
    final RemembranceDay remembrance = parts.feasts.activities.remembrance();
    final CandleVisits visits = parts.feasts.activities.visits();
    final ExchangeDay exchange = parts.feasts.activities.exchange();
    final MorningNotice morning = parts.feasts.morning;
    final Holidays holidays = parts.feasts.holidays;
    final CalendarPages calendarPages = parts.feasts.pages;
    final GrowingUp growing = parts.talks.growing;
    final TalkMenu talk = parts.talks.talk;
    /** What a word in passing is about, the calendar's part first; the colony's mood by the bundled lines. */
    final CalendarBarks calendarBarks = parts.talks.inPassing;
    final ColonyLife life = parts.talks.life;
    final VillageReport village = parts.books.village;
    /** What the player hasn't looked at yet in their book. */
    final BookNews news = parts.books.news;
    /** Letters from friends, with the bundled calendar's presents and the bundled lines. */
    final Letters letters = parts.books.letters;
    final MayorBook book = parts.books.book;
    /** Who needs the mayor, the colony as MineColonies' stand-ins show it. */
    final Needs needs = parts.care.needs;
    /** They have nothing to give but kind words: the tests of the care make their own. */
    final Care care = parts.care.care;
    final RequestPart requests = parts.requests;
    final VillageChronicle chronicle = parts.chronicles.chronicle;
    final Achievements achievements = parts.advancements.achievements;
    final Handover handover = parts.care.handover;

    private <T extends HolidayActivity> T activity(Class<T> type) {
        return activities.stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    }

    /** What the mod has from outside on the stage: the bundled tables, the test's days and players, and the world's doings written down. */
    private final class StandIn implements Outside, Tables {
        @Override
        public Tables tables() {
            return this;
        }

        @Override
        public List<Archetype> archetypes() {
            return Archetypes.parse(ContentLibrary.bundled(Archetypes.FILE));
        }

        @Override
        public FriendshipLevels friendship() {
            return FriendshipLevels.parse(ContentLibrary.bundled(FriendshipLevels.FILE));
        }

        @Override
        public GiftTastes tastes() {
            return tastes.get();
        }

        @Override
        public Catchphrases catchphrases() {
            return Catchphrases.NONE;
        }

        @Override
        public CohesionTable cohesion() {
            return CohesionTable.DEFAULT;
        }

        @Override
        public MoodTable moods() {
            return MoodTable.parse(ContentLibrary.bundled(MoodTable.FILE));
        }

        @Override
        public CareTable care() {
            return CareTable.DEFAULT;
        }

        @Override
        public CalendarTable calendar() {
            return calendarTable;
        }

        @Override
        public NeedsTable needs() {
            return NeedsTable.DEFAULT;
        }

        @Override
        public RequestTable requests() {
            return REQUESTS;
        }

        @Override
        public RequestThings requestThings() {
            return requestThings;
        }

        @Override
        public HuntTargets huntTargets() {
            return huntTargets;
        }

        @Override
        public RequestWorld requestWorld() {
            return new RequestWorld() {
                @Override
                public boolean works() {
                    return requestWindow;
                }

                @Override
                public void show(ICitizenData citizen) {
                    requestsShown.add(citizen.getId());
                }

                @Override
                public void keep(ICitizenData citizen) {
                }

                @Override
                public boolean awake(ICitizenData citizen) {
                    return !asleep.contains(citizen.getId());
                }

                @Override
                public boolean near(ICitizenData citizen, ServerPlayer player) {
                    return !requestsFar.contains(citizen.getId());
                }

                @Override
                public boolean beenToNether(ServerPlayer player) {
                    return beenToNether.contains(player.getUUID());
                }

                @Override
                public boolean monsters(IColony colony) {
                    return monsters;
                }
            };
        }

        @Override
        public RewardWorld rewardWorld() {
            return new RewardWorld() {
                @Override
                public Payment.Settings payment() {
                    return payment;
                }

                @Override
                public java.util.Optional<net.minecraft.world.item.Item> item(net.minecraft.resources.ResourceLocation id) {
                    return java.util.Optional.ofNullable(coins.get(id.toString()));
                }

                @Override
                public java.util.Set<net.minecraft.world.item.Item> kin(java.util.Set<net.minecraft.world.item.Item> things) {
                    return things.isEmpty() ? java.util.Set.of() : kin;
                }
            };
        }

        @Override
        public long today() {
            return day();
        }

        @Override
        public int tick() {
            return tick;
        }

        /** The server's ticks in the game; here days jump, so the game time with the ticks run in between. */
        @Override
        public long moodTick() {
            return gameTime + tick;
        }

        @Override
        public long gameTime() {
            return now();
        }

        @Override
        public List<ServerPlayer> players() {
            return onlinePlayers();
        }

        @Override
        public HolderLookup.Provider registries() {
            return RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        }

        @Override
        public SpeechOutput speech() {
            return new SpeechOutput() {
                @Override
                public void typing(ICitizenData citizen, java.util.Collection<ServerPlayer> audience, boolean on) {
                    if (on) {
                        typing.add(citizen.getName());
                    } else {
                        stopped.add(citizen.getName());
                    }
                }

                @Override
                public void line(ICitizenData citizen, java.util.Collection<ServerPlayer> audience, Component line, boolean personal) {
                    // By its key: a woman's line comes with the English words for whoever has no such form, and without a language they'd show.
                    String key = line.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents words ? words.getKey() : "";
                    chat.add("<" + citizen.getName() + "> " + (key.isEmpty() ? line.getString() : key));
                    spoken.add(key);
                }
            };
        }

        @Override
        public Celebrations.Sights sights(Pacer pacer) {
            return new Celebrations.Sights() {
                @Override
                public void salute(ICitizenData citizen) {
                    sights.add("salute " + citizen.getId());
                }

                @Override
                public boolean salute(IColony colony, net.minecraft.core.BlockPos at, int ticks) {
                    sights.add("salute " + at.toShortString() + " for " + ticks);
                    return true;
                }

                @Override
                public void craft(ICitizenData citizen) {
                    sights.add("craft " + citizen.getId());
                }

                @Override
                public void petals(ICitizenData citizen) {
                    sights.add("petals " + citizen.getId());
                }

                @Override
                public void ribbon(ICitizenData citizen) {
                    sights.add("ribbon " + citizen.getId());
                }

                @Override
                public void horn(ICitizenData citizen) {
                    sights.add("horn " + citizen.getId());
                }

                @Override
                public void triumph(ICitizenData citizen) {
                    sights.add("triumph " + citizen.getId());
                }

                @Override
                public void crumbs(ICitizenData citizen, net.minecraft.world.item.ItemStack food) {
                    sights.add("crumbs " + citizen.getId() + " " + food.getItem());
                }

                @Override
                public void waits(ICitizenData citizen, ICitizenData other, int ticks) {
                    String wait = "waits " + citizen.getId() + " by " + other.getId();
                    if (!sights.contains(wait)) {
                        sights.add(wait);
                    }
                }

                @Override
                public void share(ICitizenData one, ICitizenData other, net.minecraft.world.item.ItemStack food) {
                    sights.add("share " + one.getId() + " " + other.getId() + " " + food.getItem());
                }

                @Override
                public void pollen(ICitizenData citizen) {
                    sights.add("pollen " + citizen.getId());
                }

                @Override
                public void sparks(ICitizenData citizen) {
                    sights.add("sparks " + citizen.getId());
                }

                @Override
                public void greets(ICitizenData citizen) {
                    sights.add("greets " + citizen.getId());
                }

                @Override
                public void candle(Level level, BlockPos at) {
                    sights.add("candle " + at.toShortString());
                }

                @Override
                public void vigil(ICitizenData citizen, BlockPos at, int ticks) {
                    String vigil = "vigil " + citizen.getId();
                    if (!sights.contains(vigil)) {
                        sights.add(vigil);
                    }
                }

                @Override
                public void unwrap(ICitizenData citizen, BlockPos at, net.minecraft.world.item.ItemStack present, boolean glad) {
                    sights.add("unwrap " + citizen.getId() + " " + present.getItem() + (glad ? " glad" : " puzzled"));
                }
            };
        }

        @Override
        public HolidayWorld holidays() {
            return new HolidayWorld(citizen -> !faraway.contains(citizen.getId()), id -> offline ? null : inventory(id),
                    Bouquets::stack, Bouquets::stack, Bouquets::stack, Bouquets::stack, candles, boxes);
        }

        @Override
        public PresentLists presents() {
            return Stage.this::presents;
        }

        @Override
        public List<Care.Near> nearby(IColony colony, ServerPlayer player) {
            return near;
        }

        @Override
        public Care.Hands hands() {
            return mock(Care.Hands.class);
        }

        @Override
        public void handBook(ServerPlayer player, IColony colony) {
        }

        @Override
        public Awards awards() {
            return awards;
        }

        @Override
        public boolean holidaysOn() {
            return true;
        }

        @Override
        public boolean lettersOn() {
            return true;
        }

        @Override
        public boolean careOn() {
            return true;
        }

        @Override
        public Barks.Frequency barks() {
            return Barks.Frequency.OFF;
        }

        @Override
        public ColonyLife.Settings life() {
            return bonuses;
        }
    }

    /** Mods whose presents are in the lists too, as if they were installed: "create". Their things come as paper of that name. */
    final java.util.Set<String> presentMods = new java.util.TreeSet<>();

    /** A list of presents as the mod's files have it, each thing with its count but plain: the stage has no server to enchant with. */
    private List<PresentLists.Thing> presents(String list) {
        List<PresentLists.Thing> things = new ArrayList<>(file("letters/" + list, ""));
        presentMods.forEach(mod -> things.addAll(file("letters/mods/" + mod + "/" + list, mod)));
        return things;
    }

    private static List<PresentLists.Thing> file(String table, String mod) {
        List<PresentLists.Thing> things = new ArrayList<>();
        try (var in = Stage.class.getResourceAsStream("/data/hearthvalley/loot_table/" + table + ".json")) {
            if (in == null) {
                return things;
            }
            for (var one : com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonArray("pools").get(0).getAsJsonObject().getAsJsonArray("entries")) {
                var entry = one.getAsJsonObject();
                int count = 1;
                if (entry.has("functions")) {
                    for (var function : entry.getAsJsonArray("functions")) {
                        if (function.getAsJsonObject().get("function").getAsString().equals("minecraft:set_count")) {
                            count = function.getAsJsonObject().get("count").getAsInt();
                        }
                    }
                }
                String name = entry.get("name").getAsString();
                int pieces = count;
                things.add(new PresentLists.Thing(mod, 1, () -> {
                    var item = mod.isEmpty() ? net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(name))
                            : net.minecraft.world.item.Items.PAPER;
                    var stack = new net.minecraft.world.item.ItemStack(item, pieces);
                    if (!mod.isEmpty()) {
                        stack.set(net.minecraft.core.component.DataComponents.ITEM_NAME, Component.literal(name));
                    }
                    return stack;
                }));
            }
            return things;
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private final MinecraftServer server;
    private final ServerLevel level;
    private final ConcurrentLinkedQueue<Runnable> mainThread = new ConcurrentLinkedQueue<>();
    private final MockedStatic<IColonyManager> manager;
    private final Appender appender;
    private int tick;
    private long gameTime = 6000;
    /** Whether the player is out of the colony. */
    private volatile boolean away;

    /**
     * One millisecond of real time per tick, waited out in a loop: on Windows {@code Thread.sleep(1)} lasts 1 to 16 ms
     * depending on what else runs, and tests failed by chance.
     */
    long tickNanos = 1_000_000;

    Stage(String... names) throws ReflectiveOperationException {
        // The long simulations roll the same dice every time, so two runs of them can be compared; the other tests don't rely on luck.
        String seed = System.getProperty("hearthvalley.seed");
        if (seed != null) {
            Dice.use(new Random(Long.parseLong(seed)));
        }
        level = mock(ServerLevel.class, RETURNS_DEEP_STUBS);
        when(level.dimension()).thenReturn(Level.OVERWORLD);
        when(level.getGameTime()).thenAnswer(invocation -> gameTime);
        when(level.getDayTime()).thenAnswer(invocation -> gameTime);

        server = mock(MinecraftServer.class, RETURNS_DEEP_STUBS);
        when(server.getTickCount()).thenAnswer(invocation -> tick);
        when(server.overworld()).thenReturn(level);
        when(level.getServer()).thenReturn(server);
        doAnswer(invocation -> mainThread.add(invocation.getArgument(0))).when(server).execute(any(Runnable.class));

        colony = mock(IColony.class, RETURNS_DEEP_STUBS);
        when(colony.getID()).thenReturn(COLONY_ID);
        when(colony.getName()).thenReturn("Blackwood");
        when(colony.getDimension()).thenReturn(Level.OVERWORLD);
        when(colony.getWorld()).thenReturn(level);
        when(colony.isCoordInColony(any(), any())).thenAnswer(invocation -> !away);
        when(colony.getCitizenManager().getCitizens()).thenAnswer(invocation -> List.copyOf(citizens));
        when(colony.getCitizenManager().getCivilian(anyInt())).thenAnswer(invocation -> citizens.stream()
                .filter(c -> c.getId() == (int) invocation.getArgument(0)).findFirst().orElse(null));
        appender = watchLog();
        for (int i = 0; i < names.length; i++) {
            citizens.add(citizen(i + 1, names[i]));
        }

        player = mock(ServerPlayer.class, RETURNS_DEEP_STUBS);
        UUID id = UUID.fromString("00000000-0000-0000-0000-000000000001");
        when(player.getUUID()).thenReturn(id);
        when(player.getGameProfile()).thenReturn(new GameProfile(id, "Alex"));
        when(player.level()).thenReturn(level);
        when(player.serverLevel()).thenReturn(level);
        // The colonists' bodies stand at y=64: a player at y=0 would be 64 blocks away from them.
        when(player.blockPosition()).thenReturn(BlockPos.ZERO);
        when(player.clientInformation()).thenReturn(new ClientInformation("ru_ru", 8, ChatVisiblity.FULL, true, 0,
                HumanoidArm.RIGHT, false, true));
        when(player.getDisplayName()).thenReturn(Component.literal("Alex"));
        doAnswer(invocation -> chat.add(((Component) invocation.getArgument(0)).getString()))
                .when(player).sendSystemMessage(any(Component.class));
        set(player, "server", server);
        player.connection = mock(ServerGamePacketListenerImpl.class);
        when(colony.getPermissions().getRank(player)).thenReturn(new Rank(IPermissions.OWNER_RANK_ID, "Owner", false));
        ranks.put(id, IPermissions.OWNER_RANK_ID);
        when(colony.getPermissions().getPlayers()).thenAnswer(invocation -> {
            java.util.Map<UUID, com.minecolonies.api.colony.permissions.ColonyPlayer> players = new java.util.HashMap<>();
            ranks.keySet().forEach(player -> players.put(player, mock(com.minecolonies.api.colony.permissions.ColonyPlayer.class)));
            return players;
        });
        when(colony.getPermissions().getRank(any(UUID.class))).thenAnswer(invocation -> {
            Integer rank = ranks.get(invocation.<UUID>getArgument(0));
            return rank == null ? null : new Rank(rank, "Rank " + rank, false);
        });

        PlayerList players = mock(PlayerList.class);
        when(players.getPlayers()).thenAnswer(invocation -> onlinePlayers());
        when(players.getPlayer(id)).thenReturn(player);
        when(server.getPlayerList()).thenReturn(players);

        friendship.attach(friendshipData);
        afterlife.attach(afterlifeData);
        playing();
        manager = mockStatic(IColonyManager.class);
        colonies.add(colony);
        IColonyManager colonyManager = mock(IColonyManager.class);
        manager.when(IColonyManager::getInstance).thenReturn(colonyManager);
        when(colonyManager.getAllColonies()).thenAnswer(invocation -> List.copyOf(colonies));
        when(colonyManager.getColonyByPosFromWorld(any(), any())).thenAnswer(invocation -> away ? null : colony);
        when(colonyManager.getColonyByDimension(anyInt(), any())).thenReturn(colony);
    }

    /** Whose jobs extend MineColonies' {@code AbstractJobGuard}; those in training don't. */
    private static final java.util.Set<String> GUARDS = java.util.Set.of("knight", "ranger", "druid", "marksman", "huscarl", "cavalry");

    /** The colonist works as this MineColonies job ("miner", "farmer"), or has none for null. */
    void job(ICitizenData citizen, String job) {
        if (job == null) {
            when(citizen.getJob()).thenReturn(null);
            return;
        }
        var work = mock(com.minecolonies.api.colony.jobs.IJob.class, RETURNS_DEEP_STUBS);
        when(work.getJobRegistryEntry().getKey()).thenReturn(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("minecolonies", job));
        when(work.getJobRegistryEntry().getTranslationKey()).thenReturn("com.minecolonies.job." + job);
        when(work.isGuard()).thenReturn(GUARDS.contains(job));
        org.mockito.Mockito.doReturn(work).when(citizen).getJob();
    }

    /** The undertaker brings a dead colonist back under this id, and MineColonies says so. */
    ICitizenData resurrected(int id, String name) {
        ICitizenData citizen = newcomer(id, name);
        afterlife.resurrected(citizen);
        return citizen;
    }

    /** MineColonies says that somebody new is there, as {@link me.bytefox.hearthvalley.parts.GameHooks} passes it on. */
    ICitizenData arrives(int id, String name, com.minecolonies.api.eventbus.events.colony.citizens.CitizenAddedModEvent.CitizenAddedSource source) {
        ICitizenData citizen = newcomer(id, name);
        afterlife.arrived(citizen, source);
        parts.chronicles.chronicle.arrived(citizen, source);
        return citizen;
    }

    /** What the gift window says of a thing, by its id. */
    GiftService.Hint hint(ICitizenData citizen, UUID player, String item) {
        return gifts.hint(citizen, player, new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                net.minecraft.resources.ResourceLocation.parse(item))));
    }

    /** Raiders come for the colony, or the last of them is gone. */
    void raid(boolean on) {
        com.minecolonies.api.colony.colonyEvents.IColonyRaidEvent raid = mock(com.minecolonies.api.colony.colonyEvents.IColonyRaidEvent.class);
        when(raid.isRaidActive()).thenReturn(on);
        when(colony.getEventManager().getEvents()).thenReturn(java.util.Map.of(1, raid));
        when(colony.getRaiderManager().isRaided()).thenReturn(on);
    }

    /** A colonist who just came to live in the colony, with the id given (a dead colonist's id goes to the next one). */
    ICitizenData newcomer(int id, String name) {
        ICitizenData citizen = citizen(id, name);
        citizens.add(citizen);
        return citizen;
    }

    /**
     * Another colony the player owns, with this id in this dimension; its colonists are numbered from 1 too. Its
     * calendar, days and colonists are its own, the server and the player the same.
     */
    IColony another(int id, net.minecraft.resources.ResourceKey<Level> dimension, List<ICitizenData> people, String... names) {
        IColony other = mock(IColony.class, RETURNS_DEEP_STUBS);
        UUID ownerId = player.getUUID();
        when(other.getID()).thenReturn(id);
        when(other.getName()).thenReturn("Colony " + id + " of " + dimension.location().getPath());
        when(other.getDimension()).thenReturn(dimension);
        when(other.getWorld()).thenReturn(level);
        when(other.getCitizenManager().getCitizens()).thenAnswer(invocation -> List.copyOf(people));
        when(other.getCitizenManager().getCivilian(anyInt())).thenAnswer(invocation -> people.stream()
                .filter(c -> c.getId() == (int) invocation.getArgument(0)).findFirst().orElse(null));
        when(other.getPermissions().getRank(player)).thenReturn(new Rank(IPermissions.OWNER_RANK_ID, "Owner", false));
        when(other.getPermissions().getRank(any(UUID.class))).thenAnswer(invocation -> ownerId.equals(invocation.getArgument(0))
                ? new Rank(IPermissions.OWNER_RANK_ID, "Owner", false) : null);
        var owner = mock(com.minecolonies.api.colony.permissions.ColonyPlayer.class);
        when(other.getPermissions().getPlayers()).thenReturn(java.util.Map.of(ownerId, owner));
        for (int i = 0; i < names.length; i++) {
            people.add(citizen(other, i + 1, names[i]));
        }
        colonies.add(other);
        return other;
    }

    private ICitizenData citizen(int id, String name) {
        return citizen(colony, id, name);
    }

    private ICitizenData citizen(IColony home, int id, String name) {
        // Stubs only: nothing checks the calls, and a long simulation would keep every one of them in memory.
        ICitizenData citizen = mock(ICitizenData.class, org.mockito.Mockito.withSettings().stubOnly().defaultAnswer(RETURNS_DEEP_STUBS));
        when(citizen.getId()).thenReturn(id);
        when(citizen.getName()).thenReturn(name);
        when(citizen.getColony()).thenReturn(home);
        when(citizen.getJob()).thenReturn(null);
        when(citizen.getEntity()).thenReturn(Optional.empty());
        when(citizen.isChild()).thenReturn(false);
        // Housed, fed and content, unless a test says otherwise.
        when(citizen.getHomeBuilding()).thenReturn(mock(com.minecolonies.api.colony.buildings.IBuilding.class));
        when(citizen.getCitizenHappinessHandler().getHappiness(any(), any())).thenReturn(8.0);
        when(citizen.getWorkBuilding()).thenReturn(null);
        // No family, unless a test says otherwise.
        when(citizen.getPartner()).thenReturn(null);
        when(citizen.getChildren()).thenReturn(List.of());
        when(citizen.getSiblings()).thenReturn(List.of());
        when(citizen.getParents()).thenReturn(null);
        when(citizen.isFemale()).thenReturn(id % 2 == 1);
        // Fed and content, unless a test says otherwise.
        when(citizen.getSaturation()).thenReturn(20.0);
        return citizen;
    }

    static void set(Object target, String name, Object value) throws ReflectiveOperationException {
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                field.set(target, value);
                return;
            } catch (NoSuchFieldException e) {
                type = type.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    /** Collects what the mod logs as warnings or errors while the stage runs. */
    private Appender watchLog() {
        var context = (LoggerContext) LogManager.getContext(false);
        Appender watcher = new AbstractAppender("stage", null, null, true, Property.EMPTY_ARRAY) {
            @Override
            public void append(LogEvent event) {
                if (event.getLevel().isMoreSpecificThan(org.apache.logging.log4j.Level.WARN)
                        && event.getLoggerName().toLowerCase().contains("hearthvalley")) {
                    warnings.add(event.getLevel() + " " + event.getMessage().getFormattedMessage()
                            + (event.getThrown() == null ? "" : " " + event.getThrown()));
                }
            }
        };
        watcher.start();
        context.getConfiguration().getRootLogger().addAppender(watcher, null, null);
        context.updateLoggers();
        return watcher;
    }

    /** The player leaves the colony, or comes back into it. */
    void playerAway(boolean away) {
        this.away = away;
    }

    /** The player's rank in the colony, as {@link IPermissions} numbers it. */
    void rank(int id) {
        rank(id, false, false);
    }

    /** A rank of the server's own, with the right to manage the colony or held for an enemy's. */
    void rank(int id, boolean manages, boolean hostile) {
        Rank rank = new Rank(id, 0, "Rank " + id, false, manages, hostile);
        when(colony.getPermissions().getRank(player)).thenReturn(rank);
        ranks.put(player.getUUID(), id);
        when(colony.getPermissions().getRank(player.getUUID())).thenReturn(rank);
    }

    /** Another player in the colony's permissions, with this rank ({@link IPermissions} numbers). */
    void member(UUID other, int rank) {
        ranks.put(other, rank);
    }

    /** Advances the server tick by tick until {@code done}, running what was handed to the server thread; false on timeout. */
    boolean runUntil(BooleanSupplier done, Duration timeout) throws InterruptedException {
        long end = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < end) {
            Runnable task;
            while ((task = mainThread.poll()) != null) {
                task.run();
            }
            pacer.tick();
            if (done.getAsBoolean()) {
                return true;
            }
            tick++;
            gameTime++;
            tickPause();
        }
        return false;
    }

    private void tickPause() throws InterruptedException {
        long until = System.nanoTime() + tickNanos;
        while (System.nanoTime() < until) {
            if (Thread.interrupted()) {
                throw new InterruptedException();
            }
            Thread.onSpinWait();
        }
    }

    /** Runs {@code ticks} server ticks, whatever happens. */
    void runTicks(int ticks) throws InterruptedException {
        int end = tick + ticks;
        runUntil(() -> tick >= end, Duration.ofMinutes(5));
    }

    /** Game days go by; each new day runs what the mod does once a day. */
    void passDays(int days) {
        for (int day = 0; day < days; day++) {
            gameTime += 24000;
            played();
            friendship.newDay();
            talksNewDay();
            presence.newDay(day());
            playing();
        }
    }

    private void talksNewDay() {
        mayorTalks.newDay(colony -> Colonies.mayors(colony).stream().anyMatch(presence::present));
        occasions.newDay(colony -> Colonies.mayors(colony).stream().anyMatch(presence::present));
    }

    /** The player is in the game now, unless {@link #offline}: as online players are seen every few seconds. */
    private void playing() {
        if (!offline) {
            presence.seen(player.getUUID());
        }
    }

    /** The day that ends was played by the player, unless they are {@link #offline}. */
    private void played() {
        if (!offline) {
            presence.seen(player.getUUID());
        }
    }

    /**
     * A new game day with everything the mod does once a day, as {@link Parts#newDay} has it: friendships cool, the
     * feed is pruned, colonists drift, the lonely are noted, the day's cohesion is kept for the trend.
     */
    void nextDay() {
        gameTime += 24000;
        played();
        friendship.newDay();
        parts.newDay().values().forEach(Runnable::run);
        presence.newDay(day());
        playing();
    }

    /**
     * The calendar begins, if it hasn't, and today is everyone's birthday. Left to chance, one can fall on the day a test
     * is about, where good wishes come before anything else.
     */
    void bornToday() {
        if (calendar.date(COLONY).isEmpty()) {
            calendar.next(colony);
        }
        citizens.forEach(birthdays::setToday);
    }

    /** Game time jumps ahead by {@code ticks} at once, as if the colony had been playing meanwhile. */
    void skipTime(long ticks) {
        gameTime += ticks;
    }

    /** Every roll of the mod's dice comes out as {@code roll} (0 to 1): 0 makes every "now and then" happen. */
    void dice(double roll) {
        Dice.use(new Random() {
            @Override
            public double nextDouble() {
                return roll;
            }

            @Override
            public int nextInt(int bound) {
                return (int) Math.min(bound - 1, Math.floor(roll * bound));
            }
        });
    }

    /** The players in the game: the player, unless {@link #offline}, and {@link #others}. */
    List<ServerPlayer> onlinePlayers() {
        return java.util.stream.Stream.concat(offline ? java.util.stream.Stream.empty() : java.util.stream.Stream.of(player), others.stream()).toList();
    }

    /** A colonist's calendar data goes to another number, as when they are brought back. */
    /** Every file of the mod as it would be saved now, by name: what {@link Parts} opens, and those that come with hooks of their own. */
    java.util.Map<String, net.minecraft.nbt.CompoundTag> saved() {
        java.util.Map<String, SavedData> all = new java.util.TreeMap<>(files);
        all.put(FriendshipData.NAME, friendshipData);
        all.put(AfterlifeData.NAME, afterlifeData);
        java.util.Map<String, net.minecraft.nbt.CompoundTag> saved = new java.util.TreeMap<>();
        all.forEach((name, data) -> saved.put(name, data.save(new net.minecraft.nbt.CompoundTag(), RegistryAccess.EMPTY)));
        return saved;
    }

    void calendarMove(int from, int to) {
        BouquetNotes.move(calendarData, ColonyKey.of(colony).prefix() + from, ColonyKey.of(colony).prefix() + to);
    }

    /** The game day now. */
    long day() {
        return now() / 24000;
    }

    /** Game time now. */
    long now() {
        return gameTime;
    }

    /** What the mod does every few seconds: graves, colonists brought back. */
    void sweep() {
        afterlife.sweep(colony, now());
        afterlife.forgetGone(now());
    }

    MinecraftServer server() {
        return server;
    }

    ServerLevel level() {
        return level;
    }

    @Override
    public void close() {
        var context = (LoggerContext) LogManager.getContext(false);
        context.getConfiguration().getRootLogger().removeAppender("stage");
        context.updateLoggers();
        appender.stop();
        Dice.use(null);
        manager.close();
        // Mockito keeps every mock whose answers lead back to it, and these all lead to the stage: a run of the tests had hundreds of them.
        org.mockito.Mockito.framework().clearInlineMocks();
        // The mod's bus is static: this stage's handlers leave it, or every stage stays in memory with its mocks.
        emptied();
    }

    /**
     * The mod's bus with nobody on it. The tests run with the mod loaded, so before the first stage of a process its own
     * services are there, and everything would happen twice.
     */
    private static ModEvents emptied() {
        try {
            Field handlers = ModEvents.class.getDeclaredField("handlers");
            handlers.setAccessible(true);
            ((java.util.Map<?, ?>) handlers.get(ModEvents.BUS)).clear();
            return ModEvents.BUS;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
