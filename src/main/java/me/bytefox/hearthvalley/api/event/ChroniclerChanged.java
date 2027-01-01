package me.bytefox.hearthvalley.api.event;

import com.minecolonies.api.colony.ICitizenData;

/**
 * Somebody else writes their colony's chronicle from now on: the first one ever, whoever a mayor or a command handed it to,
 * or the next one after a chronicler who died or is gone. Once for each change, also when it goes back and forth in a day.
 * Nothing tells that there is nobody to write. Experimental until 1.0.
 *
 * @param citizen who writes now
 */
public record ChroniclerChanged(ICitizenData citizen) {
}
