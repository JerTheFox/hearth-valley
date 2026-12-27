package me.bytefox.hearthvalley.voice;

/** How a line sounds to this listener: warm to a friend, cold in a quarrel, plain otherwise. */
public enum Tone {
    WARM, COLD, PLAIN;

    /** Rapport at or above which a colonist speaks warmly, and at or below which coldly. */
    static final int WARM_FROM = 20;
    static final int COLD_FROM = -20;

    public static Tone of(int rapport) {
        return rapport >= WARM_FROM ? WARM : rapport <= COLD_FROM ? COLD : PLAIN;
    }

    /** The key part of the tone, or null for plain. */
    String key() {
        return this == PLAIN ? null : name().toLowerCase(java.util.Locale.ROOT);
    }
}
