package me.bytefox.hearthvalley.requests;

/** Why a request was closed without being done or failed, as saved and as other mods hear it; a kind can have reasons of its own. */
public final class Ending {
    /** A player said "not now". */
    public static final String DECLINED = "declined";
    /** Nobody took it in its days. */
    public static final String UNTAKEN = "untaken";
    /** Its taker gave it up. */
    public static final String GIVEN_UP = "given_up";
    /** Its author died or left. */
    public static final String AUTHOR_GONE = "author_gone";
    /** Somebody it was about died or left. */
    public static final String NEEDED_GONE = "needed_gone";
    /** Its taker is no longer of the colony. */
    public static final String TAKER_GONE = "taker_gone";

    private Ending() {
    }
}
