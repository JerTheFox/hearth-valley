package me.bytefox.hearthvalley.requests;

import java.util.Locale;

/** How hard a request is: its time, its reward and what failing it costs go by this. */
public enum Difficulty {
    EASY, MEDIUM, HARD;

    /** As the settings and the saved data write it. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
