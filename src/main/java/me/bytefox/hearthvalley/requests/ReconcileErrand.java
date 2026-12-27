package me.bytefox.hearthvalley.requests;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.bonds.Drift;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.personality.PersonalityService;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;

/**
 * "Help us make up": one of two grown-ups at odds asks, or a friend of both. Its taker talks with each of the two in the
 * way that suits their character; after a wrong one that way is closed, and that colonist talks of it again tomorrow. The
 * third mistake with the two of them together fails it.
 */
public final class ReconcileErrand implements Errand {
    /** They made up without the player. */
    public static final String MADE_UP = "made_up";
    static final int MISTAKES = 3;
    /** How much closer the two come, and how cold they can be after it: as with the Flower Festival's bouquet. */
    static final int CLOSER = 10;
    static final int PEACE = -20;

    private static final String SIDES = "sides";
    private static final String NAME = "name";
    private static final String DONE = "done";
    /** The day they were last talked with in a wrong way. */
    private static final String TRIED = "tried";
    private static final String WRONG = "wrong";
    private static final String MADE = "mistakes";

    private final Requests requests;
    private final Supplier<RequestTable> table;
    private final PersonalityService personalities;
    private final ColonistBonds bonds;
    private final LongSupplier today;

    public ReconcileErrand(Requests requests, Supplier<RequestTable> table, PersonalityService personalities, ColonistBonds bonds,
                           LongSupplier today) {
        this.requests = requests;
        this.table = table;
        this.personalities = personalities;
        this.bonds = bonds;
        this.today = today;
    }

    @Override
    public String id() {
        return RequestKind.RECONCILE.id();
    }

    @Override
    public Optional<RequestKind> kind() {
        return Optional.of(RequestKind.RECONCILE);
    }

    // Who with whom

    private record Quarrel(ICitizenData first, ICitizenData second) {
        Set<Integer> ids() {
            return Set.of(first.getId(), second.getId());
        }
    }

    @Override
    public boolean possible(ICitizenData author, Difficulty difficulty) {
        return !quarrels(author).isEmpty();
    }

    @Override
    public void begin(ICitizenData author, Request request) {
        List<Quarrel> quarrels = quarrels(author);
        Quarrel chosen = quarrels.get(Dice.random().nextInt(quarrels.size()));
        ListTag sides = new ListTag();
        for (ICitizenData citizen : List.of(chosen.first, chosen.second)) {
            CompoundTag side = new CompoundTag();
            side.putInt(CITIZEN, citizen.getId());
            side.putString(NAME, citizen.getName());
            sides.add(side);
        }
        request.data().put(SIDES, sides);
    }

    /** The colonist's own quarrels and those between two of their friends, but for those somebody asks about already. */
    private List<Quarrel> quarrels(ICitizenData author) {
        List<Quarrel> quarrels = new ArrayList<>();
        List<ICitizenData> friends = new ArrayList<>();
        for (Map.Entry<Integer, Integer> relation : bonds.relationsOf(author).entrySet()) {
            ICitizenData other = author.getColony().getCitizenManager().getCivilian(relation.getKey());
            if (other == null || other.isChild()) {
                continue;
            }
            if (atOdds(relation.getValue())) {
                quarrels.add(new Quarrel(author, other));
            } else if (relation.getValue() >= Drift.FRIENDS) {
                friends.add(other);
            }
        }
        for (int i = 0; i < friends.size(); i++) {
            for (int j = i + 1; j < friends.size(); j++) {
                if (atOdds(bonds.rapport(friends.get(i), friends.get(j)))) {
                    quarrels.add(new Quarrel(friends.get(i), friends.get(j)));
                }
            }
        }
        Set<Set<Integer>> asked = requests.in(ColonyKey.of(author.getColony())).stream()
                .filter(request -> request.kind().equals(id()) && request.state().open())
                .map(request -> sides(request).stream().map(side -> side.getInt(CITIZEN)).collect(Collectors.toSet())).collect(Collectors.toSet());
        quarrels.removeIf(quarrel -> asked.contains(quarrel.ids()));
        return quarrels;
    }

    private static boolean atOdds(int rapport) {
        return rapport <= -Drift.FRIENDS;
    }

    // What is asked

    @Override
    public String topic(Request request) {
        return own(request) ? id() : id() + ".friend";
    }

    /** Whether the author is one of the two. */
    private static boolean own(Request request) {
        return sides(request).stream().anyMatch(side -> request.isOf(side.getInt(CITIZEN)));
    }

    @Override
    public Optional<Need> need(Request request) {
        List<String> names = sides(request).stream().filter(side -> !request.isOf(side.getInt(CITIZEN))).map(side -> side.getString(NAME)).toList();
        return Optional.of(own(request) ? Need.with(names.getFirst()) : Need.who(String.join(", ", names)));
    }

    /** Whether a saved request still says who is at odds. */
    static boolean whole(CompoundTag data) {
        ListTag sides = data.getList(SIDES, Tag.TAG_COMPOUND);
        return sides.size() == 2 && sides.stream().allMatch(side -> ((CompoundTag) side).contains(CITIZEN, Tag.TAG_INT));
    }

