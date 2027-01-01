package me.bytefox.hearthvalley.talk;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.IntPredicate;
import java.util.function.LongSupplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.afterlife.Afterlife;
import me.bytefox.hearthvalley.api.ColonistVoice;
import me.bytefox.hearthvalley.api.FeedEntry;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.bonds.Drift;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.feed.ColonyNews;
import me.bytefox.hearthvalley.feed.Feed;
import me.bytefox.hearthvalley.feed.FeedKinds;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.friendship.Occasions;
import me.bytefox.hearthvalley.gifts.GiftService;
import me.bytefox.hearthvalley.gifts.Taste;
import me.bytefox.hearthvalley.grief.Grief;
import me.bytefox.hearthvalley.growth.GrowingUp;
import me.bytefox.hearthvalley.personality.PersonalityService;
import me.bytefox.hearthvalley.requests.RequestKind;
import me.bytefox.hearthvalley.research.Research;
import me.bytefox.hearthvalley.voice.Telling;
import me.bytefox.hearthvalley.voice.Tone;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * Talking to a colonist through a menu, as in Stardew Valley: the answer is picked from what is really so with them
 * (illness, mourning, hunger, home, happiness, work), said in their voice; talking about something is the day's friendship,
 * praise takes a reason and counts once a week, and once a day they tell something they like,
 * a friend now and then something they can't stand. They pass on the colony's news from its feed, and a
 * friend says what they think of a neighbour, now and then letting slip what the neighbour likes. Server thread only.
 */
public final class TalkMenu {
    /**
     * What the colonist answers: the occasion of the set line and what goes into it; {@code note} is what the menu itself
     * adds under the line, null for nothing.
     */
    public record Answer(String occasion, Object[] args, Component note, Telling telling) {
        public Answer(String occasion, Object... args) {
            this(occasion, args, null, Telling.NONE);
        }

        /** The same, and this hears whether the player sees it. */
        public Answer counted(Telling telling) {
            return new Answer(occasion, args, note, telling);
        }

        /** The same with this under the line. */
        public Answer noted(Component note) {
            return new Answer(occasion, args, note, telling);
        }
    }

    /** Questions about the neighbours a colonist answers a player in a day. */
    public static final int THINK_PER_DAY = 3;
    /** "What do you think of…" once the day's questions are asked, shown greyed. */
    public static final String THINK_WAIT = "think.wait";
    /** The gift option while the week's gifts are given: {@code gift.wait:<days>}, shown greyed. */
    public static final String WAIT = "gift.wait:";
    /** Praise, with what for: {@code praise:<occasion>}; greyed without a reason, or for some days after the last. */
    public static final String PRAISE = "praise:";
    public static final String PRAISE_NONE = "praise.none";
    public static final String PRAISE_WAIT = "praise.wait:";
    /** The day's gift is given: shown greyed. */
    public static final String GIFT_TOMORROW = "gift.tomorrow";
    /** What the player can say to anyone, "bye" last; a friend can be asked about the neighbours too ("think"). */
    static final List<String> OPTIONS = List.of("how", "work", "likes", "gift", "news", "praise", "bye");
    /** Rapport from which a colonist talks about their neighbours: a friend. */
    static final int THINK_FROM = 20;
    /** What praise is for that has an answer of its own; for the rest, their work, they answer alike. */
    private static final Set<String> ANSWERED = Set.of(Occasions.HELP, Occasions.CHILD, Occasions.WELL, Occasions.RAID);
    /** Neighbours offered to ask about, at most. */
    static final int NEIGHBOURS = 7;
    /** Rapport either way from which a colonist has an opinion of a neighbour worth asking about. */
    static final int KNOWN = 10;
    /** Game days of news a colonist passes on; a gossip or a chatterbox remembers a week. */
    static final int NEWS_DAYS = 3;
    static final int GOSSIP_NEWS_DAYS = 7;
    /** Game days of news once the colony has researched Village news. */
    static final int RESEARCHED_NEWS_DAYS = 5;
    /** The chance a word about a neighbour lets slip something they like, at most once a day; a gossip's twice as big. */
    static final double RUMOUR = 0.25;
    /** How much a day's comfort warms a mourner to the mayor. */
    static final int COMFORT = 4;
    /** The chance of a rumour once the colony has researched Village news. */
    static final double RESEARCHED_RUMOUR = 0.4;
    /** The chance the news is the village's mood, when it feels something and there is other news too. */
    static final double MOOD_NEWS = 0.5;
    /** Below this MineColonies saturation a colonist is hungry. */
    static final double HUNGRY = 6;
    /** Below this MineColonies happiness (0-10) a colonist feels low. */
    static final double UNHAPPY = 5;
    /** How much a happy birthday from the mayor warms a colonist, once a year. */
    static final int BIRTHDAY = 5;
    /** The chance the news on a holiday is the holiday; and a rumour is of a birthday rather than a taste. */
    static final double HOLIDAY_NEWS = 0.5;
    static final double BIRTHDAY_RUMOUR = 0.5;

