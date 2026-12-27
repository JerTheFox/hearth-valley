package me.bytefox.hearthvalley.requests;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

/**
 * One kind of request: what is asked for and when it is done. Everything else (the window, the term, who may take it, the
 * reward) is the same for all kinds and isn't its concern. A kind that is done somewhere in the world says so itself with
 * {@link Requests#done}; one done by talking with somebody else has a {@link #meeting} with them; one whose thing is
 * brought to the author answers {@link #ready} and {@link #handOver}. It holds no request between ticks, and keeps what it
 * must remember in {@link Request#data}.
 */
public interface Errand {
    /** In each of the {@link #people}'s saved pieces, the colonist's number. */
    String CITIZEN = "citizen";

    /** As the saved data and the lines ({@code request.offer.<id>}) name it. */
    String id();

    /** As the schedule draws it; empty for one that only comes when called. */
    default Optional<RequestKind> kind() {
        return Optional.empty();
    }

    /** Whether the colonist could ask for it now. */
    boolean possible(ICitizenData author, Difficulty difficulty);

    /** How many times as often as others the colonist asks for this kind. */
    default double eagerness(ICitizenData author) {
        return 1;
    }

    /** Chooses what exactly is asked, and writes it into the request's {@link Request#data}. */
    void begin(ICitizenData author, Request request);

    /** What the author's lines are about, after the occasion: the kind, or the kind and a thing ({@code bring.lantern}). */
    default String topic(Request request) {
        return id();
    }

    /** The plain words after the author's: what is needed and how many, or whom to see. */
    default Optional<Need> need(Request request) {
        return Optional.empty();
    }

    /** What is asked for or carried, if it is a thing: the reward is none of these, nor made of them, nor what they are made of. */
    default Set<Item> things(Request request) {
        return Set.of();
    }

    /**
     * What {@link Request#data} keeps of each colonist who has a part in it, by their number under {@link #CITIZEN}: the saved
     * pieces themselves. Numbers go to newcomers, so {@link Requests} writes another when one of them dies or comes back.
     */
    default List<CompoundTag> people(Request request) {
        return List.of();
    }

    /** One of the {@link #people} was brought back from the dead. */
    default void cameBack(Request request, int citizen) {
    }

    /** The colonists it can't be done without, besides the author, by id; of one that is done, all who had a part in it. */
    default Set<Integer> needed(Request request) {
        return Set.of();
    }

    /** One of the {@link #needed} is gone: whether the others are enough. Then the kind leaves them out from now on. */
    default boolean goesOnWithout(Request request, int citizen) {
        return false;
    }

    /** Why there is nothing left to do, if so: it is closed without penalty, and other mods hear this reason. */
    default Optional<String> over(Request request, IColony colony) {
        return Optional.empty();
    }

    /** Why the player can't take it just now: the occasion of the author's line ("no_room"). It stays free. */
    default Optional<String> refuses(Request request, ServerPlayer player) {
        return Optional.empty();
    }

    /** The player took it. */
    default void taken(Request request, ServerPlayer player) {
    }

    /**
     * What a colonist who is part of it, the author too, says to its taker now it is taken; empty when they have nothing to
     * say about it, or not today. Shown in their own window under a "?" of their own.
     */
    default Optional<Meeting> meeting(Request request, ICitizenData citizen) {
        return Optional.empty();
    }

    /**
     * Its taker is with that colonist and gives one of the answers of the {@link #meeting}, or {@link Answer#SHOWN}. What
     * they say to it; empty for nothing.
     */
    default Optional<Meeting> answered(Request request, ICitizenData citizen, ServerPlayer player, Answer answer) {
        return Optional.empty();
    }

    /** How far it is, for the book. */
    default Progress progress(Request request) {
        return Progress.NONE;
    }

    /** Whether its taker has with them all that is to be handed over. */
    default boolean ready(Request request, ServerPlayer player) {
        return false;
    }

    /** Takes from the player what they brought; false and nothing taken if it isn't all there. */
    default boolean handOver(Request request, ServerPlayer player) {
        return false;
    }

    /** What its taker has with them, besides that it is {@link #ready}. Whenever it changes, its people show it. */
    default Bag bag(Request request, ServerPlayer player) {
        return Bag.EMPTY;
    }

    /** Whether the player is given something of the author's as they take it, to be given back with the request. */
    default boolean lends() {
        return false;
    }

    /** The player gives it up, and gives back what they were lent; false and nothing taken if it isn't all there: then they fail it. */
    default boolean givenUp(Request request, ServerPlayer player) {
        return true;
    }
}
