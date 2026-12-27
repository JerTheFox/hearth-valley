package me.bytefox.hearthvalley.api.event;

import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;

/** A player had a talk about something with a colonist, their first today (opening the menu and leaving isn't one). */
public record TalkedToday(ICitizenData citizen, UUID player) {
}
