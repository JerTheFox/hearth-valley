package me.bytefox.hearthvalley.requests;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.ColonyKey;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/**
 * What one colonist asks for, of any kind, from the day they ask until a day after it is over. {@link Requests} alone
 * changes where it is; its kind keeps what it needs in {@link #data}. Server thread only.
 */
public final class Request {
    private final UUID id;
    private final String kind;
    private final Difficulty difficulty;
    long askedOn;
    private final CompoundTag data;
    private final CompoundTag reward;
    /** The author, {@code colony:citizen}. */
    String citizen;
    /** Kept for when they are gone. */
    String author;
    RequestState state = RequestState.FREE;
    UUID taker;
    String takerName = "";
    /** Days of its term gone by: those its taker played in the colony. Below zero on the day it was taken, which doesn't count. */
    int days;
    long endedOn;
    String ending = "";
    /** Whether the taker of a failed one has heard what the author thinks of it. */
    boolean told;
    /** Whether its taker has with them all that is to be handed over; looked at anew after a restart. */
    boolean ready;
    /** What else its taker has with them; looked at anew after a restart too. */
    Bag bag = Bag.EMPTY;

    Request(UUID id, String citizen, String author, String kind, Difficulty difficulty, long askedOn, CompoundTag data, CompoundTag reward) {
        this.id = id;
        this.citizen = citizen;
        this.author = author;
        this.kind = kind;
        this.difficulty = difficulty;
        this.askedOn = askedOn;
        this.data = data;
        this.reward = reward;
    }

    public UUID id() {
        return id;
    }

    /** The author's key, {@code colony:citizen}. */
    public String citizen() {
        return citizen;
    }

    /** The author's name. */
    public String author() {
        return author;
    }

    /** The id of its {@link Errand}. */
    public String kind() {
        return kind;
    }

    public Difficulty difficulty() {
        return difficulty;
    }

    public RequestState state() {
        return state;
    }

    /** The mod's day it was asked on. */
    public long askedOn() {
        return askedOn;
    }

    /** Who took it, or who refused it; null if nobody. */
    public UUID taker() {
        return taker;
    }

    public String takerName() {
        return takerName;
    }

    /** The mod's day it was over on. */
    public long endedOn() {
        return endedOn;
    }

    /** Why it was closed ({@link Ending}); empty for one that wasn't. */
    public String ending() {
        return ending;
    }

    /** Whether its taker can hand it over now. */
    public boolean ready() {
        return ready;
    }

    /** What its taker has with them, as last looked at. */
    public Bag bag() {
        return bag;
    }

    /** What its kind keeps: what is asked for, how far it is. Whoever changes it says so to {@link Requests#changed}. */
    public CompoundTag data() {
        return data;
    }

    /** What was promised for it, as {@link Rewards} wrote it. */
    public CompoundTag reward() {
        return reward;
    }

    boolean isIn(ColonyKey colony) {
        return Citizens.isIn(citizen, colony);
    }

    /** Whether the author is the colonist with this number. */
    boolean isOf(int citizen) {
        return Citizens.numberOf(this.citizen) == citizen;
    }

    boolean isBy(UUID player) {
        return player.equals(taker);
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", id);
        tag.putString("citizen", citizen);
        tag.putString("author", author);
        tag.putString("kind", kind);
        tag.putString("difficulty", difficulty.id());
        tag.putString("state", state.id());
        tag.putLong("askedOn", askedOn);
        if (taker != null) {
            tag.putUUID("taker", taker);
            tag.putString("takerName", takerName);
        }
        tag.putInt("days", days);
        tag.putLong("endedOn", endedOn);
        tag.putString("ending", ending);
        tag.putBoolean("told", told);
        tag.put("data", data);
        tag.put("reward", reward);
        return tag;
    }

    /** Everything {@link #save} always writes, but for the taker. */
    private static final Map<String, Integer> PIECES = Map.of("citizen", (int) Tag.TAG_STRING, "kind", (int) Tag.TAG_STRING, "difficulty", (int) Tag.TAG_STRING,
            "state", (int) Tag.TAG_STRING, "askedOn", (int) Tag.TAG_LONG, "days", (int) Tag.TAG_INT, "endedOn", (int) Tag.TAG_LONG,
            "data", (int) Tag.TAG_COMPOUND, "reward", (int) Tag.TAG_COMPOUND);

    /** @throws IllegalArgumentException if it can't be read, or something of it is lost */
    static Request load(CompoundTag tag) {
        PIECES.forEach((key, type) -> {
            if (!tag.contains(key, type)) {
                throw new IllegalArgumentException("a request without " + key);
            }
        });
        if (!tag.hasUUID("id") || !Citizens.isKey(tag.getString("citizen"))) {
            throw new IllegalArgumentException("a request without an id or an author");
        }
        if (!whole(tag.getString("kind"), tag.getCompound("data"))) {
            throw new IllegalArgumentException("a request that doesn't say what is asked for");
        }
        Request request = new Request(tag.getUUID("id"), tag.getString("citizen"), tag.getString("author"), tag.getString("kind"),
                Difficulty.valueOf(tag.getString("difficulty").toUpperCase(Locale.ROOT)), tag.getLong("askedOn"),
                tag.getCompound("data").copy(), tag.getCompound("reward").copy());
        request.state = RequestState.valueOf(tag.getString("state").toUpperCase(Locale.ROOT));
        request.taker = tag.hasUUID("taker") ? tag.getUUID("taker") : null;
        if (request.taker == null && request.state != RequestState.FREE && request.state != RequestState.CLOSED) {
            throw new IllegalArgumentException("a request that somebody took, but nobody has");
        }
        request.takerName = tag.getString("takerName");
        request.days = tag.getInt("days");
        request.endedOn = tag.getLong("endedOn");
        request.ending = tag.getString("ending");
        request.told = tag.getBoolean("told");
        return request;
    }

    /** Whether the kind finds in it what it wrote; one of another version of the mod knows best itself. */
    private static boolean whole(String kind, CompoundTag data) {
        return Arrays.stream(RequestKind.values()).filter(one -> one.id().equals(kind)).findFirst().map(one -> switch (one) {
            case CHECK_ON -> CheckOnErrand.whole(data);
            case DELIVER -> DeliverErrand.whole(data);
            case BRING -> Fetched.whole(data);
            case RECONCILE -> ReconcileErrand.whole(data);
            case HUNT -> HuntErrand.whole(data);
        }).orElse(true);
    }
}
