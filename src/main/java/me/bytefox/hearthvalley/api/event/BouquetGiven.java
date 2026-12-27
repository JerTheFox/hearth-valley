package me.bytefox.hearthvalley.api.event;

import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;

/**
 * At the Flower Festival a mayor brought one colonist's bouquet to another, and the two get along better by now.
 * Experimental until 1.0.
 *
 * @param from    who sent the bouquet
 * @param to      who got it
 * @param outcome what became of the two: "peace" after a quarrel, "friends", "met" if they hardly knew each other, or
 *                "closer"
 */
public record BouquetGiven(ICitizenData from, ICitizenData to, UUID player, String outcome) {
}