    private final FriendshipService friendship;
    private final GiftService gifts;
    private final ColonistBonds bonds;
    private final Feed feed;
    private final PersonalityService personalities;
    private final LongSupplier today;
    private final Function<IColony, String> mood;
    private final GrowingUp growing;
    private final Grief grief;
    private final Research research;
    /** What the day's limits are counted by. */
    private TalkData data = new TalkData();
    /** Birthdays and holidays; none until the mod sets them. */
    private TalkCalendar calendar = TalkCalendar.NONE;
    /** What colonists can be thanked for; nothing until the mod sets it. */
    private Occasions occasions;
    /** Whether the rapport with a player is a grudge. */
    private IntPredicate grudge = rapport -> false;
    /** What help of the player the colonist brings up this time, if any. */
    private BiFunction<ICitizenData, UUID, Optional<RequestKind>> help = (citizen, player) -> Optional.empty();
    /** What of the past they bring up instead, if anything. */
    private BiFunction<ICitizenData, UUID, Optional<Answer>> past = (citizen, player) -> Optional.empty();

    public TalkMenu(FriendshipService friendship, GiftService gifts, ColonistBonds bonds, Feed feed, PersonalityService personalities,
                    LongSupplier today) {
        this(friendship, gifts, bonds, feed, personalities, today, colony -> "calm", new Research(), null);
    }

    /** @param mood what the colony feels now, as the lines about it are called ({@code calm} for nothing) */
    public TalkMenu(FriendshipService friendship, GiftService gifts, ColonistBonds bonds, Feed feed, PersonalityService personalities,
                    LongSupplier today, Function<IColony, String> mood, Research research) {
        this(friendship, gifts, bonds, feed, personalities, today, mood, research, null);
    }

    /** @param grief who grieves, to be comforted; null for nobody */
    public TalkMenu(FriendshipService friendship, GiftService gifts, ColonistBonds bonds, Feed feed, PersonalityService personalities,
                    LongSupplier today, Function<IColony, String> mood, Research research, Grief grief) {
        this(friendship, gifts, bonds, feed, personalities, today, mood, research, grief, null);
    }

    /** @param growing who grew up lately, to greet an old friend from their childhood; null for nobody */
    public TalkMenu(FriendshipService friendship, GiftService gifts, ColonistBonds bonds, Feed feed, PersonalityService personalities,
                    LongSupplier today, Function<IColony, String> mood, Research research, Grief grief, GrowingUp growing) {
        this.growing = growing;
        this.grief = grief;
        this.friendship = friendship;
        this.gifts = gifts;
        this.bonds = bonds;
        this.feed = feed;
        this.personalities = personalities;
        this.today = today;
        this.mood = mood;
        this.research = research;
    }

