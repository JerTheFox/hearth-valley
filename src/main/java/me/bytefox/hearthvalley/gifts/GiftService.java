package me.bytefox.hearthvalley.gifts;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.afterlife.Afterlife;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.GiftGiven;
import me.bytefox.hearthvalley.api.event.GiftMissed;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.personality.PersonalityService;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;

/**
 * Gifts: a player gives a colonist something, the colonist takes it by their tastes, the player learns what they think
 * of each thing, and the friendship moves, for at most {@link #COUNTED_A_WEEK} gifts in {@link #WEEK_DAYS} days, on
 * different days and not the same thing twice, so gifts can't be farmed. Server thread only.
 */
public final class GiftService {
    /** Gifts that count toward a colonist's friendship with a player in a week, as in Stardew Valley. */
    public static final int COUNTED_A_WEEK = 2;
    public static final int WEEK_DAYS = 7;
    /** Game days from one thing they can't stand to the next they tell the same player. */
    static final int DISLIKE_EVERY_DAYS = 3;
    /** What a holiday's treat adds to a gift that isn't disliked, whatever the colonist's own taste. */
    static final int TREAT = 2;
    /** The most a birthday gift warms. */
    static final int BIRTHDAY_MOST = 12;

    /** Today's holiday's treats. */
    public interface Treats {
        Treats NONE = new Treats() {
            @Override
            public boolean favoured(ICitizenData citizen, UUID player, ItemStack stack) {
                return false;
            }

            @Override
            public void given(ICitizenData citizen, UUID player) {
            }
        };

        /** Whether the gift is a treat for the colonist from this player: each has so many to bring that day. */
        boolean favoured(ICitizenData citizen, UUID player, ItemStack stack);

        /** The player brought the colonist a treat and it counted. */
        void given(ICitizenData citizen, UUID player);
    }

    private final Supplier<GiftTastes> tastes;
    private final LongSupplier today;
    private final PersonalityService personalities;
    private final FriendshipService friendship;
    private final ModEvents events;
    private GiftData data = new GiftData();
    /** Whether today is the colonist's birthday; set by the mod when it starts. */
    private java.util.function.Predicate<ICitizenData> birthday = citizen -> false;
    private Treats treats = Treats.NONE;
    /** How many times a birthday gift warms the friendship. */
    private java.util.function.IntSupplier birthdayTimes = () -> 2;

    public GiftService(Supplier<GiftTastes> tastes, LongSupplier today, PersonalityService personalities,
                       FriendshipService friendship, ModEvents events, Afterlife afterlife) {
        this.tastes = tastes;
        this.today = today;
        this.personalities = personalities;
        this.friendship = friendship;
        this.events = events;
        events.on(CitizenCameBack.class, back -> data.move(back.before(), back.after()));
        afterlife.onForget(citizen -> data.removeIf(citizen));
        afterlife.onPark((from, to) -> data.move(from, to));
    }

    /**
     * What makes a gift special today: on the colonist's birthday the first gift from each player counts whatever was
     * given that week and warms {@code times} as much, {@link #BIRTHDAY_MOST} at most; on a holiday its favourites are a
     * treat, {@link #TREAT} more than the colonist's own taste, and what they dislike offends nobody that day.
     */
    public void occasions(java.util.function.Predicate<ICitizenData> birthday, Treats treats,
                          java.util.function.IntSupplier times) {
        this.birthday = birthday;
        this.treats = treats;
        this.birthdayTimes = times;
    }

    /** The world's gifts, once the server has loaded it. */
    public void attach(GiftData data) {
        this.data = data;
    }

