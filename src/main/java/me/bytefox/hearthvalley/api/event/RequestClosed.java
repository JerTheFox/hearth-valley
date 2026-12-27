package me.bytefox.hearthvalley.api.event;

import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;

/**
 * A colonist's request is over without being done or failed. When the whole colony is deleted there is none for its
 * requests. Experimental until 1.0.
 *
 * @param citizen    null if they are no longer in the colony
 * @param request    the request's own id, the same in all of its events
 * @param kind       what is asked for: "check_on", "deliver", "bring", "reconcile", "hunt"
 * @param difficulty "easy", "medium" or "hard"
 * @param player     who had taken it, or who refused it; null if nobody
 * @param reason     "declined", "untaken" in its days, "given_up" by its taker; "author_gone", "needed_gone" or
 *                   "taker_gone": dead or no longer of the colony; "command" by an operator; or a kind's own, like "made_up"
 */
public record RequestClosed(ICitizenData citizen, UUID request, String kind, String difficulty, UUID player, String reason) {
}
