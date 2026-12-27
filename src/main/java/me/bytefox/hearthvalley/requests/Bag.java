package me.bytefox.hearthvalley.requests;

/**
 * What the taker of a request has with them, as far as it matters to the request.
 *
 * @param have how many of the things that will do, up to as many as are wanted
 * @param worn whether there would be enough, were some not too worn
 * @param lost whether something of the author's is missing, so that it can't be given back
 */
public record Bag(int have, boolean worn, boolean lost) {
    static final Bag EMPTY = new Bag(0, false, false);
}