    /**
     * The player gave the colonist these things in the gift window, by how many of each. What is in the colonist's set
     * of tastes they keep (item id to count), and the player learns what they think of it. What isn't, but is loved or
     * liked by their trade or character, will do: a fair guess. Anything else means nothing to them: a miss,
     * remembered, given back by the window, and it uses up one of the week's gifts all the same. A cake on their
     * birthday is liked at least.
     */
    public Map<String, Integer> gave(ICitizenData citizen, UUID player, Map<ItemStack, Integer> given) {
        if (given.isEmpty()) {
            return Map.of();
        }
        GiftSet set = set(citizen);
        String key = Citizens.key(citizen, player);
        boolean birthdayWaits = birthdayGiftWaits(citizen, key);
        Map<String, Integer> kept = new java.util.HashMap<>();
        List<Taste> tastes = new ArrayList<>();
        List<Integer> warmth = new ArrayList<>();
        List<String> missed = new ArrayList<>();
        boolean treat = false;
        boolean again = false;
        for (Map.Entry<ItemStack, Integer> item : given.entrySet()) {
            String id = BuiltInRegistries.ITEM.getKey(item.getKey().getItem()).toString();
            java.util.Optional<Taste> taste = set.taste(id);
            boolean favourite = treats.favoured(citizen, player, item.getKey());
            boolean guess = taste.isEmpty() && fits(citizen, id);
            boolean cake = birthdayWaits && this.tastes.get().forBirthday(id);
            if (taste.isEmpty() && !favourite && !guess && !cake) {
                missed.add(id);
                continue;
            }
            if (guess) {
                // Not a taste of theirs, so not learned as one: remembered as brought, and it fits for as long as their lists say.
                data.miss(key, id);
            }
            // A treat is welcome on the day even if it's outside their set or they dislike it: they take it as fine.
            // The player learns what the set says.
            treat |= favourite;
            again |= givenLately(key, id);
            kept.merge(id, item.getValue(), Integer::sum);
            Taste felt = taste.filter(own -> !favourite || own.warmth() >= 0).orElse(Taste.NEUTRAL);
            int warms = guess || taste.isPresent() && felt == taste.get() ? felt.warmth() : 0;
            if (cake && felt.warmth() < Taste.LIKE.warmth()) {
                felt = Taste.LIKE;
                warms = felt.warmth();
            }
            tastes.add(felt);
            warmth.add(warms);
            taste.ifPresent(own -> learn(citizen, player, key, id, own));
        }
        // The first gift on the colonist's birthday counts whatever was given this week, and twice as much.
        boolean birthdayGift = !tastes.isEmpty() && birthdayWaits;
        if (birthdayGift) {
            data.birthdayGift(key, today.getAsLong());
        }
        boolean counted = birthdayGift || !again && count(key);
        if (tastes.isEmpty()) {
            missed.forEach(id -> data.miss(key, id));
            events.post(new GiftMissed(citizen, player, counted));
            return Map.of();
        }
        Taste taste = best(tastes);
        if (counted) {
            long day = today.getAsLong();
            kept.keySet().forEach(id -> data.given(key, id, day, day - WEEK_DAYS + 1));
            int warms = warmth.get(tastes.indexOf(taste)) * (birthdayGift ? birthdayTimes.getAsInt() : 1);
            if (treat) {
                warms += TREAT;
                treats.given(citizen, player);
            }
            friendship.change(citizen, player, birthdayGift ? Math.min(BIRTHDAY_MOST, warms) : warms);
        }
        events.post(new GiftGiven(citizen, player, taste, counted, !counted, birthdayGift));
        return kept;
    }

    /**
     * The colonist finds something the player left for them unseen. It warms by their taste and never offends, takes none of
     * the week's gifts and isn't doubled on a birthday; the player learns what they think of it. Empty if it isn't to their
     * taste; a fair guess, as in {@link #gave}, is neither loved nor liked.
     */
    public java.util.Optional<Taste> found(ICitizenData citizen, UUID player, ItemStack stack) {
        String key = Citizens.key(citizen, player);
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        java.util.Optional<Taste> taste = set(citizen).taste(id);
        taste.ifPresentOrElse(own -> learn(citizen, player, key, id, own), () -> data.miss(key, id));
        java.util.Optional<Taste> felt = taste.isEmpty() && fits(citizen, id) ? java.util.Optional.of(Taste.NEUTRAL) : taste.filter(own -> own.warmth() > 0);
        felt.ifPresent(own -> friendship.change(citizen, player, own.warmth()));
        return felt;
    }

    /** The player learns what the colonist thinks of the item; the first time is news for their book. */
    private void learn(ICitizenData citizen, UUID player, String key, String id, Taste taste) {
        boolean first = !data.known(key).containsKey(id);
        data.learn(key, id, taste);
        if (first) {
            events.post(new me.bytefox.hearthvalley.api.event.TasteLearned(citizen, player, id, taste));
        }
    }

