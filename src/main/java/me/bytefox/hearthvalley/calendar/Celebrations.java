package me.bytefox.hearthvalley.calendar;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.voice.Pacer;
import me.bytefox.hearthvalley.voice.Speech;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * What a colony sees and hears when something comes of a holiday: a salute or petals by a colonist, a line in the chat
 * for all its members, and neighbors who say a word about it over their heads, one after another. Nobody is called
 * together or kept from their work. Server thread only.
 */
public final class Celebrations {
    /** What shows in the world itself. */
    public interface Sights {
        /** Fireworks over the colonist. */
        void salute(ICitizenData citizen);

        /**
         * The big salute over a place in the colony, for so many ticks: the bell, a burst now and then, more and more of
         * them in other colors and shapes, and a volley at the end; false if nobody has the place loaded.
         */
        boolean salute(IColony colony, BlockPos at, int ticks);

        /** Blows of a hammer and golden sparks, and the colonist waves. */
        void craft(ICitizenData citizen);

        /** Hearts and petals around the colonist. */
        void petals(ICitizenData citizen);

        /** A mayor's ribbon flashes on the guard, who raises their weapon. */
        void ribbon(ICitizenData citizen);

        /** A short horn beside the colonist. */
        void horn(ICitizenData citizen);

        /** The champion swings their weapon again and again. */
        void triumph(ICitizenData citizen);

        /** The colonist takes a bite: its sound and crumbs. */
        void crumbs(ICitizenData citizen, ItemStack food);

        /** The colonist waits for so many ticks, facing the other. */
        void waits(ICitizenData citizen, ICitizenData other, int ticks);

        /** The two turn to each other and eat, then hearts over both; in {@link #SHARE} ticks. */
        void share(ICitizenData one, ICitizenData other, ItemStack food);

        /** Golden pollen over the colonist. */
        void pollen(ICitizenData citizen);

        /** Green sparks around the colonist. */
        void sparks(ICitizenData citizen);

        /** The same, and they wave. */
        void greets(ICitizenData citizen);

        /** A strike of flint, a soft chime and white lights that rise from the candle just lit there. */
        void candle(Level level, BlockPos at);

        /** The colonist stands for so many ticks, looking at the place. */
        void vigil(ICitizenData citizen, BlockPos at, int ticks);

        /**
         * The colonist opens the box there: a pop and colored sparks, the thing shows over it, and they are glad of it or at
         * a loss; in {@link #UNWRAP} ticks.
         */
        void unwrap(ICitizenData citizen, BlockPos at, ItemStack present, boolean glad);
    }

    /** What a colonist says: a line of theirs for the occasion, with these names. */
    record Words(ICitizenData citizen, String occasion, Object... args) {
    }

    /** How far a player makes out what a colonist says, and how far neighbors stand from whom they congratulate, in blocks. */
    private static final int HEARD = 32;
    private static final int NEIGHBORS = 12;
    /** Neighbors who congratulate besides those who do first: with more it would go on for a minute. */
    private static final int MOST_NEIGHBORS = 2;
    /** How long, in ticks, what there is to see waits for the player to close the menu over it, and how often it looks. */
    private static final int MENU = 300;
    private static final int LOOK = 10;
    /** How long a salute goes on, in ticks. */
    public static final int SALUTE = 70;
    /** How long after the horn the salute begins, in ticks. */
    private static final int HORN = 50;

    /** How long two colonists share a treat, in ticks. */
    static final int SHARE = 80;
    /** How long two who are brought together greet each other, in ticks. */
    static final int MEET = 60;

    /** How long a present shows over its box, in ticks. */
    static final int UNWRAP = 80;

    private final Sights sights;
    private final Speech speech;
    private final Pacer pacer;
    private final Supplier<Collection<ServerPlayer>> players;
    /** Whether the player has a menu open that covers the world. */
    private Predicate<UUID> busy = player -> false;
    /** When, in ticks, what is on now ends. */
    private long until = -1;

    public Celebrations(Sights sights, Speech speech, Pacer pacer, Supplier<Collection<ServerPlayer>> players) {
        this.sights = sights;
        this.speech = speech;
        this.pacer = pacer;
        this.players = players;
    }

    public void busy(Predicate<UUID> busy) {
        this.busy = busy;
    }

    /** Whether a salute or somebody's words are on now, or the next one's are about to start. */
    public boolean underway() {
        return pacer.now() <= until;
    }

    /** The server stopped: the next one counts its ticks from the start. */
    public void clear() {
        until = -1;
    }

