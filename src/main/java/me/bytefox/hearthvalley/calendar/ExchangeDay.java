package me.bytefox.hearthvalley.calendar;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.HandOver;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.api.event.CalendarDayStarted;
import me.bytefox.hearthvalley.api.event.ColonistDied;
import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.bonds.Drift;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.book.Whereabouts;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.feed.Feed;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.gifts.GiftMenu;
import me.bytefox.hearthvalley.gifts.GiftService;
import me.bytefox.hearthvalley.gifts.Taste;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * The Gift Exchange: each mayor takes an empty box for one colonist from the book, puts it down at their home and a present
 * into it. The next day, once the mayor waits by it, the colonist comes and opens it, or alone when the day is over, and
 * guesses who it is from. The present is saved here and not in the block, so nothing that befalls the box takes it; until it is
 * opened it always comes back to its mayor. Server thread only.
 */
public final class ExchangeDay implements HolidayActivity, GiftBoxBlock.Keeper {
    static final String HOLIDAY = "gift_exchange";
    /** Asks for a box, {@code box:<colonist>}. */
    static final String TAKE = "box:";
    /** Why somebody is on the page: no attention from this mayor for the longest, fewest friends, by chance; or the mayor's own choice. */
    static final String LONG = "long";
    static final String FEW = "few";
    static final String CHANCE = "chance";
    static final String CHOSEN = "chosen";
    static final String FOUND = "gift_exchange.found";
    private static final int VERSION = 1;
    /** How often it is looked whether a present can be opened, in server ticks. */
    public static final int CHECK = 20;
    /** From how near the colonist would see who fills the box, and comes across it the next day, in blocks. */
    private static final int SEES = 8;
    /**
     * How near the mayor waits for the colonist to come, for how many checks and within how many blocks, so that it isn't
     * whoever passes by; and how near they have to stay to see it.
     */
    private static final int WAITS = 8;
    private static final int STANDS = 3;
    private static final int STIRS = 3;
    private static final int WATCHES = 16;
    /** How many checks they walk before they give up, or wait by the box for the mayor to look; and until they set out again. */
    private static final int WALK = Errand.WALK / CHECK;
    private static final int AGAIN = 60;
    /** How long they stay by the box they have opened, with what they have to say, in checks. */
    private static final int STAY = 18;
    /** From this friendship on they think of the mayor. */
    private static final int THINKS_OF_MAYOR = 40;

    /** A mayor's box of the day: for whom, by {@link Citizens#key}, the mayor's name, where it stands (null in their hands) and the present, null for none. */
    private record Box(UUID id, String to, String name, String by, GlobalPos at, CompoundTag present) {
        private Box with(GlobalPos at, CompoundTag present) {
            return new Box(id, to, name, by, at, present);
        }

        boolean full() {
            return present != null;
        }

        private CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("box", id);
            tag.putString("to", to);
            tag.putString("name", name);
            tag.putString("by", by);
            Festival.place(tag, at);
            if (present != null) {
                tag.put(Festival.GIFT, present);
            }
            return tag;
        }

