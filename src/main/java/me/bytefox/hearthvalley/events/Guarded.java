package me.bytefox.hearthvalley.events;

import java.util.HashSet;
import java.util.Set;

import me.bytefox.hearthvalley.HearthValley;

/**
 * One part of the mod, run so that its failure stays its own. When MineColonies no longer has what the part calls (a
 * {@link LinkageError}), it never will until the game restarts: the part is switched off, with one line in the log. Any
 * other failure ends this run only, and is told once for each place it comes from; the details are in the debug log.
 */
public final class Guarded {
    private final String part;
    private final Set<String> told = new HashSet<>();
    private boolean off;

    /** @param part what the log calls it */
    public Guarded(String part) {
        this.part = part;
    }

    /** What the log calls a handler: the class that wrote it, for a lambda too. */
    public static String nameOf(Object handler) {
        String name = handler.getClass().getName();
        int lambda = name.indexOf("$$");
        String owner = lambda < 0 ? name : name.substring(0, lambda);
        return owner.substring(owner.lastIndexOf('.') + 1);
    }

    /** Whether it still runs: false once MineColonies turned out not to have what it needs. */
    public boolean on() {
        return !off;
    }

    public void run(Runnable action) {
        if (off) {
            return;
        }
        try {
            action.run();
        } catch (LinkageError e) {
            off = true;
            HearthValley.LOGGER.error("{} is switched off until the game restarts, the rest of Hearth Valley goes on: "
                    + "it doesn't fit this version of MineColonies ({})", part, e.toString());
            HearthValley.LOGGER.debug("{} was switched off by", part, e);
        } catch (RuntimeException e) {
            StackTraceElement[] trace = e.getStackTrace();
            if (told.add(e.getClass().getName() + (trace.length == 0 ? "" : trace[0].toString()))) {
                HearthValley.LOGGER.warn("{} failed and goes on: {}", part, e.toString());
            }
            HearthValley.LOGGER.debug("{} failed", part, e);
        }
    }
}