    /** A colonist's day of talks is theirs under another number too, and gone with them. */
    public void remember(ModEvents events, Afterlife afterlife) {
        events.on(CitizenCameBack.class, back -> data.move(back.before(), back.after()));
        afterlife.onForget(gone -> data.removeIf(gone));
        afterlife.onPark((from, to) -> data.move(from, to));
    }

    public void attach(TalkData data) {
        this.data = data;
    }

    /** What colonists can be thanked for. */
    public void occasions(Occasions occasions) {
        this.occasions = occasions;
    }

    /** Which rapport is a grudge. */
    public void grudge(IntPredicate grudge) {
        this.grudge = grudge;
    }

    /** What help of the player a colonist greets them with; asked once for each greeting without troubles or a holiday. */
    public void help(BiFunction<ICitizenData, UUID, Optional<RequestKind>> help) {
        this.help = help;
    }

    /** What of the past a colonist greets a player with; asked once a day, if there is no help to bring up. */
    public void past(BiFunction<ICitizenData, UUID, Optional<Answer>> past) {
        this.past = past;
    }

    /** The colony calendar: birthdays to wish and tell, holidays to talk about. */
    public void calendar(TalkCalendar calendar) {
        this.calendar = calendar;
    }

    /** The titles the colonist has from holidays now, by id. */
    public List<String> titles(ICitizenData citizen) {
        return calendar.titles(citizen);
    }

    /** The answer in the colonist's voice. */
    public static Component said(ColonistVoice voice, ICitizenData citizen, UUID player, Answer answer) {
        Component line = voice.line(citizen, player, answer.occasion(), answer.args()).orElseGet(() -> Component.literal("..."));
        return answer.note() == null ? line : Component.empty().append(line).append("\n\n")
                .append(answer.note().copy().withStyle(ChatFormatting.DARK_GRAY));
    }

    /** The player turns to the colonist: a greeting. Nothing is said yet, so it isn't a talk. */
    public Answer open(ServerPlayer player, ICitizenData citizen) {
        // A child grown up lately remembers a mayor who was their friend back then, the first time they talk.
        if (growing != null && growing.remembers(citizen, player.getUUID())) {
            return new Answer("grown.greet");
        }
        if (troubled(citizen, player.getUUID())) {
            return new Answer("greet");
        }
        // On a holiday some speak of it first. On another day it may be the player's help they think of, or the past.
        return calendar.opening(citizen, player.getUUID())
                .or(() -> help.apply(citizen, player.getUUID()).map(kind -> "request.memory." + kind.id())).map(occasion -> new Answer(occasion))
                .or(() -> remembers(citizen, player.getUUID())).orElseGet(() -> new Answer("greet"));
    }

    /** The next talk may open with the past, even if they have talked today (a debug command). */
    public void pastAgain(ICitizenData citizen, UUID player) {
        data.forget(key("past", citizen, player));
    }

    private Optional<Answer> remembers(ICitizenData citizen, UUID player) {
        return data.count(key("past", citizen, player), today.getAsLong()) == 1 ? past.apply(citizen, player) : Optional.empty();
    }

    /** Ill, in mourning, hungry or holding a grudge against the player. */
    private boolean troubled(ICitizenData citizen, UUID player) {
        try {
            return sick(citizen) || mourned(citizen).isPresent() || citizen.getSaturation() < HUNGRY
                    || grudge.test(friendship.rapport(citizen, player));
        } catch (RuntimeException | LinkageError e) {
            HearthValley.LOGGER.warn("Couldn't read how {} is", citizen.getName(), e);
            return true;
        }
    }

    private static boolean sick(ICitizenData citizen) {
        return citizen.getCitizenDiseaseHandler() != null && citizen.getCitizenDiseaseHandler().isSick();
    }

    /** Whom the colonist mourns. */
    private Optional<String> mourned(ICitizenData citizen) {
        if (grief != null && grief.deceased(citizen).isPresent()) {
            return grief.deceased(citizen);
        }
        var mourn = citizen.getCitizenMournHandler();
        return mourn != null && mourn.isMourning() ? mourn.getDeceasedCitizens().stream().findFirst() : Optional.empty();
    }

