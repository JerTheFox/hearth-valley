package me.bytefox.hearthvalley.calendar;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.api.event.CalendarDayStarted;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.feed.Feed;
import me.bytefox.hearthvalley.gifts.GiftService;
import me.bytefox.hearthvalley.mood.ColonyMoods;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;

/**
 * Holidays in the colonies: on a holiday the village is in a festive mood for the day (the Night of Remembrance is
 * quiet) and the feed keeps it; on the day some gifts are a treat. The morning's bell is {@link MorningNotice}'s.
 * Server thread only.
 */
public final class Holidays implements GiftService.Treats {
    /** The mood table's occasion of a festive day. */
    public static final String FESTIVE = "holiday";

    /** How many colonists each player can bring a treat on a holiday, in each colony. */
    public static final int TREATS = 5;

    private final ColonyCalendar calendar;
    private final ColonyMoods moods;
    private final Feed feed;
    /** Whether holidays touch the game (the server's switch). */
    private java.util.function.BooleanSupplier on = () -> true;

    public Holidays(ColonyCalendar calendar, ColonyMoods moods, Feed feed, ModEvents events) {
        this.calendar = calendar;
        this.moods = moods;
        this.feed = feed;
        events.on(CalendarDayStarted.class, started -> calendar.holiday(ColonyKey.of(started.colony()), started.date())
                .ifPresent(holiday -> begin(started.colony(), holiday)));
    }

    /** The server's switch: off, holidays are only a date, words and the bell. */
    public void on(java.util.function.BooleanSupplier on) {
        this.on = on;
    }

    /** The morning's bell and line come from {@link MorningNotice}. */
    private void begin(IColony colony, Holiday holiday) {
        if (holiday.festive() && on.getAsBoolean()) {
            moods.raise(colony, FESTIVE, List.of(), Set.of());
        }
        feed.add(ColonyKey.of(colony), "holiday." + holiday.id(), List.of(), List.of());
    }

    /** The holiday kept in the colony today, if any. */
    public Optional<Holiday> today(IColony colony) {
        return calendar.holiday(ColonyKey.of(colony));
    }

    /** Whether the gift is one of today's holiday's favourites in the colony: a treat. */
    public boolean favoured(IColony colony, ItemStack stack) {
        return on.getAsBoolean() && today(colony).map(holiday -> favours(holiday, stack)).orElse(false);
    }

    @Override
    public boolean favoured(ICitizenData citizen, UUID player, ItemStack stack) {
        IColony colony = citizen.getColony();
        return favoured(colony, stack) && (treatsLeft(colony, player) > 0 || treated(colony, player).contains(Citizens.key(citizen)));
    }

    @Override
    public void given(ICitizenData citizen, UUID player) {
        calendar.festival(ColonyKey.of(citizen.getColony())).ifPresent(festival -> {
            festival.treated.computeIfAbsent(player, id -> new HashSet<>()).add(Citizens.key(citizen));
            calendar.data().setDirty();
        });
    }

    /** How many more colonists the player can bring one of today's treats in the colony; -1 on a day without treats. */
    public int treatsLeft(IColony colony, UUID player) {
        return !on.getAsBoolean() || today(colony).map(holiday -> holiday.favours().isEmpty()).orElse(true) ? -1
                : Math.max(0, TREATS - treated(colony, player).size());
    }

    private Set<String> treated(IColony colony, UUID player) {
        return calendar.festival(ColonyKey.of(colony)).map(festival -> festival.treated.getOrDefault(player, Set.of())).orElse(Set.of());
    }

    static boolean favours(Holiday holiday, ItemStack stack) {
        for (String favour : holiday.favours()) {
            try {
                if (favour.equals("food") ? HarvestDay.wholesome(stack)
                        : favour.startsWith("#") ? stack.is(TagKey.create(Registries.ITEM, ResourceLocation.parse(favour.substring(1))))
                        : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(favour)) {
                    return true;
                }
            } catch (RuntimeException e) {
                // A broken entry in a server's own file favours nothing.
            }
        }
        return false;
    }
}