    /** A gift of several things counts by the best of them; with nothing liked, by the worst. */
    private static Taste best(List<Taste> tastes) {
        for (Taste taste : List.of(Taste.LOVE, Taste.LIKE, Taste.HATE, Taste.DISLIKE)) {
            if (tastes.contains(taste)) {
                return taste;
            }
        }
        return Taste.NEUTRAL;
    }

    /**
     * The colonist's set of tastes. Made once and kept with the world, so a changed tastes file or a new mod doesn't
     * reshuffle anyone already living: a new job brings a new job's half, growing up a grown-up's own half (a child has
     * a child's tastes), and a thing the game no longer has gives way to another for good. What the player learned stays
     * known wherever the item is still in the set.
     */
    public GiftSet set(ICitizenData citizen) {
        GiftData.Kept kept = kept(citizen);
        return GiftTastes.join(kept.own(), kept.work());
    }

    private GiftData.Kept kept(ICitizenData citizen) {
        String job = citizen.getJob() == null ? "" : citizen.getJob().getJobRegistryEntry().getKey().getPath();
        String character = citizen.isChild() ? "child" : personalities.archetype(citizen).id();
        String key = Citizens.key(citizen);
        GiftData.Kept kept = data.kept(key);
        // Before a new job or growing up is looked at: both build on what is kept.
        if (kept != null && !tastes.get().empty() && !java.util.stream.Stream.of(kept.own(), kept.work())
                .flatMap(half -> half.values().stream()).flatMap(List::stream).allMatch(GiftTastes::exists)) {
            GiftData.Kept mended = tastes.get().mend(kept, Citizens.seed(key));
            data.mend(key, kept, mended);
            kept = mended;
        }
        if (kept == null || !kept.character().equals(character) || !kept.job().equals(job)) {
            GiftTastes table = tastes.get();
            String seed = Citizens.seed(key);
            // Growing up changes everything of their own but the odd love.
            var own = kept == null ? table.own(character, seed) : kept.character().equals(character) ? kept.own()
                    : table.own(character, seed, table.oddLoveIn(kept.own()));
            kept = new GiftData.Kept(character, job, own, table.work(job, seed, own));
            if (!kept.own().values().stream().allMatch(List::isEmpty) || !kept.work().values().stream().allMatch(List::isEmpty)) {
                data.keep(key, kept);
            }
        }
        return kept;
    }

    /** Whether their trade or character would love or like the item, in their set or not. */
    private boolean fits(ICitizenData citizen, String id) {
        GiftData.Kept kept = kept(citizen);
        return tastes.get().fits(kept.job(), kept.character(), id);
    }

    /** What the player knows of an item for the colonist: a taste they learned, a miss, or nothing yet. */
    public Hint hint(ICitizenData citizen, UUID player, ItemStack item) {
        String itemId = BuiltInRegistries.ITEM.getKey(item.getItem()).toString();
        String key = Citizens.key(citizen, player);
        if (givenLately(key, itemId) && !birthdayGiftWaits(citizen, key)) {
            return Hint.AGAIN;
        }
        if (tastes.get().forBirthday(itemId) && birthdayGiftWaits(citizen, key)) {
            return Hint.BIRTHDAY_CAKE;
        }
        java.util.Optional<Taste> now = set(citizen).taste(itemId);
        // A holiday's treat is welcome today, whatever they think of it on other days.
        if (treats.favoured(citizen, player, item)) {
            return Hint.FAVOURED;
        }
        if (now.isEmpty()) {
            // Brought before: a fair guess will do again, anything else is no use.
            return !data.missed(key).contains(itemId) ? Hint.UNKNOWN : fits(citizen, itemId) ? Hint.NEUTRAL : Hint.MISSED;
        }
        // A miss of old says nothing of a taste they have now, and the player hears of it only from a gift or a talk.
        return data.known(key).containsKey(itemId) ? Hint.valueOf(now.get().name()) : Hint.UNKNOWN;
    }

