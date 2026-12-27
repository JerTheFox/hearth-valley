package me.bytefox.hearthvalley.memory;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.LongSupplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.afterlife.Afterlife;
import me.bytefox.hearthvalley.api.event.CitizenCameBack;
import me.bytefox.hearthvalley.api.event.RequestHandedIn;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.memory.HelpMemoryData.Memory;
import me.bytefox.hearthvalley.requests.Errand;
import me.bytefox.hearthvalley.requests.Request;
import me.bytefox.hearthvalley.requests.RequestKind;
import me.bytefox.hearthvalley.requests.Requests;

/**
 * Colonists remember a player's help: for each kind of request a count that grows with every one handed in, for the author and
 * everybody it was about, and fades with time. The higher it is, the oftener they greet the player with it. Server thread only.
 */
public final class HelpMemory {
    /** As well as they can remember one kind. */
    public static final int MOST = 3;
    /** Days that take one off. */
    public static final int FADES = 14;
    /** The chance that the first talk of a day opens with it, for each point of the best remembered kind. */
    public static final double CHANCE = 0.1;
    /** Days a colonist doesn't bring up any help to the player again: they have but one line for each kind. */
    public static final int QUIET_DAYS = 7;

    private final Requests requests;
    private final LongSupplier today;
    private HelpMemoryData data = new HelpMemoryData();

    public HelpMemory(Requests requests, LongSupplier today, ModEvents events, Afterlife afterlife) {
        this.requests = requests;
        this.today = today;
        events.on(RequestHandedIn.class, this::helped);
        events.on(CitizenCameBack.class, back -> data.move(back.before(), back.after()));
        afterlife.onPark((from, to) -> data.move(from, to));
        // A deleted colony's people are among those gone for good.
        afterlife.onForget(gone -> data.forget(gone));
    }

    public void attach(HelpMemoryData data) {
        this.data = data;
    }

    public void newDay() {
        data.fade(today.getAsLong());
    }

    // What there is to remember

    private void helped(RequestHandedIn done) {
        Request request = requests.get(done.request());
        Errand errand = request == null ? null : requests.errand(request);
        RequestKind kind = errand == null ? null : errand.kind().orElse(null);
        if (kind == null) {
            return;
        }
        ICitizenData author = done.citizen();
        List<ICitizenData> others = errand.needed(request).stream().filter(id -> id != author.getId()).sorted()
                .map(id -> author.getColony().getCitizenManager().getCivilian(id)).filter(Objects::nonNull).toList();
        // A friend may ask for the two who quarrel; otherwise the author is one of them. They may be dead by now.
        boolean forTwo = kind == RequestKind.RECONCILE
                && errand.people(request).stream().filter(one -> one.getInt(Errand.CITIZEN) != author.getId()).count() > 1;
        add(author, done.player(), kind, others.isEmpty() ? null : others.getLast(), !forTwo);
        for (ICitizenData other : others) {
            ICitizenData second = forTwo ? others.stream().filter(one -> one != other).findFirst().orElse(null) : author;
            add(other, done.player(), kind, second, kind == RequestKind.RECONCILE);
        }
    }

    private void add(ICitizenData citizen, UUID player, RequestKind kind, ICitizenData other, boolean tells) {
        Memory memory = data.get(Citizens.key(citizen, player));
        Help before = memory == null ? null : memory.kinds.get(kind);
        int left = before == null ? 0 : before.left(today.getAsLong());
        data.put(Citizens.key(citizen, player), kind, new Help(Math.min(MOST, left + 1), today.getAsLong(), tells || left > 0 && before.tells(),
                other == null ? "" : Citizens.key(other), other == null ? "" : other.getName()));
    }

    /** How well the colonist remembers the player's help of this kind now, 0 to {@link #MOST}. */
    public int count(ICitizenData citizen, UUID player, RequestKind kind) {
        return of(citizen, player).getOrDefault(kind, 0);
    }

