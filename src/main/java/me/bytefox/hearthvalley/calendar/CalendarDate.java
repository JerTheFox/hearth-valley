package me.bytefox.hearthvalley.calendar;

/**
 * A day of a colony's calendar: {@code day} counts the colony's days from 0, the first day of spring of year 1; a year
 * is four seasons of {@code seasonDays} days.
 */
public record CalendarDate(int day, int seasonDays) {
    public static final String[] SEASONS = {"spring", "summer", "autumn", "winter"};

    public int year() {
        return day / (4 * seasonDays) + 1;
    }

    public int dayOfYear() {
        return day % (4 * seasonDays);
    }

    /** 0 spring, 1 summer, 2 autumn, 3 winter. */
    public int season() {
        return dayOfYear() / seasonDays;
    }

    /** The season, counted from the first spring. */
    public int seasons() {
        return day / seasonDays;
    }

    /** From 1. */
    public int dayOfSeason() {
        return dayOfYear() % seasonDays + 1;
    }

    @Override
    public String toString() {
        return SEASONS[season()] + " " + dayOfSeason() + ", year " + year();
    }
}