    /** Goes on with {@code then} once what is on now is over, in ticks. */
    private void next(long ticks, Runnable then) {
        until = Math.max(until, pacer.now() + ticks);
        pacer.after(ticks, then);
    }

    /** Shows it once the player who brought it about has closed the menu, or after fifteen seconds all the same. */
    void afterMenu(UUID player, Runnable show) {
        afterMenu(player, show, () -> { }, pacer.now() + MENU);
    }

    /** The same for what all the colony's mayors come to see: not behind a menu one of them has open. */
    void afterMenus(IColony colony, Runnable show) {
        Runnable shown = show;
        for (UUID mayor : Colonies.mayors(colony)) {
            Runnable then = shown;
            shown = () -> afterMenu(mayor, then);
        }
        shown.run();
    }

    private void afterMenu(UUID player, Runnable show, Runnable meanwhile, long until) {
        if (!busy.test(player) || pacer.now() >= until) {
            show.run();
        } else {
            meanwhile.run();
            pacer.after(LOOK, () -> afterMenu(player, show, meanwhile, until));
        }
    }

    /** A line in the chat of every member of the colony, wherever on the server they are. */
    void announce(IColony colony, Component words) {
        players.get().stream().filter(player -> Colonies.role(player, colony) != Colonies.Role.OTHER).forEach(player -> player.sendSystemMessage(words));
    }

    /** A line in the chat of one player, if they are in the game. */
    void tell(UUID player, Component words) {
        players.get().stream().filter(one -> one.getUUID().equals(player)).forEach(one -> one.sendSystemMessage(words));
    }

    /** A line over the hotbar of one player, if they are in the game. */
    void hint(UUID player, Component words) {
        players.get().stream().filter(one -> one.getUUID().equals(player)).forEach(one -> one.displayClientMessage(words, true));
    }

    /** A salute, and once it is over and nobody looks up any more, the congratulations. */
    void salute(ICitizenData citizen, Runnable then) {
        sights.salute(citizen);
        next(SALUTE, then);
    }

    /** A salute over a place, for so many ticks; false if there is nobody near to see it, and so none. */
    boolean salute(IColony colony, BlockPos at, int ticks) {
        boolean shown = sights.salute(colony, at, ticks);
        if (shown) {
            until = Math.max(until, pacer.now() + ticks);
        }
        return shown;
    }

    /** A salute over a master of their trade. */
    void craft(ICitizenData citizen, Runnable then) {
        sights.craft(citizen);
        salute(citizen, then);
    }

    void petals(ICitizenData citizen) {
        sights.petals(citizen);
    }

    void ribbon(ICitizenData citizen) {
        sights.ribbon(citizen);
    }

    /** The horn, then a salute over the champion while they swing their weapon. */
    void triumph(ICitizenData champion, Runnable then) {
        sights.horn(champion);
        next(HORN, () -> {
            salute(champion, then);
            sights.triumph(champion);
        });
    }

    void crumbs(ICitizenData citizen, ItemStack food) {
        sights.crumbs(citizen, food);
    }

    /**
     * Once the player has closed the menu the two share the food, and then it goes on. The menu keeps the first of them
     * where they are; the other waits beside, or they would be off to work by then.
     */
    void share(UUID player, ICitizenData one, ICitizenData other, ItemStack food, Runnable then) {
        afterMenu(player, () -> {
            sights.share(one, other, food);
            next(SHARE, then);
        }, () -> sights.waits(other, one, LOOK), pacer.now() + MENU);
    }

    /**
     * Once the player has closed the menu the two turn to each other and wave, and then it goes on; if they are apart,
     * only sparks show around each. The menu keeps the second of them, the first waits beside.
     */
    void meet(UUID player, ICitizenData one, ICitizenData other, Runnable then) {
        afterMenu(player, () -> {
            if (together(one, other)) {
                sights.waits(one, other, MEET);
                sights.waits(other, one, MEET);
                sights.greets(one);
                sights.greets(other);
            } else {
                sights.sparks(one);
                sights.sparks(other);
            }
            next(MEET, then);
        }, () -> {
            if (together(one, other)) {
                sights.waits(one, other, LOOK);
            }
        }, pacer.now() + MENU);
    }

    /** Golden pollen over the colonist and everyone near them. */
    void pollen(ICitizenData citizen) {
        citizen.getColony().getCitizenManager().getCitizens().stream().filter(one -> together(one, citizen)).forEach(sights::pollen);
    }

    void candle(Level level, BlockPos at) {
        sights.candle(level, at);
    }

