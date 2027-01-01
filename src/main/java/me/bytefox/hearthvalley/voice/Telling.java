package me.bytefox.hearthvalley.voice;

/** What a line means to whoever offered it: it counts once the player has seen it, not when the colonist begins to type. */
public interface Telling {
    /** For a line nobody keeps count of. */
    Telling NONE = new Telling() {
        @Override
        public void begins() {
        }

        @Override
        public void ended(boolean shown) {
        }
    };

    /** The colonist has begun to type it. */
    void begins();

    /** It shows now, or it never will: another line came first, or one of the two is gone. Once after each {@link #begins}. */
    void ended(boolean shown);
}