    /** The player picked something to say; an option the menu doesn't have gets an empty answer. */
    public Answer answer(ServerPlayer player, ICitizenData citizen, String option) {
        UUID id = player.getUUID();
        if (option.startsWith("think:")) {
            // Only what the menu offers: a friend, about someone on their list (a client could send anything).
            String[] parts = option.split(":");
            String asked = parts.length > 1 ? "think:" + parts[1] + ":" : "think:?";
            if (!options(citizen, id).contains("think") || neighbours(citizen).stream().noneMatch(n -> n.startsWith(asked))) {
                return new Answer("");
            }
            friendship.talked(citizen, id);
            data.count(key("think", citizen, id), today.getAsLong());
            return think(citizen, id, option);
        }
        if (option.equals("birthday")) {
            // Once a year, on the day: the friendship grows, and the player knows the birthday from now on.
            if (!calendar.greet(citizen, id)) {
                return new Answer("");
            }
            friendship.change(citizen, id, BIRTHDAY);
            return new Answer("birthday.thanks");
        }
        if (option.equals("comfort")) {
            return options(citizen, id).contains("comfort") ? comfort(citizen, player) : new Answer("");
        }
        Optional<Answer> festive = calendar.answer(citizen, player, option);
        if (festive.isPresent()) {
            return festive.get();
        }
        // Thanks are for a deed, not the day's talk.
        if (option.startsWith("praise")) {
            return praise(citizen, id);
        }
        // The gift window opens instead of an answer: the hooks see to it.
        if (!OPTIONS.contains(option) || option.equals("gift")) {
            return new Answer("");
        }
        // Leaving isn't a talk.
        if (option.equals("bye")) {
            return new Answer("bye");
        }
        friendship.talked(citizen, id);
        return switch (option) {
            case "how" -> how(citizen);
            case "work" -> work(citizen);
            case "likes" -> likes(citizen, id);
            default -> news(citizen, player);
        };
    }

    /** What the player can say to the colonist now: a friend can be asked about the neighbours. */
    public List<String> options(ICitizenData citizen, UUID player) {
        List<String> options = new ArrayList<>(OPTIONS);
        // Two gifts this week, or one today: the button stays, greyed, saying when the next one counts.
        long wait = gifts.nextGiftIn(citizen, player);
        if (wait > 0) {
            options.set(options.indexOf("gift"), gifts.countedThisWeek(citizen, player) < GiftService.COUNTED_A_WEEK ? GIFT_TOMORROW : WAIT + wait);
        }
        options.set(options.indexOf("praise"), praiseOption(citizen, player));
        if (friendship.rapport(citizen, player) >= THINK_FROM && !neighbours(citizen).isEmpty()) {
            // A few questions about the neighbours a day; then the button waits, greyed, till tomorrow.
            boolean enough = data.today(key("think", citizen, player), today.getAsLong()) >= THINK_PER_DAY;
            options.add(options.indexOf("news") + 1, enough ? THINK_WAIT : "think");
        }
        options.addAll(0, calendar.festive(citizen, player));
        // A birthday: the wish comes first.
        if (calendar.mayGreet(citizen, player)) {
            options.add(0, "birthday");
        }
        // Someone in grief: comfort, from one of the colony's own, comes right after asking how they are.
        if (grief != null && grief.grieving(citizen) && Colonies.member(citizen.getColony(), player)) {
            options.add(options.indexOf("how") + 1, "comfort");
        }
        return options;
    }

    /** What there is to choose from after this option: a festive one's choices, or none. */
    public List<String> choices(ICitizenData citizen, UUID player, String option) {
        return calendar.choices(citizen, player, option);
    }

