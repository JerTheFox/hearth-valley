package me.bytefox.hearthvalley.requests;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.bonds.Drift;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.gifts.GiftService;
import me.bytefox.hearthvalley.gifts.Taste;
import me.bytefox.hearthvalley.grief.Grief;
import me.bytefox.hearthvalley.village.Loneliness;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * "Take this to Bert for me": the author gives a thing for one neighbor, or one each for three, and it changes hands in
 * their own windows. Any other of the kind does as well, so what is lost can be replaced. Whoever gives the request up gives
 * back what they still owe, or has failed it: nobody keeps the things for nothing.
 */
public final class DeliverErrand implements Errand {
    private static final int SEVERAL = 3;

    private static final String ITEM = "item";
    /** For each of them. */
    private static final String COUNT = "count";
    private static final String TO = "to";
    private static final String NAME = "name";
    private static final String DONE = "done";
    /** Dead or left after the player had the things for all. */
    private static final String GONE = "gone";

    private final Requests requests;
    private final Supplier<RequestThings> things;
    private final GiftService gifts;
    private final Grief grief;
    private final Loneliness loneliness;
    private final ColonistBonds bonds;

    public DeliverErrand(Requests requests, Supplier<RequestThings> things, GiftService gifts, Grief grief, Loneliness loneliness, ColonistBonds bonds) {
        this.requests = requests;
        this.things = things;
        this.gifts = gifts;
        this.grief = grief;
        this.loneliness = loneliness;
        this.bonds = bonds;
    }

    @Override
    public String id() {
        return RequestKind.DELIVER.id();
    }

    @Override
    public Optional<RequestKind> kind() {
        return Optional.of(RequestKind.DELIVER);
    }

    // What to whom

    /** A thing and those who would take it. */
    private record Choice(RequestThings.Thing thing, List<ICitizenData> to) {
    }

    @Override
    public boolean possible(ICitizenData author, Difficulty difficulty) {
        return !choices(author, difficulty).isEmpty();
    }

    @Override
    public void begin(ICitizenData author, Request request) {
        List<Choice> choices = choices(author, request.difficulty());
        Choice chosen = choices.get(Dice.random().nextInt(choices.size()));
        List<ICitizenData> to = new ArrayList<>(chosen.to);
        Collections.shuffle(to, Dice.random());
        request.data().putString(ITEM, chosen.thing.id());
        request.data().putInt(COUNT, chosen.thing.count());
        ListTag sides = new ListTag();
        to.stream().limit(people(request.difficulty())).forEach(citizen -> {
            CompoundTag side = new CompoundTag();
            side.putInt(CITIZEN, citizen.getId());
            side.putString(NAME, citizen.getName());
            sides.add(side);
        });
        request.data().put(TO, sides);
    }

    private static int people(Difficulty difficulty) {
        return difficulty == Difficulty.EASY ? 1 : SEVERAL;
    }

    private List<Choice> choices(ICitizenData author, Difficulty difficulty) {
        if (difficulty == Difficulty.HARD) {
            return List.of();
        }
        List<ICitizenData> neighbors = author.getColony().getCitizenManager().getCitizens().stream().filter(citizen -> careFor(author, citizen)).toList();
        return things.get().deliver().of(Citizens.jobOf(author)).stream().filter(thing -> thing.item().isPresent())
                .map(thing -> new Choice(thing, neighbors.stream()
                        .filter(citizen -> gifts.set(citizen).taste(thing.id()).filter(Taste.HATE::equals).isEmpty()).toList()))
                .filter(choice -> choice.to.size() >= people(difficulty)).toList();
    }

    /** Friends, and those who are ill, in mourning or lonely. */
    private boolean careFor(ICitizenData author, ICitizenData citizen) {
        if (citizen.getId() == author.getId() || citizen.isChild()) {
            return false;
        }
        var mourning = citizen.getCitizenMournHandler();
        return bonds.rapport(author, citizen) >= Drift.FRIENDS || !Citizens.fit(citizen) || grief.grieving(citizen)
                || mourning != null && mourning.isMourning() || loneliness.isLonely(citizen);
    }

    // What is asked

    @Override
    public Optional<Need> need(Request request) {
        List<CompoundTag> waiting = waiting(request);
        String names = waiting.stream().map(side -> side.getString(NAME)).collect(Collectors.joining(", "));
        ItemStack each = new ItemStack(item(request), count(request));
        return Optional.of(waiting.size() > 1 ? Need.toEach(names, count(request) * waiting.size(), each) : Need.to(names, each));
    }

    @Override
    public Set<Item> things(Request request) {
        return Set.of(item(request));
    }

    /** Whether a saved request still says what to take to whom. */
    static boolean whole(CompoundTag data) {
        ListTag to = data.getList(TO, Tag.TAG_COMPOUND);
        return !data.getString(ITEM).isEmpty() && data.getInt(COUNT) > 0 && !to.isEmpty()
                && to.stream().allMatch(side -> ((CompoundTag) side).contains(CITIZEN, Tag.TAG_INT));
    }

