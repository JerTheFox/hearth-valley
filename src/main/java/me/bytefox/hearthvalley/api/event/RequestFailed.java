package me.bytefox.hearthvalley.api.event;

import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;

/**
 * A player let a colonist down: the time is up, or all was done wrong. The friendship has cooled by now. Experimental until 1.0.
 *
 * @param request    the request's own id, the same in all of its events
 * @param kind       what is asked for: "check_on", "deliver", "bring", "reconcile", "hunt"
 * @param difficulty "easy", "medium" or "hard"
 */
public record RequestFailed(ICitizenData citizen, UUID request, String kind, String difficulty, UUID player) {
}
