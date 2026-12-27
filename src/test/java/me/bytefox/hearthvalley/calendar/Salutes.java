package me.bytefox.hearthvalley.calendar;

import com.minecolonies.api.colony.ICitizenData;

/** Starts a holiday's salute for tests of other parts of the mod. */
public final class Salutes {
    private Salutes() {
    }

    public static void salute(Celebrations celebrations, ICitizenData citizen, Runnable then) {
        celebrations.salute(citizen, then);
    }
}
