package me.bytefox.hearthvalley.calendar;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.api.event.TitleReceived;
import me.bytefox.hearthvalley.bonus.ColonyLife;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;

/**
 * The titles holidays give, each for its own time by the colony's calendar, which stands still while nobody is there. A
 * title goes by the holiday's id, or that and more after a dot if the holiday gives several; its words are
 * {@code hearthvalley.holiday.<title>.title} and {@code .title.tip}. A colonist may have several. Saved with the
 * calendar; a colonist who is gone takes theirs along. Server thread only.
 */
public final class Honors {
    /** A colonist and a title they have. */
    public record Title(ICitizenData citizen, String title) {
    }

    /** How long a title lasts that goes on till its holiday comes round again. */
    static final int YEAR = 0;

    /** Whose a title is, by {@link Citizens#key}, the calendar day of the holiday it is from and for how many days, or {@link #YEAR}. */
    record Honor(String citizen, int day, int days) {
    }

    private final ColonyCalendar calendar;
    private final ModEvents events;
    /** Whether holidays touch the game (the server's switch). */
    private BooleanSupplier on = () -> true;
    /** How much faster whoever has a title learns their job, by title. */
    private final Map<String, Double> learning = new HashMap<>();
    /** How much more health a guard with the title has, by title. */
    private final Map<String, Double> health = new HashMap<>();
    private ColonyLife life;

    public Honors(ColonyCalendar calendar, ModEvents events) {
        this.calendar = calendar;
        this.events = events;
    }

    /** The server's switch: off, nobody has a title. */
    public void on(BooleanSupplier on) {
        this.on = on;
    }

    /** Colonists have what their titles give from now on. */
    public void work(ColonyLife life) {
        this.life = life;
        life.titles(citizen -> most(learning, citizen), citizen -> most(health, citizen));
    }

    /** @param share how much faster whoever has the title learns the main skill of their job, over what anybody can reach */
    public void learns(String title, double share) {
        learning.put(title, share);
    }

    /** @param share how much more health a guard with the title has, over the colony's own; nothing for anyone else */
    public void strengthens(String title, double share) {
        health.put(title, share);
    }

    /** The most any one of the colonist's titles gives: they don't add up. */
    private double most(Map<String, Double> shares, ICitizenData citizen) {
        return titles(citizen).stream().mapToDouble(title -> shares.getOrDefault(title, 0.0)).max().orElse(0);
    }

    /** What the title gives on this server, in per cent: learning, or a guard's health; 0 for nothing. */
    int percent(String title) {
        return life == null ? 0 : life.percent(learning.getOrDefault(title, health.getOrDefault(title, 0.0)));
    }

    /**
     * The title goes to the colonist for a year, from whoever had it. {@code day} is the calendar day of the holiday itself,
     * {@code player} the mayor who chose them, null for nobody.
     */
    void award(IColony colony, String title, ICitizenData citizen, int day, UUID player) {
        calendar.data().clock(ColonyKey.of(colony)).honors.remove(title);
        grant(colony, title, citizen, day, YEAR, player);
    }

    /** The colonist gets the title as well as those who have it already, for so many calendar days from the holiday on. */
    void grant(IColony colony, String title, ICitizenData citizen, int day, int days, UUID player) {
        CalendarData.Clock clock = calendar.data().clock(ColonyKey.of(colony));
        List<Honor> holders = clock.honors.computeIfAbsent(title, id -> new ArrayList<>());
        holders.removeIf(one -> one.citizen().equals(Citizens.key(citizen)) || !lasts(one, clock.day));
        holders.add(new Honor(Citizens.key(citizen), day, days));
        calendar.data().setDirty();
        events.post(new TitleReceived(citizen, title, player));
    }

    private boolean lasts(Honor honor, int today) {
        return today >= honor.day() && today < honor.day() + length(honor);
    }

    /** For how many calendar days the title lasts. */
    private int length(Honor honor) {
        return honor.days() == YEAR ? calendar.table().yearDays() : honor.days();
    }

    /**
     * For {@code /hvdebug title}: the colonist gets the title today, for {@code days} besides those who have it, or for
     * {@link #YEAR} from whoever had it; nothing else of its holiday happens. False if the calendar hasn't begun or
     * holidays are switched off.
     */
    public boolean giveNow(ICitizenData citizen, String title, int days) {
        IColony colony = citizen.getColony();
        int today = calendar.date(ColonyKey.of(colony)).map(CalendarDate::day).orElse(-1);
        if (today < 0 || !on.getAsBoolean()) {
            return false;
        }
        if (days == YEAR) {
            award(colony, title, citizen, today, null);
        } else {
            grant(colony, title, citizen, today, days, null);
        }
        return true;
    }

    /** For {@code /hvdebug title}: the colonist has the title no more; whether they had it. */
    public boolean takeNow(ICitizenData citizen, String title) {
        if (!titles(citizen).contains(title)) {
            return false;
        }
        calendar.data().clock(ColonyKey.of(citizen.getColony())).honors.get(title).removeIf(honor -> honor.citizen().equals(Citizens.key(citizen)));
        calendar.data().setDirty();
        return true;
    }

    /** For {@code /hvdebug title}: everyone who has a title now, and for how many calendar days yet. */
    public List<String> state(IColony colony) {
        CalendarData.Clock clock = calendar.data().existing(ColonyKey.of(colony));
        return titles(colony).stream().map(title -> {
            Honor honor = clock.honors.get(title.title()).stream().filter(one -> one.citizen().equals(Citizens.key(title.citizen())))
                    .findFirst().orElseThrow();
            return title.citizen().getName() + ": " + title.title() + ", days left " + (honor.day() + length(honor) - clock.day);
        }).toList();
    }

    /** The titles the colonist has now. */
    public List<String> titles(ICitizenData citizen) {
        return titles(citizen.getColony()).stream().filter(title -> title.citizen().getId() == citizen.getId()).map(Title::title).toList();
    }

    /** Everyone in the colony who has a title now, once for each. */
    public List<Title> titles(IColony colony) {
        CalendarData.Clock clock = calendar.data().existing(ColonyKey.of(colony));
        if (clock == null || clock.honors.isEmpty() || !on.getAsBoolean()) {
            return List.of();
        }
        return clock.honors.entrySet().stream().flatMap(one -> one.getValue().stream().filter(honor -> lasts(honor, clock.day))
                .map(honor -> new Title(Citizens.of(colony, honor.citizen()), one.getKey()))).filter(title -> title.citizen() != null).toList();
    }
}
