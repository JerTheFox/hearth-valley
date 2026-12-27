package me.bytefox.hearthvalley.calendar;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.api.event.CalendarDayStarted;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * What a new calendar day tells the members standing in the colony, in a line over the hotbar: today's holiday (with
 * the bell), tomorrow's, and whose birthday it is today among those each player knows the birthday of. A holiday's line
 * stays in the chat too, and whoever comes to the colony later that day hears of it then.
 */
public final class MorningNotice {
    private final ColonyCalendar calendar;
    private final Birthdays birthdays;
    private final List<HolidayActivity> activities;
    private final Supplier<Collection<ServerPlayer>> players;
    /** Whether holidays touch the game (the server's switch). */
    private BooleanSupplier on = () -> true;

    public MorningNotice(ColonyCalendar calendar, Birthdays birthdays, List<HolidayActivity> activities, ModEvents events,
                         Supplier<Collection<ServerPlayer>> players) {
        this.activities = activities;
        this.calendar = calendar;
        this.birthdays = birthdays;
        this.players = players;
        events.on(CalendarDayStarted.class, started -> tell(started.colony(), started.date()));
    }

    /** The server's switch: off, the bell names the day and promises nothing. */
    public void on(BooleanSupplier on) {
        this.on = on;
    }

    /** Every {@link ColonyCalendar#CHECK} ticks: members who came to a colony after its holiday began hear the bell now, once. */
    public void check(Collection<ServerPlayer> players) {
        for (ServerPlayer player : players) {
            try {
                IColony colony = Colonies.at(player);
                if (colony == null || Colonies.role(player, colony) == Colonies.Role.OTHER) {
                    continue;
                }
                if (calendar.festival(ColonyKey.of(colony)).map(festival -> !festival.told.contains(player.getUUID())).orElse(false)) {
                    CalendarDate date = calendar.date(ColonyKey.of(colony)).orElseThrow();
                    tell(player, colony, date, born(colony, date));
                }
            } catch (RuntimeException e) {
                HearthValley.LOGGER.warn("Could not tell {} about the holiday", player.getName().getString(), e);
            }
        }
    }

    /**
     * For {@code /hvdebug bell}: the morning of today's holiday, or of the next one kept in the colony, rung now; which
     * one, or empty when the colony keeps none (no calendar yet).
     */
    public Optional<String> bell(IColony colony) {
        Optional<CalendarDate> today = calendar.date(ColonyKey.of(colony));
        if (today.isEmpty()) {
            return Optional.empty();
        }
        int yearDays = today.get().seasonDays() * 4;
        for (int in = 0; in < yearDays; in++) {
            CalendarDate date = new CalendarDate(today.get().day() + in, today.get().seasonDays());
            Optional<Holiday> holiday = calendar.holiday(ColonyKey.of(colony), date);
            if (holiday.isPresent()) {
                tell(colony, date);
                return Optional.of(holiday.get().id());
            }
        }
        return Optional.empty();
    }

    /** The line and the bell for the members standing in the colony, as on the morning of that date. */
    private void tell(IColony colony, CalendarDate date) {
        List<ICitizenData> born = born(colony, date);
        for (ServerPlayer player : players.get()) {
            try {
                if (Colonies.at(player) == colony && Colonies.role(player, colony) != Colonies.Role.OTHER) {
                    tell(player, colony, date, born);
                }
            } catch (RuntimeException e) {
                HearthValley.LOGGER.warn("Could not tell {} about the day", player.getName().getString(), e);
            }
        }
    }

    private List<ICitizenData> born(IColony colony, CalendarDate date) {
        return colony.getCitizenManager().getCitizens().stream()
                .filter(citizen -> birthdays.birthday(citizen).map(day -> day == date.dayOfYear()).orElse(false)).toList();
    }

    private void tell(ServerPlayer player, IColony colony, CalendarDate date, List<ICitizenData> born) {
        ColonyKey key = ColonyKey.of(colony);
        Optional<Holiday> today = calendar.holiday(key, date);
        List<Component> parts = new ArrayList<>();
        today.ifPresent(h -> parts.add(Component.translatable("hearthvalley.holiday.today", name(h))));
        calendar.holiday(key, new CalendarDate(date.day() + 1, date.seasonDays()))
                .ifPresent(h -> parts.add(Component.translatable("hearthvalley.holiday.tomorrow", name(h))));
        List<String> known = born.stream().filter(citizen -> birthdays.knows(citizen, player.getUUID())).map(ICitizenData::getName).toList();
        if (!known.isEmpty()) {
            parts.add(Component.translatable("hearthvalley.birthday.today", String.join(", ", known)));
        }
        if (parts.isEmpty()) {
            return;
        }
        Component line = parts.get(0).copy();
        for (int i = 1; i < parts.size(); i++) {
            line = line.copy().append(" · ").append(parts.get(i));
        }
        player.displayClientMessage(line, true);
        if (today.isPresent()) {
            // The Night of Remembrance is a quiet one.
            if (!today.get().id().equals(RemembranceDay.HOLIDAY)) {
                player.playNotifySound(SoundEvents.BELL_BLOCK, SoundSource.AMBIENT, 1, 1);
            }
            player.sendSystemMessage(chat(colony, player.getUUID(), today.get().id()));
            calendar.festival(key).filter(festival -> festival.day == date.day()).ifPresent(festival -> {
                festival.told.add(player.getUUID());
                calendar.data().setDirty();
            });
        }
    }

    /** What there is to do today for this player, in words of its own for each holiday and for where they are with it. */
    private Component chat(IColony colony, UUID player, String holiday) {
        if (!on.getAsBoolean()) {
            return Component.translatable("hearthvalley.feed.holiday." + holiday);
        }
        String words = "hearthvalley.holiday." + holiday + ".chat";
        return HolidayActivity.of(activities, holiday).map(activity -> {
            MayorBook.Festivity today = activity.page(colony, player);
            List<MayorBook.Somebody> people = today == null ? List.of() : today.people();
            return Component.translatable(words + "." + activity.chat(today), people.stream().map(MayorBook.Somebody::name).toArray());
        }).orElseGet(() -> Component.translatable(words));
    }

    private static Component name(Holiday holiday) {
        return Component.translatable("hearthvalley.holiday." + holiday.id());
    }
}
