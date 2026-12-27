package me.bytefox.hearthvalley.requests;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.LongSupplier;

import com.minecolonies.api.colony.ICitizenData;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.api.event.GiftGiven;
import me.bytefox.hearthvalley.api.event.GiftMissed;
import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.bonds.Drift;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.grief.Grief;
import me.bytefox.hearthvalley.village.Loneliness;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;

/**
 * "Check on Bert for me": done when its taker talks with the one it is about, in MineColonies' window or by any topic of
 * the talk menu, or gives them something. Those who need company most are asked about first, and nobody a player has had to do with today.
 */
public final class CheckOnErrand implements Errand {
    private static final String NAME = "name";

    private final Requests requests;
    private final RequestWorld world;
    private final FriendshipService friendship;
    private final Grief grief;
    private final Loneliness loneliness;
    private final ColonistBonds bonds;
    private final LongSupplier today;

    public CheckOnErrand(Requests requests, RequestWorld world, FriendshipService friendship, Grief grief, Loneliness loneliness,
                         ColonistBonds bonds, LongSupplier today, ModEvents events) {
        this.requests = requests;
        this.world = world;
        this.friendship = friendship;
        this.grief = grief;
        this.loneliness = loneliness;
        this.bonds = bonds;
        this.today = today;
        friendship.onTalk(this::met);
        // Whatever it was: they may not guess the taste, but they came.
        events.on(GiftGiven.class, gift -> met(gift.citizen(), gift.player()));
        events.on(GiftMissed.class, gift -> met(gift.citizen(), gift.player()));
    }

    @Override
    public String id() {
        return RequestKind.CHECK_ON.id();
    }

    @Override
    public Optional<RequestKind> kind() {
        return Optional.of(RequestKind.CHECK_ON);
    }

    @Override
    public boolean possible(ICitizenData author, Difficulty difficulty) {
        return !candidates(author).isEmpty();
    }

    @Override
    public void begin(ICitizenData author, Request request) {
        List<ICitizenData> candidates = new ArrayList<>(candidates(author));
        Collections.shuffle(candidates, Dice.random());
        ICitizenData chosen = Collections.min(candidates, Comparator.comparingInt(citizen -> turn(author, citizen)));
        request.data().putInt(CITIZEN, chosen.getId());
        request.data().putString(NAME, chosen.getName());
    }

    private List<ICitizenData> candidates(ICitizenData author) {
        List<Integer> asked = requests.in(ColonyKey.of(author.getColony())).stream()
                .filter(request -> request.kind().equals(id()) && request.state().open()).map(CheckOnErrand::citizen).toList();
        return author.getColony().getCitizenManager().getCitizens().stream()
                .filter(citizen -> citizen.getId() != author.getId() && !citizen.isChild() && !asked.contains(citizen.getId())
                        && friendship.lastContact(citizen) != today.getAsLong()).toList();
    }

    /** The lower, the sooner they are asked about. */
    private int turn(ICitizenData author, ICitizenData citizen) {
        if (!Citizens.fit(citizen)) {
            return 0;
        }
        var mourning = citizen.getCitizenMournHandler();
        if (grief.grieving(citizen) || mourning != null && mourning.isMourning()) {
            return 1;
        }
        if (loneliness.isLonely(citizen)) {
            return 2;
        }
        if (today.getAsLong() - friendship.lastContact(citizen) >= Loneliness.DAYS) {
            return 3;
        }
        return bonds.rapport(author, citizen) >= Drift.FRIENDS ? 4 : 5;
    }

    @Override
    public Optional<Need> need(Request request) {
        return Optional.of(Need.who(request.data().getString(NAME)));
    }

    /** Whether a saved request still says whom to see. */
    static boolean whole(CompoundTag data) {
        return data.contains(CITIZEN, Tag.TAG_INT);
    }

    @Override
    public List<CompoundTag> people(Request request) {
        return List.of(request.data());
    }

    @Override
    public Set<Integer> needed(Request request) {
        return Set.of(citizen(request));
    }

    @Override
    public Optional<Meeting> meeting(Request request, ICitizenData citizen) {
        return citizen.getId() == citizen(request) ? Optional.of(new Meeting("met." + id(), List.of(Answer.OK), true)) : Optional.empty();
    }

    /** Seeing them is enough. */
    @Override
    public Optional<Meeting> answered(Request request, ICitizenData citizen, ServerPlayer player, Answer answer) {
        requests.done(request);
        return Optional.empty();
    }

    /** By the talk menu or with a gift. Whoever sleeps is let sleep till the morning. */
    private void met(ICitizenData citizen, UUID player) {
        if (world.awake(citizen)) {
            requests.in(ColonyKey.of(citizen.getColony())).stream()
                    .filter(request -> request.kind().equals(id()) && request.isBy(player) && citizen(request) == citizen.getId())
                    .forEach(requests::done);
        }
    }

    @Override
    public Progress progress(Request request) {
        boolean done = request.state() == RequestState.DONE || request.state() == RequestState.HANDED_IN;
        return new Progress(List.of(new Progress.Person(citizen(request), request.data().getString(NAME), done, false)), 0, 0);
    }

    private static int citizen(Request request) {
        return request.data().getInt(CITIZEN);
    }
}
