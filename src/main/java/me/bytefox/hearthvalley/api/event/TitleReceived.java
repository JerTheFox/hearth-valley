package me.bytefox.hearthvalley.api.event;

import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;

/**
 * A holiday gave a colonist a title, and they have it by now: "fair" for the Craftsperson of the Year, whom the Summer
 * Fair chose, "tournament" for the Champion of the Year, "founding.pupil" and "founding.mentor" for a newcomer and who
 * teaches them. Once for each time one is given; nothing tells that a title has run out. Experimental until 1.0.
 *
 * @param player the mayor who chose them; null if nobody did: the dice at the tournament, or the village itself
 */
public record TitleReceived(ICitizenData citizen, String title, UUID player) {
}
