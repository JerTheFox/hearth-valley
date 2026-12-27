package me.bytefox.hearthvalley.voice;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.function.LongSupplier;

import me.bytefox.hearthvalley.events.Guarded;

/** What is to happen a few ticks from now: a line once it's typed. Server thread only. */
public final class Pacer {
    private record Due(long tick, long order, Runnable action) {
    }

    private final LongSupplier clock;
    private final PriorityQueue<Due> queue = new PriorityQueue<>(Comparator.comparingLong(Due::tick).thenComparingLong(Due::order));
    private final Map<Class<?>, Guarded> guards = new HashMap<>();
    private long added;

    /** @param clock the server tick now */
    public Pacer(LongSupplier clock) {
        this.clock = clock;
    }

    /** The server tick now. */
    public long now() {
        return clock.getAsLong();
    }

    public void after(long ticks, Runnable action) {
        queue.add(new Due(clock.getAsLong() + ticks, added++, action));
    }

    /** Runs what is due. Every server tick. */
    public void tick() {
        long now = clock.getAsLong();
        while (!queue.isEmpty() && queue.peek().tick() <= now) {
            Runnable action = queue.poll().action();
            // One line that fails doesn't hold up the rest, nor a part whose words can't be said the other parts.
            guards.computeIfAbsent(action.getClass(), type -> new Guarded(Guarded.nameOf(action) + " (a delayed action)")).run(action);
        }
    }

    /** The server stopped: nothing left to say. */
    public void clear() {
        queue.clear();
    }
}