        private static Box load(CompoundTag tag) {
            return new Box(tag.getUUID("box"), tag.getString("to"), tag.getString("name"), tag.getString("by"), Festival.place(tag),
                    tag.contains(Festival.GIFT) ? tag.getCompound(Festival.GIFT) : null);
        }
    }

    /** Someone on their way to a box, waiting by it for its mayor to look, or staying by it once they have opened it. */
    private static final class Finder {
        final ICitizenData citizen;
        final UUID mayor;
        final UUID box;
        boolean there;
        boolean opened;
        /** Since the last of these began. */
        int checks;

        Finder(ICitizenData citizen, UUID mayor, UUID box) {
            this.citizen = citizen;
            this.mayor = mayor;
            this.box = box;
        }
    }

    /** The mayor by a box of theirs that waits to be opened. */
    private static final class Visit {
        /** Where they stopped, and for how many checks they have stood there. */
        BlockPos from;
        int stood;
        /** What they have been told since they came. */
        final Set<String> told = new HashSet<>();
        /** Before this check nobody sets out again, and nobody is called from afar. */
        long again;
        long calls;
    }

    /** Sends a present that can't be handed over with a letter, as SNBT, {@code to} being whom it was for; false if it can't go that way. */
    public interface Post {
        boolean send(UUID mayor, ColonyKey colony, String to, String present);
    }

    private final ColonyCalendar calendar;
    private final ColonistBonds bonds;
    private final FriendshipService friendship;
    private final GiftService gifts;
    private final Feed feed;
    private final Function<UUID, Inventory> inventories;
    private final HolidayHands hands;
    private final Celebrations celebrations;
    private final BoxWorld world;
    private final Errand errand;
    private Post post = (mayor, colony, to, present) -> false;
    private final List<Finder> finders = new ArrayList<>();
    /** By box. */
    private final Map<UUID, Visit> visits = new HashMap<>();
    private long checks;
    /** Boxes being opened at the moment. */
    private final Set<UUID> opening = new HashSet<>();
    /** Boxes with a thing the game doesn't know now: they wait for its mod, or for the next holiday that sends them back. */
    private final Set<UUID> unknown = new HashSet<>();

    /** @param inventories a player's inventory, null for one who isn't in the game */
    public ExchangeDay(ColonyCalendar calendar, ColonistBonds bonds, FriendshipService friendship, GiftService gifts, Feed feed, ModEvents events,
                       Function<UUID, Inventory> inventories, HolidayHands hands, Celebrations celebrations, BoxWorld world, Errand errand) {
        this.calendar = calendar;
        this.bonds = bonds;
        this.friendship = friendship;
        this.gifts = gifts;
        this.feed = feed;
        this.inventories = inventories;
        this.hands = hands;
        this.celebrations = celebrations;
        this.world = world;
        this.errand = errand;
        calendar.onReplaced(this::settle);
        events.on(ColonistDied.class, died -> gone(died.citizen().getColony(), Citizens.key(died.citizen())));
        events.on(CalendarDayStarted.class, started -> morning(started.colony()));
    }

    public void post(Post post) {
        this.post = post;
    }

    /** The server stopped: a box it was opening goes once it starts again. */
    public void clear() {
        finders.clear();
        visits.clear();
        opening.clear();
        unknown.clear();
    }

    @Override
    public String holiday() {
        return HOLIDAY;
    }

    private Optional<Festival> today(ColonyKey colony) {
        return calendar.festival(colony, HOLIDAY);
    }

    /** The exchange the colony kept last, today's too, while there is anything left of it; the holidays switched off or not. */
    private Optional<Festival> last(ColonyKey colony) {
        return Optional.of(calendar.lastFestival(colony)).filter(festival -> festival.keeps(HOLIDAY));
    }

    private boolean over(ColonyKey colony, Festival festival) {
        CalendarData.Clock clock = calendar.data().existing(colony);
        return clock == null || clock.day != festival.day;
    }

    /** Every mayor's box of the day. */
    private static Map<UUID, Box> boxes(Festival festival) {
        return festival.own(HOLIDAY, VERSION, (version, data) -> Festival.byMayor(data.getCompound("boxes"), (all, mayor) -> Box.load(all.getCompound(mayor))))
                .orElseGet(LinkedHashMap::new);
    }

    /** Whether the player's present waits in its box since this day, a Gift Exchange or not. */
    static boolean hid(Festival festival, UUID player) {
        Box box = festival.keeps(HOLIDAY) ? boxes(festival).get(player) : null;
        return box != null && box.full();
    }

    private void keep(Festival festival, UUID mayor, Box box) {
        Map<UUID, Box> boxes = boxes(festival);
        if (box == null) {
            boxes.remove(mayor);
        } else {
            boxes.put(mayor, box);
        }
        CompoundTag data = new CompoundTag();
        data.put("boxes", Festival.byMayor(boxes, Box::save));
        festival.own(HOLIDAY, VERSION, data);
        calendar.data().setDirty();
    }

    /** The mayor's box of the day; one for somebody who is no longer there is as good as none. */
    private static Box own(IColony colony, Festival festival, UUID mayor) {
        Box box = boxes(festival).get(mayor);
        return box == null || Citizens.of(colony, box.to()) == null ? null : box;
    }

    /**
     * {@code box:<colonist>}: the mayor takes one for this grown-up. Until there is a present in it they may choose somebody
     * else, and the first one is gone; if they lost it they get a new one.
     */
    @Override
    public boolean ask(IColony colony, ServerPlayer player, String what) {
        ColonyKey key = ColonyKey.of(colony);
        UUID mayor = player.getUUID();
        Festival festival = today(key).orElse(null);
        ICitizenData citizen = !what.startsWith(TAKE) ? null : Citizens.of(colony, what);
        if (festival == null || citizen == null || citizen.isChild() || !Colonies.mayors(colony).contains(mayor)) {
            return false;
        }
        Box before = boxes(festival).get(mayor);
        String to = Citizens.key(citizen);
        if (before != null && (before.full() || before.to().equals(to) && (before.at() != null || hands.hold(mayor, before.id())))) {
            return false;
        }
        if (before != null) {
            hands.takeAll(mayor, before.id());
        }
        UUID id = UUID.randomUUID();
        keep(festival, mayor, new Box(id, to, citizen.getName(), player.getGameProfile().getName(), null, null));
        if (before != null && before.at() != null) {
            world.vanish(before.at());
        }
        hands.give(mayor, HolidayNote.of(id, key, calendar.date(key).orElseThrow(), mayor, Map.of(GiftBoxBlock.TO, citizen.getName())));
        Doorstep home = Doorstep.of(citizen);
        celebrations.tell(mayor, !player.level().dimension().equals(colony.getDimension()) ? words("elsewhere", citizen.getName())
                : words("taken", citizen.getName(), Component.translatable(home.place()), away(home, player.blockPosition())));
        return true;
    }

    private static Component words(String key, Object... args) {
        return Component.translatable("hearthvalley.box." + key, args);
    }

    private static GlobalPos at(Level level, BlockPos pos) {
        return GlobalPos.of(level.dimension(), pos.immutable());
    }

    /** The mayor's box this note is on, if it is the one that counts. */
    private Optional<Box> box(HolidayNote note) {
        return note.from().flatMap(this::last).filter(festival -> festival.day == note.day()).map(festival -> boxes(festival).get(note.mayor()))
                .filter(box -> box.id().equals(note.id()));
    }

    @Override
    public Optional<Component> misplaced(Level level, BlockPos pos, HolidayNote note, Player player) {
        ColonyKey key = note.from().orElse(null);
        IColony colony = key == null || today(key).isEmpty() || !current(note, null) ? null : Citizens.colony(key);
        ICitizenData citizen = colony == null ? null : box(note).map(box -> Citizens.of(colony, box.to())).orElse(null);
        if (citizen == null) {
            return Optional.of(words("over"));
        }
        if (!note.mayor().equals(player.getUUID())) {
            return Optional.of(words("another"));
        }
        Doorstep home = Doorstep.of(citizen);
        if (!level.dimension().equals(colony.getDimension())) {
            return Optional.of(words("elsewhere", citizen.getName()));
        }
        if (home.near(pos)) {
            return Optional.empty();
        }
        return Optional.of(words("far", citizen.getName(), Component.translatable(home.place()), away(home, pos)));
    }

    /** How far the home is from there and which way. */
    private static Component away(Doorstep home, BlockPos from) {
        double east = home.at().getX() - from.getX();
        double south = home.at().getZ() - from.getZ();
        return Component.translatable("hearthvalley.book.place.away." + Whereabouts.direction(east, south), Math.max(1, Math.round(Math.hypot(east, south))));
    }

    @Override
    public void placed(Level level, BlockPos pos, HolidayNote note) {
        box(note).filter(box -> !box.full()).ifPresent(box -> move(note, box, at(level, pos)));
    }

    private void move(HolidayNote note, Box box, GlobalPos at) {
        keep(last(note.from().orElseThrow()).orElseThrow(), note.mayor(), box.with(at, box.present()));
    }

    /** With a present in it only a command or another mod takes it away: the present is found all the same. */
    @Override
    public boolean gone(Level level, BlockPos pos, HolidayNote note) {
        Box box = box(note).filter(one -> !one.full() && at(level, pos).equals(one.at())).orElse(null);
        if (box != null) {
            move(note, box, null);
        }
        return box != null;
    }

    @Override
    public Optional<Component> put(Level level, BlockPos pos, HolidayNote note, Player player, ItemStack stack) {
        ColonyKey key = note.from().orElse(null);
        Box box = box(note).filter(one -> at(level, pos).equals(one.at())).orElse(null);
        if (!note.mayor().equals(player.getUUID())) {
            return Optional.of(words("another"));
        }
        if (box != null && box.full()) {
            return Optional.of(words(sealed(note) ? "waits" : "full"));
        }
        Festival festival = key == null ? null : today(key).orElse(null);
        IColony colony = key == null ? null : Citizens.colony(key);
        ICitizenData citizen = box == null || festival == null || colony == null || !Colonies.mayors(colony).contains(note.mayor()) ? null : Citizens.of(colony, box.to());
        if (citizen == null) {
            return Optional.of(words("over"));
        }
        if (awakeNear(citizen, box.at(), SEES)) {
            return Optional.of(words("seen", citizen.getName()));
        }
        CompoundTag present = null;
        try {
            present = GiftMenu.giftable(stack, world.registries()) && stack.copyWithCount(1).save(world.registries()) instanceof CompoundTag saved ? saved : null;
        } catch (RuntimeException e) {
            HearthValley.LOGGER.warn("{} can't be saved as a present: {}", stack, e.toString());
        }
        if (present == null) {
            return Optional.of(words("refused"));
        }
        keep(festival, note.mayor(), box.with(box.at(), present));
        calendar.did(colony, HOLIDAY, note.mayor());
        stack.consume(1, player);
        world.show(box.at(), true);
        return Optional.empty();
    }

    @Override
    public Optional<Component> take(Level level, BlockPos pos, HolidayNote note, Player player) {
        Box box = box(note).filter(Box::full).orElse(null);
        if (!note.mayor().equals(player.getUUID())) {
            return Optional.of(words("another"));
        }
        if (box == null || sealed(note)) {
            return Optional.of(words("waits"));
        }
        ItemStack present = read(box);
        if (present.isEmpty()) {
            return Optional.of(words("unreadable"));
        }
        keep(last(note.from().orElseThrow()).orElseThrow(), note.mayor(), box.with(box.at(), null));
        world.show(box.at(), false);
        HandOver.give(player, present);
        return Optional.empty();
    }

    @Override
    public boolean current(HolidayNote note, GlobalPos at) {
        if (opening.contains(note.id())) {
            return true;
        }
        Box box = box(note).filter(one -> java.util.Objects.equals(one.at(), at)).orElse(null);
        if (box == null || box.full()) {
            return box != null;
        }
        ColonyKey key = note.from().orElseThrow();
        IColony colony = Citizens.colony(key);
        return !over(key, last(key).orElseThrow())
                && (colony == null || Citizens.of(colony, box.to()) != null && Colonies.mayors(colony).contains(note.mayor()));
    }

    @Override
    public boolean full(HolidayNote note) {
        return box(note).filter(Box::full).isPresent();
    }

    /** With its colony gone nobody will come to open it: then the mayor can still take the present out. */
    @Override
    public boolean sealed(HolidayNote note) {
        ColonyKey key = note.from().orElse(null);
        return opening.contains(note.id()) || key != null && last(key).filter(festival -> over(key, festival)).isPresent() && Citizens.colony(key) != null;
    }

    /** What is in the box; empty if the game doesn't know it now, its mod gone. */
    private ItemStack read(Box box) {
        return ItemStack.parse(world.registries(), box.present()).orElse(ItemStack.EMPTY);
    }

    private static boolean awakeNear(ICitizenData citizen, GlobalPos at, int blocks) {
        return at.dimension().equals(citizen.getColony().getDimension()) && Colonies.awake(citizen)
                && citizen.getEntity().filter(body -> body.blockPosition().distSqr(at.pos()) <= blocks * blocks).isPresent();
    }

    /** The day after, its mayor hears that the present waits for them; the day after that it doesn't any more. */
    private void morning(IColony colony) {
        ColonyKey key = ColonyKey.of(colony);
        if (last(key).isEmpty()) {
            return;
        }
        if (calendar.holiday(key).isPresent()) {
            // Another holiday at once: there is no day to wait.
            calendar.festival(key);
        }
        check(List.of(colony));
        last(key).filter(festival -> over(key, festival)).ifPresent(festival -> boxes(festival).forEach((mayor, box) -> {
            if (box.full()) {
                celebrations.tell(mayor, words("morning", box.name()));
            }
        }));
    }

    /** Every {@link #CHECK} ticks: whoever's mayor waits by the box comes and opens it, or alone once the day is over. */
    public void check(Collection<IColony> colonies) {
        checks++;
        finders.removeIf(finder -> !minds(finder));
        for (IColony colony : colonies) {
            ColonyKey key = ColonyKey.of(colony);
            last(key).ifPresent(festival -> boxes(festival).forEach((mayor, box) -> {
                ICitizenData citizen = Citizens.of(colony, box.to());
                if (!box.full() || unknown.contains(box.id())) {
                    return;
                }
                if (citizen == null) {
                    back(key, colony, festival, mayor, box);
                } else if (over(key, festival)) {
                    if (calendar.data().clock(key).day != festival.day + 1) {
                        open(colony, festival, mayor, box, citizen, false);
                    } else {
                        awaited(colony, mayor, box, citizen);
                    }
                }
            }));
        }
    }

    /** The mayor stands by the box and the colonist is called, or the two have met there: the colonist sets out if they can. */
    private void awaited(IColony colony, UUID mayor, Box box, ICitizenData citizen) {
        Visit visit = visits.computeIfAbsent(box.id(), id -> new Visit());
        BlockPos at = box.at().pos();
        BlockPos mayors = celebrations.place(mayor, colony).filter(place -> place.distSqr(at) <= WATCHES * WATCHES).orElse(null);
        if (mayors == null) {
            visit.from = null;
            visit.told.clear();
            return;
        }
        if (visit.from == null || visit.from.distSqr(mayors) > STIRS * STIRS || !celebrations.watches(mayor, colony, at, WAITS)) {
            visit.from = mayors;
            visit.stood = 0;
        } else {
            visit.stood++;
        }
        boolean near = awakeNear(citizen, box.at(), SEES);
        boolean met = near && celebrations.watches(mayor, colony, at, WATCHES);
        boolean called = visit.stood >= STANDS && checks >= visit.calls;
        if (!met && !called || checks < visit.again || errand.held(citizen)) {
            return;
        }
        if (!able(colony, citizen)) {
            if (called) {
                visit.calls = checks + AGAIN;
                tell(visit, mayor, "busy", citizen);
            }
        } else if (read(box).isEmpty()) {
            unknown.add(box.id());
        } else {
            if (!near) {
                tell(visit, mayor, "coming", citizen);
            }
            Finder finder = new Finder(citizen, mayor, box.id());
            if (minds(finder)) {
                finders.add(finder);
            }
        }
    }

    /** Once while they are there. */
    private void tell(Visit visit, UUID mayor, String what, ICitizenData citizen) {
        if (visit.told.add(what)) {
            celebrations.hint(mayor, words(what, citizen.getName()));
        }
    }

    /** Whether nothing that matters more keeps the colonist: what keeps them from a candle, or a death they mourn. */
    private boolean able(IColony colony, ICitizenData citizen) {
        return errand.calm(colony) && errand.able(citizen) && (citizen.getCitizenMournHandler() == null || !citizen.getCitizenMournHandler().isMourning());
    }

    /** Their work would lead them off in the middle of it. */
    private boolean minds(Finder finder) {
        boolean on = false;
        try {
            on = finder.opened ? ++finder.checks < STAY && !errand.busy(finder.citizen) : comes(finder);
        } finally {
            errand.hold(finder.citizen, on);
        }
        return on;
    }

    /** They go on to the box, and once they are there and its mayor looks they open it. Whether they have anything to do there still. */
    private boolean comes(Finder finder) {
        IColony colony = finder.citizen.getColony();
        ColonyKey key = ColonyKey.of(colony);
        Festival festival = last(key).filter(one -> calendar.data().clock(key).day == one.day + 1).orElse(null);
        Box box = festival == null ? null : boxes(festival).get(finder.mayor);
        if (box == null || !box.full() || !box.id().equals(finder.box)) {
            return false;
        }
        Visit visit = visits.computeIfAbsent(box.id(), id -> new Visit());
        BlockPos at = box.at().pos();
        boolean waited = celebrations.place(finder.mayor, colony).filter(place -> place.distSqr(at) <= WATCHES * WATCHES).isPresent();
        boolean able = able(colony, finder.citizen);
        if (waited && able) {
            boolean there = errand.approach(finder.citizen, at);
            if (there && !finder.there) {
                finder.there = true;
                finder.checks = 0;
            }
            if (there && celebrations.watches(finder.mayor, colony, at, WATCHES)) {
                finder.opened = open(colony, festival, finder.mayor, box, finder.citizen, true);
                finder.checks = 0;
                return finder.opened;
            }
            if (there) {
                celebrations.vigil(finder.citizen, at, CHECK);
            }
            if (++finder.checks < WALK) {
                return true;
            }
        }
        visit.again = checks + AGAIN;
        if (waited && !able) {
            tell(visit, finder.mayor, "busy", finder.citizen);
        }
        return false;
    }

    /** The holiday is about to be forgotten, for the next one or with the colony: on its own day the presents go back, later they are opened. */
    private void settle(ColonyKey key, boolean deleted) {
        IColony colony = deleted ? null : Citizens.colony(key);
        last(key).ifPresent(festival -> boxes(festival).forEach((mayor, box) -> {
            ICitizenData citizen = colony == null ? null : Citizens.of(colony, box.to());
            if (box.full()) {
                if (citizen == null || !over(key, festival) || !open(colony, festival, mayor, box, citizen, false)) {
                    back(key, colony, festival, mayor, box);
                }
            } else if (box.at() != null) {
                world.vanish(box.at());
            }
        }));
    }

    private void gone(IColony colony, String citizen) {
        ColonyKey key = ColonyKey.of(colony);
        last(key).ifPresent(festival -> boxes(festival).forEach((mayor, box) -> {
            if (box.to().equals(citizen)) {
                if (box.full()) {
                    back(key, colony, festival, mayor, box);
                } else {
                    keep(festival, mayor, null);
                    if (box.at() != null) {
                        world.vanish(box.at());
                    }
                }
            }
        }));
    }

    /**
     * Nobody will open it: the present goes to the mayor's hands, with a letter if they aren't in the game or have just died,
     * and if neither will do it lies where the box was.
     */
    private void back(ColonyKey key, IColony colony, Festival festival, UUID mayor, Box box) {
        forget(festival, mayor, box);
        world.vanish(box.at());
        ItemStack present = read(box);
        Inventory inventory = inventories.apply(mayor);
        if (!present.isEmpty() && inventory != null && !inventory.player.isDeadOrDying()) {
            celebrations.tell(mayor, words("back", box.name(), present.getHoverName()));
            HandOver.give(inventory.player, present);
            return;
        }
        // What can't be read now can't lie on the ground: a letter keeps it, whatever has become of the colony.
        boolean letter = present.isEmpty() || colony != null && Colonies.member(colony, mayor);
        if (letter && post.send(mayor, key, box.name(), box.present().toString())) {
            return;
        }
        if (present.isEmpty()) {
            HearthValley.LOGGER.warn("A present for {} can't be read, and no letter could take it back", box.name());
        } else {
            world.drop(box.at(), present);
        }
    }

    /** Nothing more to do with this box: its present goes to one of the two. */
    private void forget(Festival festival, UUID mayor, Box box) {
        keep(festival, mayor, null);
        visits.remove(box.id());
        unknown.remove(box.id());
    }

    /**
     * The colonist finds the present: the friendship and what they think of it come at once, and with the mayor by there is
     * something to see. False if the game doesn't know the thing now: then the present waits.
     */
    private boolean open(IColony colony, Festival festival, UUID mayor, Box box, ICitizenData citizen, boolean seen) {
        ItemStack present = read(box);
        if (present.isEmpty()) {
            unknown.add(box.id());
            return false;
        }
        forget(festival, mayor, box);
        Celebrations.Words guess = guess(citizen, mayor);
        Taste taste = gifts.found(citizen, mayor, present).orElse(null);
        String felt = taste == null ? "miss" : taste == Taste.NEUTRAL ? "fine" : taste.name().toLowerCase(java.util.Locale.ROOT);
        feed.add(ColonyKey.of(colony), "holiday." + FOUND, List.of(citizen), List.of());
        calendar.record(colony, HOLIDAY, FOUND, List.of(citizen.getName(), box.by(), present.getDescriptionId()));
        celebrations.tell(mayor, words("found." + felt, citizen.getName(), present.getHoverName()));
        if (!seen) {
            world.vanish(box.at());
            return true;
        }
        opening.add(box.id());
        world.show(box.at(), false);
        celebrations.unwrap(citizen, box.at().pos(), present, taste != null, () -> {
            opening.remove(box.id());
            world.vanish(box.at());
            celebrations.inTurn(List.of(new Celebrations.Words(citizen, "holiday.gift_exchange.found." + felt), guess));
        });
        return true;
    }

    /** Whom they think it is from: a mayor they like, or else the neighbor they get along with best. */
    private Celebrations.Words guess(ICitizenData citizen, UUID mayor) {
        if (friendship.rapport(citizen, mayor) >= THINKS_OF_MAYOR) {
            return new Celebrations.Words(citizen, "holiday.gift_exchange.guess.mayor");
        }
        return HolidayPeople.closest(bonds, citizen, HolidayPeople.ACQUAINTED).findFirst()
                .map(neighbor -> new Celebrations.Words(citizen, "holiday.gift_exchange.guess.neighbor", neighbor.getName()))
                .orElseGet(() -> new Celebrations.Words(citizen, "holiday.gift_exchange.guess.nobody"));
    }

    /** Three to think of: no attention from this mayor for the longest, the fewest friends, and one by chance. */
    private List<DayList.Listed> listed(IColony colony, Festival festival, UUID mayor) {
        return DayList.of(calendar, festival, mayor, colony, one -> !one.isChild(), () -> {
            List<ICitizenData> people = new ArrayList<>(colony.getCitizenManager().getCitizens().stream().filter(one -> !one.isChild()).toList());
            // Whoever is as good as another comes by chance.
            Collections.shuffle(people, Dice.random());
            List<DayList.Listed> listed = new ArrayList<>();
            first(people, Comparator.comparingLong(one -> friendship.lastContact(one, Set.of(mayor))), LONG, listed);
            first(people, Comparator.comparingLong(one -> bonds.relationsOf(one).values().stream().filter(rapport -> rapport >= Drift.FRIENDS).count()), FEW, listed);
            first(people, (one, other) -> 0, CHANCE, listed);
            return listed;
        });
    }

    private static void first(List<ICitizenData> people, Comparator<ICitizenData> by, String why, List<DayList.Listed> listed) {
        people.stream().min(by).ifPresent(one -> {
            people.remove(one);
            listed.add(new DayList.Listed(one, why));
        });
    }

    /** The one the mayor's box is for, then those to think of while a box can still be taken; see {@link ExchangeWords.Address} for the notes. */
    @Override
    public MayorBook.Festivity page(IColony colony, UUID player) {
        return today(ColonyKey.of(colony)).map(festival -> {
            if (!Colonies.mayors(colony).contains(player)) {
                return new MayorBook.Festivity("guest", List.of());
            }
            Box own = own(colony, festival, player);
            List<DayList.Listed> listed = listed(colony, festival, player);
            List<MayorBook.Somebody> people = new ArrayList<>();
            if (own != null) {
                ICitizenData citizen = Citizens.of(colony, own.to());
                String why = listed.stream().filter(one -> one.citizen().getId() == citizen.getId()).map(DayList.Listed::kind).findFirst().orElse(CHOSEN);
                people.add(own.at() == null ? somebody(citizen, why, true) : HolidayPeople.somebody(citizen,
                        ExchangeWords.note(why, true, "", own.at())));
            }
            if (own == null || !own.full()) {
                listed.stream().filter(one -> own == null || one.citizen().getId() != people.getFirst().citizenId())
                        .forEach(one -> people.add(somebody(one.citizen(), one.kind(), false)));
            }
            return new MayorBook.Festivity(own == null ? "choose" : own.full() ? "hidden" : own.at() != null ? "fill"
                    : hands.hold(player, own.id()) ? "carry" : "lost", people);
        }).orElseGet(() -> waiting(colony, player));
    }

    /** The day after: where the mayor's box waits for them; null once it is opened. */
    private MayorBook.Festivity waiting(IColony colony, UUID player) {
        ColonyKey key = ColonyKey.of(colony);
        return last(key).filter(festival -> calendar.data().clock(key).day == festival.day + 1).map(festival -> own(colony, festival, player)).filter(Box::full)
                .map(box -> new MayorBook.Festivity(ExchangeWords.OPENS, List.of(new MayorBook.Somebody(Citizens.of(colony, box.to()).getId(), box.name(),
                        ExchangeWords.note(CHOSEN, true, "", box.at()))))).orElse(null);
    }

    private static MayorBook.Somebody somebody(ICitizenData citizen, String why, boolean chosen) {
        Doorstep home = Doorstep.of(citizen);
        return HolidayPeople.somebody(citizen, ExchangeWords.note(why, chosen, home.place(),
                GlobalPos.of(citizen.getColony().getDimension(), home.at())));
    }

    @Override
    public List<String> told(IColony colony, UUID player) {
        String box = state(colony, player);
        return !box.isEmpty() ? List.of("your " + box) : today(ColonyKey.of(colony)).isPresent() ? List.of("you have no box yet") : List.of();
    }

    @Override
    public String state(IColony colony, UUID player) {
        ColonyKey key = ColonyKey.of(colony);
        return last(key).map(festival -> boxes(festival).get(player)).map(box -> "box for " + box.name()
                + (box.at() == null ? " taken" : " at " + box.at().pos().toShortString()) + (box.full() ? " with " + read(box) : "")
                + (box.full() && over(key, last(key).orElseThrow()) ? ", waits to be opened" + waits(colony, player, box) : "")).orElse("");
    }

    /** What keeps the box from being opened. */
    private String waits(IColony colony, UUID player, Box box) {
        ICitizenData citizen = Citizens.of(colony, box.to());
        return citizen == null ? "" : finders.stream().anyMatch(finder -> finder.box.equals(box.id())) ? ": they are on their way"
                : errand.held(citizen) ? ": they are at another box or a candle" : !able(colony, citizen) ? ": they are busy"
                : !celebrations.watches(player, colony, box.at().pos(), WAITS) ? ": you are away or busy" : ": they come once you have waited";
    }

    /** For {@code /hvdebug festival box}: the mayor takes one for the first on their list, or for the grown-up of that name. */
    public boolean take(IColony colony, ServerPlayer player, String name) {
        return today(ColonyKey.of(colony)).flatMap(festival -> name.isEmpty() ? listed(colony, festival, player.getUUID()).stream().map(DayList.Listed::citizen).findFirst()
                : colony.getCitizenManager().getCitizens().stream().filter(one -> one.getName().equalsIgnoreCase(name)).findFirst())
                .filter(one -> ask(colony, player, TAKE + one.getId())).isPresent();
    }

    /** For {@code /hvdebug festival unwrap}: the mayor's present is opened now, wherever the colonist is; whether there was one. */
    public boolean unwrap(IColony colony, UUID mayor) {
        Festival festival = last(ColonyKey.of(colony)).orElse(null);
        Box box = festival == null ? null : own(colony, festival, mayor);
        ICitizenData citizen = box == null ? null : Citizens.of(colony, box.to());
        if (citizen == null || !box.full() || !open(colony, festival, mayor, box, citizen, true)) {
            return false;
        }
        finders.removeIf(finder -> Citizens.key(finder.citizen).equals(box.to()));
        Finder finder = new Finder(citizen, mayor, box.id());
        finder.opened = true;
        finders.add(finder);
        errand.hold(citizen, true);
        return true;
    }
}