    @Override
    public List<CompoundTag> people(Request request) {
        return sides(request);
    }

    /** Who had theirs has a part in it again; the others do without who didn't. */
    @Override
    public void cameBack(Request request, int citizen) {
        sides(request).stream().filter(side -> side.getInt(CITIZEN) == citizen && side.getBoolean(DONE)).forEach(side -> side.remove(GONE));
    }

    @Override
    public Set<Integer> needed(Request request) {
        return living(request).stream().map(side -> side.getInt(CITIZEN)).collect(Collectors.toSet());
    }

    /** The others are enough, unless nobody had or will have anything. */
    @Override
    public boolean goesOnWithout(Request request, int citizen) {
        if (request.state() == RequestState.FREE) {
            // The player is to be given no more than the others are to have.
            request.data().getList(TO, Tag.TAG_COMPOUND).removeIf(side -> ((CompoundTag) side).getInt(CITIZEN) == citizen);
        } else {
            side(request, citizen).ifPresent(side -> side.putBoolean(GONE, true));
        }
        if (!waiting(request).isEmpty()) {
            return true;
        }
        if (sides(request).stream().noneMatch(side -> side.getBoolean(DONE))) {
            return false;
        }
        requests.done(request);
        return true;
    }

    @Override
    public Optional<String> over(Request request, IColony colony) {
        return item(request) == Items.AIR ? Optional.of(BringErrand.THING_GONE) : Optional.empty();
    }

    // What the player is given, and gives back

    @Override
    public Optional<String> refuses(Request request, ServerPlayer player) {
        return Pockets.room(player, item(request), owed(request)) ? Optional.empty() : Optional.of("no_room");
    }

    @Override
    public void taken(Request request, ServerPlayer player) {
        Pockets.give(player, item(request), owed(request));
    }

    /** Of what the player was given; things for those who are gone since are the author's too. */
    private static int owed(Request request) {
        return count(request) * (int) sides(request).stream().filter(side -> !side.getBoolean(DONE)).count();
    }

    /** One like the author's: theirs is new and has no enchantments. */
    private static boolean will(Request request, ItemStack stack) {
        return stack.is(item(request)) && !stack.isEnchanted() && !Pockets.worn(stack);
    }

    @Override
    public Bag bag(Request request, ServerPlayer player) {
        int owed = owed(request);
        int have = Math.min(owed, Pockets.count(player, stack -> will(request, stack)));
        return new Bag(have, false, have < owed);
    }

    @Override
    public boolean lends() {
        return true;
    }

    @Override
    public boolean givenUp(Request request, ServerPlayer player) {
        return Pockets.take(player, stack -> will(request, stack), owed(request));
    }

    // The talk with each

    @Override
    public Optional<Meeting> meeting(Request request, ICitizenData citizen) {
        return request.bag().have() < count(request) ? Optional.empty() : side(request, citizen.getId())
                .filter(DeliverErrand::waits).map(side -> Meeting.of("deliver.guess", Answer.HAND_OVER));
    }

    @Override
    public Optional<Meeting> answered(Request request, ICitizenData citizen, ServerPlayer player, Answer answer) {
        boolean given = Pockets.take(player, stack -> will(request, stack), count(request));
        if (given) {
            side(request, citizen.getId()).orElseThrow().putBoolean(DONE, true);
        }
        requests.look(request, player);
        if (given && waiting(request).isEmpty()) {
            requests.done(request);
        } else {
            requests.changed(request);
        }
        return given ? Optional.of(Meeting.of("deliver.received", Answer.WELCOME)) : Optional.empty();
    }

    @Override
    public Progress progress(Request request) {
        int count = count(request) * waiting(request).size();
        int have = request.state() == RequestState.TAKEN ? Math.min(count, request.bag().have()) : 0;
        return new Progress(living(request).stream().map(side -> new Progress.Person(side.getInt(CITIZEN), side.getString(NAME), side.getBoolean(DONE), false))
                .toList(), 0, 0, Optional.of(new Progress.Goods(item(request), have, count)));
    }

    private static boolean waits(CompoundTag side) {
        return !side.getBoolean(DONE) && !side.getBoolean(GONE);
    }

    /** Those who are still to be given theirs. */
    private static List<CompoundTag> waiting(Request request) {
        return sides(request).stream().filter(DeliverErrand::waits).toList();
    }

    private static List<CompoundTag> living(Request request) {
        return sides(request).stream().filter(side -> !side.getBoolean(GONE)).toList();
    }

    private static Optional<CompoundTag> side(Request request, int citizen) {
        return living(request).stream().filter(side -> side.getInt(CITIZEN) == citizen).findFirst();
    }

    /** The saved ones themselves: what is written into them stays. */
    private static List<CompoundTag> sides(Request request) {
        return request.data().getList(TO, Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast).toList();
    }

    private static Item item(Request request) {
        return RequestThings.item(request.data().getString(ITEM)).orElse(Items.AIR);
    }

    private static int count(Request request) {
        return request.data().getInt(COUNT);
    }
}