    /** What the player knows of an item, for the gift window: a taste, a miss (no use giving), or nothing. */
    public enum Hint {
        UNKNOWN, LOVE, LIKE, NEUTRAL, DISLIKE, HATE, MISSED,
        /** One of today's holiday's treats: welcome today. */
        FAVOURED,
        /** Given already this week: no use giving it again. */
        AGAIN,
        /** A cake on their birthday: anyone is glad of it. */
        BIRTHDAY_CAKE
    }

    /** Something the colonist told the player of, and what they think of it. */
    public record Told(ItemStack item, Taste taste) {
    }

    /**
     * The colonist tells the player one thing they love or like that the player doesn't know yet, in the order
     * of {@link #likes}, and the player learns it; empty when the player knows them all.
     */
    public java.util.Optional<Told> tellLike(ICitizenData citizen, UUID player) {
        return tell(citizen, player, likes(citizen));
    }

    /** The first of these the player doesn't know yet, told and learned. */
    private java.util.Optional<Told> tell(ICitizenData citizen, UUID player, List<Told> things) {
        String key = Citizens.key(citizen, player);
        Map<String, Taste> known = data.known(key);
        for (Told told : things) {
            String id = BuiltInRegistries.ITEM.getKey(told.item().getItem()).toString();
            if (!known.containsKey(id)) {
                learn(citizen, player, key, id, told.taste());
                return java.util.Optional.of(told);
            }
        }
        return java.util.Optional.empty();
    }

