package me.bytefox.hearthvalley.api.event;

import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;

/** How a colonist feels about a player changed through something that happened: talk, praise, a gift (not cooling). */
public record RapportChanged(ICitizenData citizen, UUID player, int before, int after) {
}
