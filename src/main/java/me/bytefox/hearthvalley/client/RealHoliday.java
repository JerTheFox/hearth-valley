package me.bytefox.hearthvalley.client;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

import net.minecraft.resources.ResourceLocation;

/**
 * A holiday of the real world, by the player's own calendar: the village's calm fire is dressed for it. The shorter one
 * comes first, so it wins where two meet. Not a holiday of the village, those are in {@code calendar/}.
 */
public enum RealHoliday {
    VALENTINE, PATRICK, FOOLS, MINECRAFT, PIRATE, HALLOWEEN, LUNAR, EASTER, PRIDE, NEWYEAR;

    private static final int WEEK = 7;

    /**
     * The first day of the lunar year as month * 100 + day, from {@link #LUNAR_FROM} on, by the Hong Kong Observatory's
     * conversion tables: https://www.hko.gov.hk/en/gts/time/conversion.htm. After the last one the holiday isn't kept.
     */
    private static final int[] LUNAR_FIRST = {
            217, 206, 126, 213, // 2026
            203, 123, 211, 131, 219, 208, 128, 215, 204, 124, // 2030
            212, 201, 122, 210, 130, 217, 206, 126, 214, 202, // 2040
            123, 211, 201, 219, 208, 128, 215, 204, 124, 212, // 2050
            202, 121, 209, 129, 217, 205, 126, 214, 203, 123, // 2060
            211, 131, 219, 207, 127, 215}; // 2070
    private static final int LUNAR_FROM = 2026;

    /** The holiday of this day; null for an ordinary one. */
    static RealHoliday on(LocalDate day) {
        for (RealHoliday holiday : values()) {
            if (holiday.holds(day)) {
                return holiday;
            }
        }
        return null;
    }

    /**
     * The holiday to show instead of this mood's fire: only the calm one gives way, so a holiday never hides a trouble.
     * Null for the mood's own fire.
     */
    static RealHoliday over(String mood, boolean holidays, RealHoliday today) {
        return holidays && BookStyle.mood(mood).equals(BookStyle.CALM) ? today : null;
    }

    private boolean holds(LocalDate day) {
        int date = day.getMonthValue() * 100 + day.getDayOfMonth();
        return switch (this) {
            case VALENTINE -> date == 214;
            case PATRICK -> date == 317;
            case FOOLS -> date == 401;
            case MINECRAFT -> date == 517;
            case PIRATE -> date == 919;
            case HALLOWEEN -> date >= 1031 && date <= 1102;
            case LUNAR -> week(lunar(day.getYear()), day);
            case EASTER -> week(easter(day.getYear()).minusDays(WEEK - 1), day);
            case PRIDE -> date >= 622 && date <= 628;
            case NEWYEAR -> date >= 1201 || date <= 107;
        };
    }

    private static boolean week(LocalDate first, LocalDate day) {
        return first != null && !day.isBefore(first) && ChronoUnit.DAYS.between(first, day) < WEEK;
    }

    /** The first day of the lunar year; null outside the table. */
    static LocalDate lunar(int year) {
        int row = year - LUNAR_FROM;
        return row < 0 || row >= LUNAR_FIRST.length ? null : LocalDate.of(year, LUNAR_FIRST[row] / 100, LUNAR_FIRST[row] % 100);
    }

    /** Easter Sunday of the Western churches, by the anonymous Gregorian algorithm (Meeus, Jones, Butcher). */
    static LocalDate easter(int year) {
        int a = year % 19;
        int b = year / 100;
        int c = year % 100;
        int h = (19 * a + b - b / 4 - (b - (b + 8) / 25 + 1) / 3 + 15) % 30;
        int l = (32 + 2 * (b % 4) + 2 * (c / 4) - h - c % 4) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int n = h + l - 7 * m + 114;
        return LocalDate.of(year, n / 31, n % 31 + 1);
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Its fire; April Fools' is the calm one, drawn upside down. */
    ResourceLocation picture() {
        return this == FOOLS ? BookStyle.CALM : BookStyle.picture("hearth_" + id());
    }

    /** The key of its greeting. */
    String greeting() {
        return "hearthvalley.hearth." + id();
    }
}
