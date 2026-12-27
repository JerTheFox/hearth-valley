package me.bytefox.hearthvalley.api.event;

import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;

/** A player wished a colonist a happy birthday on the day itself, which counts once a year. Experimental until 1.0. */
public record BirthdayWished(ICitizenData citizen, UUID player) {
}
