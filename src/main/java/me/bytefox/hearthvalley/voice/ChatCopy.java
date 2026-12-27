package me.bytefox.hearthvalley.voice;

/** Which colonists' lines a player also gets in the chat, besides the bubble. */
public enum ChatCopy {
    /** Every line, remarks in passing too. */
    ALL,
    /** Only what is said to the player: thanks for a gift, a new level of friendship. */
    PERSONAL,
    /** Bubbles only. */
    NONE;

    public boolean copies(boolean personal) {
        return this == ALL || this == PERSONAL && personal;
    }

    /** With bubbles off the chat is the only place a line shows, so it gets every line unless the player chose none. */
    public boolean copies(boolean personal, boolean bubbles) {
        return bubbles ? copies(personal) : this != NONE;
    }
}
