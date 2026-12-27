package me.bytefox.hearthvalley.api.event;

import com.minecolonies.api.colony.ICitizenData;

/**
 * MineColonies' undertaker brought a colonist back: the same person under a new id. What is kept under the old key
 * moves to the new one. A key is the colony as {@link me.bytefox.hearthvalley.colony.ColonyKey} writes it, then the
 * citizen's id: {@code 1@minecraft/overworld:5}.
 */
public record CitizenCameBack(String before, String after, ICitizenData citizen) {
}