    /** The mayor comforts a mourner: once a day the friendship grows and the grief eases sooner; the village hears of it. */
    private Answer comfort(ICitizenData citizen, ServerPlayer player) {
        String deceased = grief.deceased(citizen).orElse("");
        return switch (grief.comfort(citizen, player.getUUID())) {
            case AGAIN -> {
                friendship.spoke(citizen, player.getUUID());
                yield new Answer("comfort.again");
            }
            case DONE -> {
                friendship.talked(citizen, player.getUUID());
                friendship.change(citizen, player.getUUID(), COMFORT);
                feed.add(ColonyKey.of(citizen.getColony()), "comfort", List.of(citizen), List.of(player.getGameProfile().getName()));
                yield new Answer("comfort", deceased);
            }
            default -> new Answer("");
        };
    }

    /**
     * The neighbours to ask the colonist about, as options {@code think:id:name}: only those they know (a clear feeling
     * either way, family, coworkers, housemates): family first, then the ones they feel strongly about, then by name, at
     * most {@link #NEIGHBOURS}.
     */
    public List<String> neighbours(ICitizenData citizen) {
        Map<Integer, Integer> relations = bonds.relationsOf(citizen);
        return citizen.getColony().getCitizenManager().getCitizens().stream()
                .filter(other -> other.getId() != citizen.getId())
                .filter(other -> Math.abs(relations.getOrDefault(other.getId(), 0)) >= KNOWN || family(citizen, other) || near(citizen, other))
                .sorted(Comparator.comparing((ICitizenData other) -> !family(citizen, other))
                        .thenComparingInt(other -> -Math.abs(relations.getOrDefault(other.getId(), 0)))
                        .thenComparing(ICitizenData::getName))
                .limit(NEIGHBOURS)
                .map(other -> "think:" + other.getId() + ":" + other.getName())
                .toList();
    }

