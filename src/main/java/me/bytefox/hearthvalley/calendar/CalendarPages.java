package me.bytefox.hearthvalley.calendar;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.colony.ColonyKey;

/**
 * The calendar as the mayor's book shows it: a colony's date and holiday today, the year's holidays and the birthdays
 * of the colonists the player knows the birthday of, what this year and the last brought, the departed; and a
 * colonist's birthday on their album page.
 */
public final class CalendarPages {
    private final ColonyCalendar calendar;
    private final Birthdays birthdays;
    private final List<HolidayActivity> activities;
    private final Honors honors;

    public CalendarPages(ColonyCalendar calendar, Birthdays birthdays, List<HolidayActivity> activities, Honors honors) {
        this.honors = honors;
        this.calendar = calendar;
        this.birthdays = birthdays;
        this.activities = activities;
    }

    public MayorBook.Calendar page(IColony colony, UUID player) {
        int seasonDays = calendar.table().seasonDays();
        var date = calendar.date(ColonyKey.of(colony));
        if (date.isEmpty()) {
            return new MayorBook.Calendar(colony.getName(), colony.getID(), null, false, "", seasonDays, List.of(), List.of(), year(colony, player, false, 0),
                    year(colony, player, true, 0), List.of(), null, List.of(), List.of());
        }
        CalendarDate now = date.get();
        // The holidays by day of the year: the days left of it as this year keeps them, those behind as this year did or
        // the next one will (Founding Day in the first year). The Night of Remembrance only once someone has died.
        List<MayorBook.Day> holidays = new ArrayList<>();
        int yearStart = (now.year() - 1) * now.seasonDays() * 4;
        for (int day = 0; day < now.seasonDays() * 4; day++) {
            int at = day;
            int next = yearStart + day < now.day() ? now.seasonDays() * 4 : 0;
            calendar.holiday(ColonyKey.of(colony), new CalendarDate(yearStart + day, now.seasonDays()))
                    .or(() -> calendar.holiday(ColonyKey.of(colony), new CalendarDate(yearStart + at + next, now.seasonDays())))
                    .ifPresent(h -> holidays.add(new MayorBook.Day(at, h.id())));
        }
        List<MayorBook.Birthday> known = new ArrayList<>();
        for (ICitizenData citizen : colony.getCitizenManager().getCitizens()) {
            if (birthdays.knows(citizen, player)) {
                birthdays.birthday(citizen).ifPresent(day -> known.add(new MayorBook.Birthday(day, citizen.getId())));
            }
        }
        known.sort(Comparator.comparingInt(MayorBook.Birthday::day).thenComparing(MayorBook.Birthday::citizenId));
        return new MayorBook.Calendar(colony.getName(), colony.getID(), new MayorBook.Date(now.season(), now.dayOfSeason(), now.year()),
                calendar.today(ColonyKey.of(colony)).isPresent(), calendar.holiday(ColonyKey.of(colony)).map(Holiday::id).orElse(""), now.seasonDays(),
                List.copyOf(holidays), List.copyOf(known), year(colony, player, false, now.year()), year(colony, player, true, now.year() - 1),
                calendar.departed(ColonyKey.of(colony)), festivity(colony, player),
                past(ColonyKey.of(colony)),
                honors.titles(colony).stream().map(title -> new MayorBook.Title(title.citizen().getId(), title.title(),
                        honors.percent(title.title()))).toList());
    }

    /** What the colony's holidays are remembered for, oldest first. */
    public List<MayorBook.Past> past(ColonyKey colony) {
        return calendar.chronicle(colony).stream().map(entry -> new MayorBook.Past(entry.year(), entry.holiday(), entry.event(), entry.names())).toList();
    }

    private MayorBook.Festivity festivity(IColony colony, UUID player) {
        return activities.stream().map(activity -> activity.page(colony, player)).filter(Objects::nonNull).findFirst().orElse(null);
    }

    /** This year or the last in the colony, with the birthdays the player wished well that year. */
    private MayorBook.Year year(IColony colony, UUID player, boolean last, int yearNumber) {
        int[] t = calendar.year(ColonyKey.of(colony), last);
        return new MayorBook.Year(t[0], t[1], t[2], t[3], t[4], calendar.data().wished(ColonyKey.of(colony), player, yearNumber));
    }

    /** Whether it is the colonist's birthday today and the player knows it: the cake by their name in the book. */
    public boolean birthdayToday(ICitizenData citizen, UUID player) {
        return birthdays.today(citizen) && birthdays.knows(citizen, player);
    }

    /** The colonist's birthday for their album page, if the player knows it; the year left out. */
    public MayorBook.Date birthday(ICitizenData citizen, UUID player) {
        if (!birthdays.knows(citizen, player)) {
            return null;
        }
        return birthdays.date(citizen).map(date -> new MayorBook.Date(date.season(), date.dayOfSeason(), 0)).orElse(null);
    }

    /** What a mayor asked for on a holiday's page, for that holiday to say; false for anyone else, or on any other day. */
    public boolean ask(IColony colony, net.minecraft.server.level.ServerPlayer player, String what) {
        return colony != null && me.bytefox.hearthvalley.colony.Colonies.mayors(colony).contains(player.getUUID()) && activities.stream()
                .filter(one -> calendar.festival(ColonyKey.of(colony), one.holiday()).isPresent()).anyMatch(one -> one.ask(colony, player, what));
    }
}
