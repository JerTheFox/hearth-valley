package me.bytefox.hearthvalley.requests;

import java.util.Locale;

/** Where a request is on its way: free, taken, done and waiting for its taker to come back, handed in; or failed, or closed without penalty. */
public enum RequestState {
    FREE, TAKEN, DONE, HANDED_IN, FAILED, CLOSED;

    /** As the saved data writes it. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Whether it still waits for a player: its author asks for nothing else meanwhile. */
    public boolean open() {
        return this == FREE || this == TAKEN || this == DONE;
    }
}
