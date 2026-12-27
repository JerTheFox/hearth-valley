package me.bytefox.hearthvalley.requests;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.Dice;
import me.bytefox.hearthvalley.api.event.RequestClosed;
import me.bytefox.hearthvalley.api.event.RequestFailed;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.gifts.GiftService;
import me.bytefox.hearthvalley.gifts.Taste;
import me.bytefox.hearthvalley.personality.PersonalityService;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * "Bring me some lanterns": a thing by the author's job or character, all of it at once. Wherever the player has it from is
 * their own business. Nobody asks for what they dislike, for what can't be had yet, nor for what the colony asked for in
 * vain lately.
 */
public final class BringErrand implements Errand {
    /** No installed mod has the thing any more. */
    static final String THING_GONE = "thing_gone";
    /** One in so many is asked for in the author's own way, without a word on what the thing is for. */
    private static final int OWN_WORDS = 3;

    private static final String PLAIN = "own_words";

    private final Requests requests;
    private final Supplier<RequestThings> things;
    private final GiftService gifts;
    private final PersonalityService personalities;
    private final RequestWorld world;
    private final Supplier<List<ServerPlayer>> players;

    public BringErrand(Requests requests, Supplier<RequestThings> things, GiftService gifts, PersonalityService personalities, RequestWorld world,
                       Supplier<List<ServerPlayer>> players, ModEvents events) {
        this.requests = requests;
        this.things = things;
        this.gifts = gifts;
        this.personalities = personalities;
        this.world = world;
        this.players = players;
        events.on(RequestFailed.class, failed -> inVain(failed.request()));
        events.on(RequestClosed.class, closed -> {
            if (closed.reason().equals(Ending.UNTAKEN)) {
                inVain(closed.request());
            }
        });
    }

    /** Maybe there is none of it anywhere near. */
    private void inVain(UUID id) {
        Request request = requests.get(id);
        if (request != null && request.kind().equals(id())) {
            requests.rest(ColonyKey.parse(Citizens.colonyOf(request.citizen())), Fetched.id(request), things.get().bring().restDays());
        }
    }

    @Override
    public String id() {
        return RequestKind.BRING.id();
    }

    @Override
    public Optional<RequestKind> kind() {
        return Optional.of(RequestKind.BRING);
    }

    // What to ask for

    @Override
    public boolean possible(ICitizenData author, Difficulty difficulty) {
        return !fitting(author, difficulty, false).isEmpty();
    }

    @Override
    public void begin(ICitizenData author, Request request) {
        List<RequestThings.Thing> fitting = fitting(author, request.difficulty(), Dice.random().nextDouble() < things.get().bring().byCharacter());
        RequestThings.Thing chosen = fitting.get(Dice.random().nextInt(fitting.size()));
        Fetched.ask(request, chosen.id(), chosen.count());
        request.data().putBoolean(PLAIN, Dice.random().nextInt(OWN_WORDS) == 0);
    }

    /** What will do now of the first list that has any such: the job's, anyone's, the character's, the last one first if {@code byCharacter}. */
    private List<RequestThings.Thing> fitting(ICitizenData author, Difficulty difficulty, boolean byCharacter) {
        RequestThings.Bring bring = things.get().bring();
        List<RequestThings.Thing> job = bring.jobs().getOrDefault(Citizens.jobOf(author), RequestThings.Lists.NONE).of(difficulty);
        List<RequestThings.Thing> character = bring.characters().getOrDefault(personalities.archetype(author).id(), RequestThings.Lists.NONE).of(difficulty);
        List<RequestThings.Thing> anyone = bring.anyone().of(difficulty);
        boolean nether = players.get().stream().anyMatch(player -> Colonies.member(author.getColony(), player.getUUID()) && world.beenToNether(player));
        return (byCharacter ? List.of(character, job, anyone) : List.of(job, anyone, character)).stream()
                .map(list -> list.stream().filter(thing -> fits(author, thing, nether)).toList()).filter(list -> !list.isEmpty())
                .findFirst().orElse(List.of());
    }

    private boolean fits(ICitizenData author, RequestThings.Thing thing, boolean nether) {
        return thing.item().isPresent() && (nether || !things.get().bring().nether().contains(thing.id()))
                && !requests.rests(ColonyKey.of(author.getColony()), thing.id())
                && gifts.set(author).taste(thing.id()).filter(taste -> taste == Taste.DISLIKE || taste == Taste.HATE).isEmpty();
    }

    // What is asked

    /** Each thing of the game's own has a line of its own; where there is none, the author's usual one is found by itself. */
    @Override
    public String topic(Request request) {
        String item = Fetched.id(request);
        return request.data().getBoolean(PLAIN) || !item.startsWith("minecraft:") ? id() : id() + "." + item.substring("minecraft:".length());
    }

    @Override
    public Optional<Need> need(Request request) {
        return Optional.of(Fetched.need(request));
    }

    @Override
    public Set<Item> things(Request request) {
        return Set.of(Fetched.item(request));
    }

    @Override
    public Optional<String> over(Request request, IColony colony) {
        return Fetched.item(request) == Items.AIR ? Optional.of(THING_GONE) : Optional.empty();
    }

    // What is brought

    @Override
    public boolean ready(Request request, ServerPlayer player) {
        return Fetched.ready(request, player);
    }

    @Override
    public Bag bag(Request request, ServerPlayer player) {
        return Fetched.bag(request, player);
    }

    @Override
    public boolean handOver(Request request, ServerPlayer player) {
        return Fetched.handOver(request, player);
    }

    @Override
    public Progress progress(Request request) {
        return Fetched.progress(request);
    }
}
