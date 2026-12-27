package me.bytefox.hearthvalley.calendar;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.talk.TalkMenu;
import net.minecraft.server.level.ServerPlayer;

/**
 * What a mayor can do on one of the holidays, as the talk menu, the mayor's book and the morning's line ask of it; how it
 * looks to them is its {@link HolidayWords}. On any other day it offers nothing, and with the holidays switched off
 * neither: {@link ColonyCalendar#festival(ColonyKey, String)} sees to both. One that minds a new day listens to
 * {@link me.bytefox.hearthvalley.api.event.CalendarDayStarted} itself, from its constructor: then it is done before the
 * morning's line tells of the day. Named in {@link HolidayActivities} only.
 */
public interface HolidayActivity {
    /** The holiday, by id. */
    String holiday();

    /** What the player can do today and whom it is about; null when it isn't the day, nor the one after with something left to do. */
    MayorBook.Festivity page(IColony colony, UUID player);

    /**
     * Which of the holiday's lines the morning says, the end of {@code hearthvalley.holiday.<holiday>.chat.<…>}; {@code today}
     * is the {@link #page}, null when the debug bell rings for a day still ahead: then as on its morning.
     */
    default String chat(MayorBook.Festivity today) {
        return today == null ? "choose" : today.state();
    }

    /** What the player can say to the colonist today, as menu options with a prefix of the holiday's own; nothing for one that is all in the book. */
    default List<String> options(ICitizenData citizen, UUID player) {
        return List.of();
    }

    /** What there is to choose from after one of the {@link #options}, as options too; empty for one that is said at once. */
    default List<String> choices(ICitizenData citizen, UUID player, String option) {
        return List.of();
    }

    /**
     * The player picked an option: it is done and answered. Empty if it isn't this holiday's or can't be done now: a
     * client could send anything, so it is checked here, not only in {@link #options}.
     */
    default Optional<TalkMenu.Answer> answer(ICitizenData citizen, ServerPlayer player, String option) {
        return Optional.empty();
    }

    /**
     * What the colonist says of something the player has brought them, as an occasion of a line, in place of a greeting.
     * Nobody brings up the holiday themselves: the book and the bell tell of it.
     */
    default Optional<String> opening(ICitizenData citizen, UUID player) {
        return Optional.empty();
    }

    /**
     * A mayor pressed a button of this holiday in their book, today. {@code what} is as the button sent it in
     * {@link me.bytefox.hearthvalley.network.HolidayRequest} and may be anything. Whether it was done.
     */
    default boolean ask(IColony colony, ServerPlayer player, String what) {
        return false;
    }

    /** For {@code /hearthvalley festival}: how it stands with the player, in words, a line each; empty for nothing to tell. */
    default List<String> told(IColony colony, UUID player) {
        return List.of();
    }

    /** For {@code /hvdebug festival}: how it stands with the player, "" for nothing to tell. */
    default String state(IColony colony, UUID player) {
        return "";
    }

    /** The one for this holiday, if it has any. */
    static Optional<HolidayActivity> of(List<HolidayActivity> activities, String holiday) {
        return activities.stream().filter(activity -> activity.holiday().equals(holiday)).findFirst();
    }

    /** The state for {@link #chat}, with how many the book names after it if it is one of these; the bell of a day ahead names nobody. */
    static String counted(MayorBook.Festivity today, String... states) {
        return today == null ? "choose" : List.of(states).contains(today.state()) ? today.state() + "." + today.people().size() : today.state();
    }

    /** A choice of a colonist, {@code <prefix><id>:<kind>:<name>}: the name comes last, whatever is in it. */
    static String choice(String prefix, ICitizenData citizen, String kind) {
        return prefix + citizen.getId() + ":" + kind + ":" + citizen.getName();
    }

    /** The neighbor's id in a {@link #choice} like {@code bouquet.for:<id>:…}, -1 for none: a client could send anything. */
    static int chosen(String option) {
        try {
            return Integer.parseInt(option.split(":")[1]);
        } catch (RuntimeException e) {
            return -1;
        }
    }
}