    /** The colonist's odd love, picked for them alone; empty if they have none. */
    public ItemStack oddLove(ICitizenData citizen) {
        net.minecraft.resources.ResourceLocation id = net.minecraft.resources.ResourceLocation.tryParse(oddLoveId(citizen));
        return id == null ? ItemStack.EMPTY : BuiltInRegistries.ITEM.getOptional(id).map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    private String oddLoveId(ICitizenData citizen) {
        return tastes.get().oddLoveIn(kept(citizen).own());
    }

    /**
     * What the colonist would tell they love or like, in the order they'd tell it. First what says who they are: a like
     * of their character, a love of their trade, a love of their character; then the rest they like, what everyone has a
     * word on (a cake), and their odd love last, for close friends. A thing the game no longer has is left out.
     */
    public List<Told> likes(ICitizenData citizen) {
        GiftTastes table = tastes.get();
        GiftData.Kept kept = kept(citizen);
        String oddId = oddLoveId(citizen);
        List<String> ownLikes = kept.own().getOrDefault(Taste.LIKE, List.of()).stream().filter(id -> !table.always(id)).toList();
        List<Told> likes = new ArrayList<>();
        ownLikes.stream().limit(1).forEach(id -> put(likes, id, Taste.LIKE));
        for (var half : List.of(kept.work(), kept.own())) {
            half.getOrDefault(Taste.LOVE, List.of()).stream().filter(id -> !id.equals(oddId) && !table.always(id)).forEach(id -> put(likes, id, Taste.LOVE));
        }
        ownLikes.stream().skip(1).forEach(id -> put(likes, id, Taste.LIKE));
        kept.work().getOrDefault(Taste.LIKE, List.of()).forEach(id -> put(likes, id, Taste.LIKE));
        for (Taste taste : List.of(Taste.LIKE, Taste.LOVE)) {
            kept.own().getOrDefault(taste, List.of()).stream().filter(table::always).forEach(id -> put(likes, id, taste));
        }
        put(likes, oddId, Taste.LOVE);
        return likes;
    }

    private static void put(List<Told> things, String id, Taste taste) {
        net.minecraft.resources.ResourceLocation location = net.minecraft.resources.ResourceLocation.tryParse(id);
        if (location != null) {
            BuiltInRegistries.ITEM.getOptional(location).ifPresent(item -> things.add(new Told(new ItemStack(item), taste)));
        }
    }

    /** Game days until the colonist would tell the player another thing they can't stand; 0 when they would now. */
    public long nextDislikeIn(ICitizenData citizen, UUID player) {
        long day = today.getAsLong();
        Long at = data.dislikeTold(Citizens.key(citizen, player));
        return at == null || at > day ? 0 : Math.max(0, at + DISLIKE_EVERY_DAYS - day);
    }

    /**
     * The colonist tells the player one thing they hate or, after those, dislike that the player doesn't know yet, and
     * the player learns it; empty when they know them all or heard one in the last {@link #DISLIKE_EVERY_DAYS} days.
     */
    public java.util.Optional<Told> tellDislike(ICitizenData citizen, UUID player) {
        if (nextDislikeIn(citizen, player) > 0) {
            return java.util.Optional.empty();
        }
        GiftSet set = set(citizen);
        List<Told> things = new ArrayList<>();
        for (Taste taste : List.of(Taste.HATE, Taste.DISLIKE)) {
            set.of(taste).forEach(id -> put(things, id, taste));
        }
        java.util.Optional<Told> told = tell(citizen, player, things);
        told.ifPresent(one -> data.dislikeTold(Citizens.key(citizen, player), today.getAsLong()));
        return told;
    }

    /** The week's counted gifts, the misses and the wait for the next dislike are forgotten with the player (a debug command). */
    public void resetWeek(ICitizenData citizen, UUID player) {
        data.forgetCounted(Citizens.key(citizen, player));
        data.forgetMissed(Citizens.key(citizen, player));
        data.forgetDislikeTold(Citizens.key(citizen, player));
    }

    /** What the player brought that isn't in the colonist's set: a miss or a fair guess (a debug command). */
    public java.util.Set<String> missed(ICitizenData citizen, UUID player) {
        return data.missed(Citizens.key(citizen, player));
    }

    /** What the colonist thinks of an item now, by their set today; empty if it means nothing to them. */
    public java.util.Optional<Taste> tasteNow(ICitizenData citizen, String itemId) {
        return set(citizen).taste(itemId);
    }

    /** What the player has learned of the colonist's tastes: item id to taste. */
    public Map<String, Taste> known(ICitizenData citizen, UUID player) {
        // The set first: what was known of a thing that gave way to another there is forgotten.
        kept(citizen);
        return data.known(Citizens.key(citizen, player));
    }

    /** Whether the player knows what any colonist who is remembered thinks of anything. */
    public boolean everLearned(UUID player) {
        return data.learned(player);
    }

    /** Whether the player gave a colonist something they love, as far as the last gifts are kept: about a week. */
    public boolean latelyLoved(UUID player) {
        return data.gaveLoved(player);
    }

    /** How many of the player's gifts to the colonist counted in the last week. */
    public int countedThisWeek(ICitizenData citizen, UUID player) {
        long day = today.getAsLong();
        return (int) data.counted(Citizens.key(citizen, player)).stream().filter(at -> day - at < WEEK_DAYS && at <= day).count();
    }

    /** Whether it's the colonist's birthday and the player hasn't given their birthday gift yet. */
    public boolean birthdayGiftWaits(ICitizenData citizen, UUID player) {
        return birthdayGiftWaits(citizen, Citizens.key(citizen, player));
    }

    private boolean birthdayGiftWaits(ICitizenData citizen, String key) {
        return birthday.test(citizen) && !Long.valueOf(today.getAsLong()).equals(data.birthdayGift(key));
    }

    /** Game days until a gift from the player counts with the colonist again: 0 when one counts now, a birthday gift too. */
    public long nextGiftIn(ICitizenData citizen, UUID player) {
        if (birthdayGiftWaits(citizen, Citizens.key(citizen, player))) {
            return 0;
        }
        long day = today.getAsLong();
        List<Long> days = data.counted(Citizens.key(citizen, player)).stream()
                .filter(at -> day - at < WEEK_DAYS && at <= day).sorted().toList();
        return days.size() >= COUNTED_A_WEEK ? days.get(0) + WEEK_DAYS - day : days.contains(day) ? 1 : 0;
    }

    /** Whether the player gave the colonist this very thing in the last week. */
    private boolean givenLately(String key, String item) {
        long day = today.getAsLong();
        Long at = data.given(key, item);
        return at != null && at <= day && day - at < WEEK_DAYS;
    }

    private boolean count(String key) {
        long day = today.getAsLong();
        List<Long> days = data.counted(key);
        days.removeIf(at -> day - at >= WEEK_DAYS || at > day);
        if (days.size() >= COUNTED_A_WEEK || days.contains(day)) {
            return false;
        }
        days.add(day);
        data.setDirty();
        return true;
    }
}
