package me.bytefox.hearthvalley.api.event;

import com.minecolonies.api.colony.ICitizenData;

/**
 * A colonist died; their data is still whole, so who was close to them can be told, but for the job: MineColonies has
 * taken it by then. Experimental until 1.0.
 *
 * @param job the translation key of the job they had, "" for none
 */
public record ColonistDied(ICitizenData citizen, String job) {
    public ColonistDied(ICitizenData citizen) {
        this(citizen, me.bytefox.hearthvalley.book.MayorBook.jobKey(citizen));
    }
}
