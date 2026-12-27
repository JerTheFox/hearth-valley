package me.bytefox.hearthvalley.mood;

import java.util.Locale;

/** What the colony feels as a whole. Calm is the default; festive on a holiday of the colony calendar. */
public enum Mood {
    CALM, PANIC, GRIEF, JOY, PRIDE, RELIEF, WORRY, GLOOM, FESTIVE;

    /** Its name in files and lang keys: {@code grief}. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }
}
