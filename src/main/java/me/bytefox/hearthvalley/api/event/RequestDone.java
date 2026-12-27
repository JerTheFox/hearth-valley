package me.bytefox.hearthvalley.api.event;

import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;

/**
 * What a colonist asked for is done, and they wait for the player to come back. A thing brought is done and handed in at once. Experimental until 1.0.
 *
 * @param request    the request's own id, the same in all of its events
 * @param kind       what is asked for: "check_on", "deliver", "bring", "reconcile", "hunt"
 * @param difficulty "easy", "medium" or "hard"
 */
public record RequestDone(ICitizenData citizen, UUID request, String kind, String difficulty, UUID player) {
}
