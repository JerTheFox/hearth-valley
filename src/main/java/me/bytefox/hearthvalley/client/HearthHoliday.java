package me.bytefox.hearthvalley.client;

import java.time.LocalDate;

import com.minecolonies.core.MineColonies;

/** Which holiday of the real world the village's fire is dressed for. */
public final class HearthHoliday {
    /** The holiday asked for by {@code /hvdebug hearth}, until the game is closed; null for the computer's date. */
    private static RealHoliday asked;

    private HearthHoliday() {
    }

    /** The holiday it is now, or the one asked for; null for none. */
    public static RealHoliday today() {
        return asked != null ? asked : RealHoliday.on(LocalDate.now());
    }

    /** For {@code /hvdebug hearth}: this holiday from now on; null for the computer's date again. */
    public static void ask(RealHoliday holiday) {
        asked = holiday;
    }

    /** Whether MineColonies' own setting lets holidays show, as for its Santa hats. */
    public static boolean holidays() {
        try {
            return MineColonies.getConfig().getClient().holidayFeatures.get();
        } catch (RuntimeException | LinkageError e) {
            // Not the setting this version of MineColonies has: as it is by default.
            return true;
        }
    }
}
