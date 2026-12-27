package me.bytefox.hearthvalley.api.event;

import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;

/** A colonist handed the mayor's book to a player new to the colony: once per player. */
public record MayorBookHandedOver(ICitizenData citizen, UUID player) {
}