    @Override
    public List<CompoundTag> people(Request request) {
        return sides(request);
    }

    @Override
    public Set<Integer> needed(Request request) {
        return sides(request).stream().map(side -> side.getInt(CITIZEN)).filter(citizen -> !request.isOf(citizen)).collect(Collectors.toSet());
    }

    @Override
    public Optional<String> over(Request request, IColony colony) {
        List<ICitizenData> two = two(request, colony);
        return two.size() == 2 && !atOdds(bonds.rapport(two.getFirst(), two.getLast())) ? Optional.of(MADE_UP) : Optional.empty();
    }

    private static List<ICitizenData> two(Request request, IColony colony) {
        List<ICitizenData> two = new ArrayList<>();
        for (CompoundTag side : sides(request)) {
            ICitizenData citizen = colony.getCitizenManager().getCivilian(side.getInt(CITIZEN));
            if (citizen != null) {
                two.add(citizen);
            }
        }
        return two;
    }

    // The talk with each

    @Override
    public Optional<Meeting> meeting(Request request, ICitizenData citizen) {
        return side(request, citizen).filter(side -> !side.getBoolean(DONE) && !waits(side)).map(side -> {
            List<Answer> left = new ArrayList<>();
            for (Approach approach : Approach.values()) {
                if (!tried(side, approach)) {
                    left.add(approach.answer());
                }
            }
            return new Meeting(side.contains(TRIED) ? "reconcile.again" : "reconcile.start", List.copyOf(left), false);
        });
    }

    @Override
    public Optional<Meeting> answered(Request request, ICitizenData citizen, ServerPlayer player, Answer answer) {
        CompoundTag side = side(request, citizen).orElseThrow();
        Approach approach = Arrays.stream(Approach.values()).filter(one -> one.answer() == answer).findFirst().orElseThrow();
        return Optional.of(table.get().approach(personalities.archetype(citizen)) == approach ? right(request, side, citizen, player)
                : wrong(request, side, citizen, approach));
    }

    private Meeting right(Request request, CompoundTag side, ICitizenData citizen, ServerPlayer player) {
        side.putBoolean(DONE, true);
        if (!sides(request).stream().allMatch(one -> one.getBoolean(DONE))) {
            requests.changed(request);
            return Meeting.of("reconcile.right", Answer.OK);
        }
        requests.done(request);
        List<ICitizenData> two = two(request, citizen.getColony());
        if (two.size() == 2) {
            int before = bonds.rapport(two.getFirst(), two.getLast());
            bonds.nudge(two.getFirst(), two.getLast(), Math.max(before + CLOSER, PEACE) - before);
        }
        if (!request.isOf(citizen.getId())) {
            return Meeting.of("reconcile.right", Answer.OK);
        }
        // Its taker is with the author already.
        requests.handIn(request, player);
        return Meeting.of("thanks." + topic(request), Answer.WELCOME);
    }

    private Meeting wrong(Request request, CompoundTag side, ICitizenData citizen, Approach approach) {
        ListTag wrong = side.getList(WRONG, Tag.TAG_STRING);
        wrong.add(StringTag.valueOf(approach.id()));
        side.put(WRONG, wrong);
        side.putLong(TRIED, today.getAsLong());
        int mistakes = request.data().getInt(MADE) + 1;
        request.data().putInt(MADE, mistakes);
        if (mistakes < MISTAKES) {
            requests.changed(request);
            return Meeting.of("reconcile.wrong." + approach.id(), Answer.TOMORROW);
        }
        if (!request.isOf(citizen.getId())) {
            requests.fail(request);
            // Not the words of a wrong answer: they put it off till tomorrow.
            return Meeting.of("reconcile.last", Answer.OK);
        }
        requests.failInPerson(request);
        return Meeting.of("failed", Answer.OK);
    }

    private boolean waits(CompoundTag side) {
        return side.contains(TRIED) && side.getLong(TRIED) == today.getAsLong();
    }

    private static boolean tried(CompoundTag side, Approach approach) {
        return side.getList(WRONG, Tag.TAG_STRING).stream().anyMatch(one -> one.getAsString().equals(approach.id()));
    }

    private static Optional<CompoundTag> side(Request request, ICitizenData citizen) {
        return sides(request).stream().filter(side -> side.getInt(CITIZEN) == citizen.getId()).findFirst();
    }

    /** The saved ones themselves: what is written into them stays. */
    private static List<CompoundTag> sides(Request request) {
        return request.data().getList(SIDES, Tag.TAG_COMPOUND).stream().map(CompoundTag.class::cast).toList();
    }

    @Override
    public Progress progress(Request request) {
        return new Progress(sides(request).stream().map(side -> new Progress.Person(side.getInt(CITIZEN), side.getString(NAME),
                side.getBoolean(DONE), !side.getBoolean(DONE) && waits(side))).toList(), request.data().getInt(MADE), MISTAKES);
    }
}