    void vigil(ICitizenData citizen, BlockPos at, int ticks) {
        sights.vigil(citizen, at, ticks);
    }

    void unwrap(ICitizenData citizen, BlockPos at, ItemStack present, boolean glad, Runnable then) {
        sights.unwrap(citizen, at, present, glad);
        next(UNWRAP, then);
    }

    /** Whether the player is so near to the place in the colony, with no menu over the world and nothing else going on to look at. */
    boolean watches(UUID player, IColony colony, BlockPos at, int blocks) {
        return !underway() && !busy.test(player) && place(player, colony).filter(place -> place.distSqr(at) <= blocks * blocks).isPresent();
    }

    /** Where the player is now, alive and in the colony's dimension. */
    Optional<BlockPos> place(UUID player, IColony colony) {
        return players.get().stream().filter(one -> one.getUUID().equals(player) && !one.isDeadOrDying()
                && one.level().dimension().equals(colony.getDimension())).map(ServerPlayer::blockPosition).findFirst();
    }

    /** Where the colony's members are now, those in its dimension. */
    List<BlockPos> members(IColony colony) {
        return players.get().stream().filter(player -> player.level().dimension().equals(colony.getDimension())
                && Colonies.role(player, colony) != Colonies.Role.OTHER).map(ServerPlayer::blockPosition).toList();
    }

    /** Whether the two stand close enough for a player to see both. */
    boolean together(ICitizenData one, ICitizenData other) {
        return distance(one, other) <= NEIGHBORS * NEIGHBORS;
    }

    /** Those who go first, wherever a player can hear them, then the closest neighbors of the one it is all about. */
    void congratulate(ICitizenData whom, List<ICitizenData> first, String occasion) {
        inTurn(congratulations(whom, first, occasion));
    }

    /** The one it is all about has their say, then the closest neighbors theirs. */
    void congratulate(ICitizenData whom, Words own, String occasion) {
        List<Words> words = new ArrayList<>(List.of(own));
        words.addAll(congratulations(whom, List.of(), occasion));
        inTurn(words);
    }

    private List<Words> congratulations(ICitizenData whom, List<ICitizenData> first, String occasion) {
        List<ICitizenData> people = new ArrayList<>(first);
        whom.getColony().getCitizenManager().getCitizens().stream()
                .filter(one -> one.getId() != whom.getId() && first.stream().noneMatch(other -> other.getId() == one.getId()))
                .filter(one -> together(one, whom)).filter(one -> Citizens.fit(one) && !one.isAsleep())
                .sorted(Comparator.comparingDouble(one -> distance(one, whom))).limit(MOST_NEIGHBORS).forEach(people::add);
        return people.stream().map(one -> new Words(one, occasion, whom.getName())).toList();
    }

    /**
     * Each says theirs once the last one's words are gone, and their own from before: whoever has just answered a player
     * still has the answer over their head. Whoever nobody hears, or who has started on something else again, is left out.
     */
    void inTurn(List<Words> words) {
        inTurn(words, true);
    }

    private void inTurn(List<Words> words, boolean wait) {
        for (int i = 0; i < words.size(); i++) {
            long busy = wait || i > 0 ? speech.untilFree(words.get(i).citizen()) : 0;
            if (busy > 0) {
                List<Words> rest = words.subList(i, words.size());
                next(busy, () -> inTurn(rest, false));
                return;
            }
            long takes = say(words.get(i));
            if (takes >= 0) {
                List<Words> rest = words.subList(i + 1, words.size());
                next(takes, () -> inTurn(rest));
                return;
            }
        }
    }

    private long say(Words words) {
        List<ServerPlayer> near = near(words.citizen());
        return near.isEmpty() ? -1 : speech.aloud(words.citizen(), near, words.occasion(), words.args());
    }

    /** The players who can make out what the colonist says. */
    private List<ServerPlayer> near(ICitizenData citizen) {
        return at(citizen).map(at -> players.get().stream()
                .filter(player -> player.level().dimension().equals(citizen.getColony().getDimension())
                        && player.blockPosition().distSqr(at) <= HEARD * HEARD).toList()).orElse(List.of());
    }

    /** How far apart they stand, squared; the most there is if one isn't in the world. */
    static double distance(ICitizenData one, ICitizenData other) {
        return at(one).flatMap(here -> at(other).map(here::distSqr)).orElse(Double.MAX_VALUE);
    }

    private static Optional<BlockPos> at(ICitizenData citizen) {
        return citizen.getEntity().filter(body -> body.isAlive()).map(body -> body.blockPosition());
    }
}