    /** Everything they remember, by kind; what has faded isn't there. */
    public Map<RequestKind, Integer> of(ICitizenData citizen, UUID player) {
        Map<RequestKind, Integer> counts = new EnumMap<>(RequestKind.class);
        Memory memory = data.get(Citizens.key(citizen, player));
        if (memory != null) {
            memory.kinds.forEach((kind, help) -> {
                if (help.left(today.getAsLong()) > 0) {
                    counts.put(kind, help.left(today.getAsLong()));
                }
            });
        }
        return counts;
    }

    /** The name of the other one the last help of this kind was about, if there was one and they still live in the colony. */
    public Optional<String> other(ICitizenData citizen, UUID player, RequestKind kind) {
        if (count(citizen, player, kind) == 0) {
            return Optional.empty();
        }
        Help help = data.get(Citizens.key(citizen, player)).kinds.get(kind);
        IColony colony = citizen.getColony();
        ICitizenData other = help.other().isEmpty() ? null : Citizens.of(colony, help.other());
        // The number of one who is gone may be somebody else's by now.
        return other != null && other.getName().equals(help.name()) ? Optional.of(help.name()) : Optional.empty();
    }

    /** By hand, as if they had asked for it themselves (a debug command). */
    public void set(ICitizenData citizen, UUID player, RequestKind kind, int count) {
        Memory memory = data.get(Citizens.key(citizen, player));
        Help before = memory == null ? null : memory.kinds.get(kind);
        data.put(Citizens.key(citizen, player), kind, new Help(Math.clamp(count, 0, MOST), today.getAsLong(), true,
                before == null ? "" : before.other(), before == null ? "" : before.name()));
    }

    /** For whoever debugs: each kind with its count, whom it was with, and when it may come up in a talk. */
    public String describe(ICitizenData citizen, UUID player) {
        Map<RequestKind, Integer> counts = of(citizen, player);
        if (counts.isEmpty()) {
            return citizen.getName() + " remembers no help of yours";
        }
        Memory memory = data.get(Citizens.key(citizen, player));
        StringBuilder out = new StringBuilder(citizen.getName()).append(" remembers:");
        counts.forEach((kind, count) -> {
            Help help = memory.kinds.get(kind);
            out.append("\n ").append(kind.id()).append(' ').append(count).append(", one less in ")
                    .append(FADES - (today.getAsLong() - help.since()) % FADES).append(" days");
            other(citizen, player, kind).ifPresent(name -> out.append(", with ").append(name));
            out.append(help.tells() ? "" : ", never says so");
        });
        long quiet = Math.max(0, QUIET_DAYS - (today.getAsLong() - memory.said));
        return out.append("\n May greet you with it ").append(quiet > 0 ? "in " + quiet + " days"
                : memory.asked == today.getAsLong() ? "tomorrow" : "now").toString();
    }

    // They bring it up

    /** What help the colonist greets the player with this time, if any; asking uses up the day's chance. */
    public Optional<RequestKind> recall(ICitizenData citizen, UUID player) {
        long day = today.getAsLong();
        Memory memory = data.get(Citizens.key(citizen, player));
        // The lines are a grown-up's.
        if (memory == null || citizen.isChild() || memory.asked == day || day - memory.said < QUIET_DAYS) {
            return Optional.empty();
        }
        List<RequestKind> weighed = new ArrayList<>();
        int best = 0;
        for (var one : memory.kinds.entrySet()) {
            int left = one.getValue().tells() ? one.getValue().left(day) : 0;
            best = Math.max(best, left);
            for (int point = 0; point < left; point++) {
                weighed.add(one.getKey());
            }
        }
        if (best == 0) {
            return Optional.empty();
        }
        memory.asked = day;
        data.setDirty();
        if (Dice.random().nextDouble() >= CHANCE * best) {
            return Optional.empty();
        }
        memory.said = day;
        return Optional.of(weighed.get(Dice.random().nextInt(weighed.size())));
    }
}