    /** Partner, parent, child, brother or sister, as MineColonies keeps them (parents by name). */
    private static boolean family(ICitizenData citizen, ICitizenData other) {
        try {
            ICitizenData partner = citizen.getPartner();
            return partner != null && partner.getId() == other.getId()
                    || citizen.getChildren().contains(other.getId()) || other.getChildren().contains(citizen.getId())
                    || citizen.getSiblings().contains(other.getId()) || other.getSiblings().contains(citizen.getId())
                    || parentOf(other, citizen) || parentOf(citizen, other);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static boolean parentOf(ICitizenData parent, ICitizenData child) {
        var parents = child.getParents();
        return parents != null && (parent.getName().equals(parents.getA()) || parent.getName().equals(parents.getB()));
    }

    /** Working in the same building or living in the same house. */
    private static boolean near(ICitizenData citizen, ICitizenData other) {
        return citizen.getWorkBuilding() != null && Objects.equals(citizen.getWorkBuilding(), other.getWorkBuilding())
                || citizen.getHomeBuilding() != null && Objects.equals(citizen.getHomeBuilding(), other.getHomeBuilding());
    }

    /** Friendship in half hearts, 0 to 10: a heart for every 20 rapport. */
    public int halfHearts(ICitizenData citizen, UUID player) {
        return FriendshipService.halfHearts(friendship.rapport(citizen, player));
    }

    private Answer how(ICitizenData citizen) {
        try {
            if (sick(citizen)) {
                return new Answer("how.sick");
            }
            Optional<String> mourned = mourned(citizen);
            if (mourned.isPresent()) {
                return new Answer("how.mourning", mourned.get());
            }
            if (citizen.getSaturation() < HUNGRY) {
                return new Answer("how.hungry");
            }
            if (citizen.getHomeBuilding() == null) {
                return new Answer("how.homeless");
            }
            if (citizen.getCitizenHappinessHandler().getHappiness(citizen.getColony(), citizen) < UNHAPPY) {
                return new Answer("how.unhappy");
            }
        } catch (RuntimeException | LinkageError e) {
            HearthValley.LOGGER.warn("Couldn't read how {} is", citizen.getName(), e);
        }
        return new Answer("how");
    }

    private Answer work(ICitizenData citizen) {
        if (citizen.isChild()) {
            return new Answer("work.child");
        }
        if (citizen.getJob() == null) {
            return new Answer("work.none");
        }
        try {
            var building = citizen.getWorkBuilding();
            if (building != null && building.hasWorkerOpenRequests(citizen.getId())) {
                return new Answer("work.waiting");
            }
        } catch (RuntimeException | LinkageError e) {
            HearthValley.LOGGER.warn("Couldn't read {}'s requests", citizen.getName(), e);
        }
        return new Answer("work");
    }

    private Answer likes(ICitizenData citizen, UUID player) {
        // A friend tells their birthday the first time they are asked what they like.
        if (friendship.rapport(citizen, player) >= THINK_FROM) {
            var birthday = calendar.untold(citizen, player);
            if (birthday.isPresent()) {
                calendar.learn(citizen, player);
                return new Answer("birthday.tell", birthday.get());
            }
        }
        // They tell more as the friendship grows: a stranger one thing, a close friend all, their odd love last. Told
        // all the friendship allows, they say so at once: "tomorrow" wouldn't change a thing.
        Map<String, Taste> known = gifts.known(citizen, player);
        List<GiftService.Told> likes = gifts.likes(citizen);
        long toldBefore = likes.stream().filter(like -> known.containsKey(
                net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(like.item().getItem()).toString())).count();
        if (toldBefore < likes.size() && toldBefore >= friendship.tastesTold(citizen, player)) {
            boolean toldToday = data.today(key("likes", citizen, player), today.getAsLong()) > 0;
            return (toldToday ? Optional.<Answer>empty() : dislike(citizen, player)).orElseGet(() -> new Answer("likes.later"));
        }
        if (!once("likes", citizen, player)) {
            return new Answer("likes.again");
        }
        return gifts.tellLike(citizen, player)
                .map(told -> new Answer(told.taste() == Taste.LOVE ? "likes.love" : "likes.like", told.item().getHoverName()))
                .or(() -> dislike(citizen, player))
                .orElseGet(() -> new Answer("likes.all"));
    }

    /** With no more to tell of what they like, a friend owns up to something they can't stand, once in a few days. */
    private Optional<Answer> dislike(ICitizenData citizen, UUID player) {
        if (friendship.rapport(citizen, player) < THINK_FROM) {
            return Optional.empty();
        }
        return gifts.tellDislike(citizen, player).map(told -> {
            once("likes", citizen, player);
            return new Answer(told.taste() == Taste.HATE ? "likes.hate" : "likes.dislike", told.item().getHoverName());
        });
    }

    /** Praise as the menu offers it: with its reason, or greyed and why. */
    private String praiseOption(ICitizenData citizen, UUID player) {
        long wait = friendship.thanksIn(citizen, player);
        return wait > 0 ? PRAISE_WAIT + wait
                : occasions == null ? PRAISE_NONE : occasions.reason(citizen, player).map(PRAISE::concat).orElse(PRAISE_NONE);
    }

    /** The player thanks them for something they did lately: once a week for each colonist, and never for nothing. */
    private Answer praise(ICitizenData citizen, UUID player) {
        if (friendship.thanksIn(citizen, player) > 0) {
            return new Answer("praise.again");
        }
        String option = praiseOption(citizen, player);
        if (!option.startsWith(PRAISE)) {
            return new Answer("");
        }
        friendship.thanked(citizen, player);
        occasions.thanked(citizen, player);
        String reason = option.substring(PRAISE.length());
        // In a quarrel the cold lines answer any praise: those by the reason are all friendly.
        boolean quarrel = Tone.of(friendship.rapport(citizen, player)) == Tone.COLD;
        return new Answer(!quarrel && ANSWERED.contains(reason) ? "praise." + reason : "praise");
    }

    /**
     * One fresh piece of the colony's news about others, or none; a gossip or a chatterbox remembers further back.
     * Nobody is told news about themselves: the colonist's own, or the asking mayor's. A birthday is news on the day only.
     */
    private Answer news(ICitizenData citizen, ServerPlayer player) {
        String asking = player.getGameProfile().getName();
        String voice = personalities.archetype(citizen).id();
        boolean news = research.level(citizen.getColony(), Research.VILLAGE_NEWS) >= 1;
        int days = voice.equals("gossip") || voice.equals("chatterbox") ? GOSSIP_NEWS_DAYS : news ? RESEARCHED_NEWS_DAYS : NEWS_DAYS;
        List<FeedEntry> recent = feed.latest(ColonyKey.of(citizen.getColony()), days).stream()
                .filter(entry -> FeedKinds.tellable(entry) && !ColonyNews.tells(entry.kind()) && !entry.citizens().contains(citizen.getId()) && !entry.names().contains(asking)
                        && (!entry.kind().equals("birthday") || entry.day() == today.getAsLong())).toList();
        // What the whole village feels comes first now and then, and always when there is nothing else to tell.
        // On a holiday it's what everyone talks about, half the time.
        var holiday = calendar.holiday(citizen.getColony());
        if (holiday.isPresent() && Dice.random().nextDouble() < HOLIDAY_NEWS) {
            return new Answer("news.holiday." + holiday.get());
        }
        String felt = mood.apply(citizen.getColony());
        // The festive mood is told as the holiday, above.
        if (!felt.equals("calm") && !felt.equals("festive") && (recent.isEmpty() || Dice.random().nextDouble() < MOOD_NEWS)) {
            return new Answer("news.mood." + felt);
        }
        if (recent.isEmpty()) {
            return new Answer("news.none");
        }
        FeedEntry entry = recent.get(Dice.random().nextInt(Math.min(recent.size(), 3)));
        return new Answer("news." + entry.kind(), entry.names().toArray());
    }

    /** What they think of a neighbour, by how they get along; now and then a rumour of what the neighbour likes instead. */
    private Answer think(ICitizenData citizen, UUID player, String option) {
        ICitizenData neighbour;
        try {
            neighbour = citizen.getColony().getCitizenManager().getCivilian(Integer.parseInt(option.split(":")[1]));
        } catch (RuntimeException e) {
            return new Answer("");
        }
        if (neighbour == null || neighbour.getId() == citizen.getId()) {
            return new Answer("");
        }
        String voice = personalities.archetype(citizen).id();
        double rumour = research.level(citizen.getColony(), Research.VILLAGE_NEWS) >= 1 ? RESEARCHED_RUMOUR : RUMOUR;
        double chance = voice.equals("gossip") || voice.equals("chatterbox") ? rumour * 2 : rumour;
        if (Dice.random().nextDouble() < chance && once("rumour", citizen, player)) {
            // Now and then the rumour is the neighbour's birthday, if the player doesn't know it yet.
            var birthday = calendar.untold(neighbour, player);
            if (birthday.isPresent() && Dice.random().nextDouble() < BIRTHDAY_RUMOUR) {
                calendar.learn(neighbour, player);
                return new Answer("birthday.rumour", neighbour.getName(), birthday.get());
            }
            var told = gifts.tellLike(neighbour, player);
            if (told.isPresent()) {
                return new Answer("think.rumour", neighbour.getName(), told.get().item().getHoverName());
            }
        }
        int rapport = bonds.rapport(citizen, neighbour);
        String opinion = rapport >= Drift.FRIENDS ? "friends" : rapport >= 10 ? "likes" : rapport <= -Drift.FRIENDS ? "odds"
                : rapport <= -10 ? "dislike" : "neutral";
        return new Answer("think." + opinion, neighbour.getName());
    }

    /** Whether this is the first time today; marks it done. */
    private boolean once(String what, ICitizenData citizen, UUID player) {
        return data.count(key(what, citizen, player), today.getAsLong()) == 1;
    }

    private static String key(String what, ICitizenData citizen, UUID player) {
        return Citizens.key(citizen, player) + "|" + what;
    }
}
