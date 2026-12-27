package me.bytefox.hearthvalley.calendar;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.talk.TalkCalendar;
import me.bytefox.hearthvalley.talk.TalkMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** The colony calendar as the talk menu sees it: birthdays and today's holiday. */
public final class CalendarTalk implements TalkCalendar {
    private final ColonyCalendar calendar;
    private final Birthdays birthdays;
    private final List<HolidayActivity> activities;
    private final Honors honors;
    private final FriendshipService friendship;

    public CalendarTalk(ColonyCalendar calendar, Birthdays birthdays, List<HolidayActivity> activities, Honors honors, FriendshipService friendship) {
        this.friendship = friendship;
        this.honors = honors;
        this.calendar = calendar;
        this.birthdays = birthdays;
        this.activities = activities;
    }

    /** A date in words without the year, as colonists say it: "summer, day 14". */
    public static Component words(CalendarDate date) {
        return Component.translatable("hearthvalley.date." + CalendarDate.SEASONS[date.season()], date.dayOfSeason());
    }

    @Override
    public boolean mayGreet(ICitizenData citizen, UUID player) {
        return birthdays.mayGreet(citizen, player);
    }

    @Override
    public boolean greet(ICitizenData citizen, UUID player) {
        if (!birthdays.greet(citizen, player)) {
            return false;
        }
        friendship.spoke(citizen, player);
        return true;
    }

    @Override
    public Optional<Component> untold(ICitizenData citizen, UUID player) {
        return birthdays.knows(citizen, player) ? Optional.empty() : birthdays.date(citizen).map(CalendarTalk::words);
    }

    @Override
    public void learn(ICitizenData citizen, UUID player) {
        birthdays.learn(citizen, player);
    }

    @Override
    public Optional<String> holiday(IColony colony) {
        return calendar.holiday(ColonyKey.of(colony)).map(Holiday::id);
    }

    @Override
    public List<String> titles(ICitizenData citizen) {
        return honors.titles(citizen);
    }

    @Override
    public List<String> festive(ICitizenData citizen, UUID player) {
        return activities.stream().flatMap(activity -> activity.options(citizen, player).stream()).toList();
    }

    @Override
    public Optional<String> opening(ICitizenData citizen, UUID player) {
        return activities.stream().flatMap(activity -> activity.opening(citizen, player).stream()).findFirst();
    }

    @Override
    public List<String> choices(ICitizenData citizen, UUID player, String option) {
        return activities.stream().flatMap(activity -> activity.choices(citizen, player, option).stream()).toList();
    }

    @Override
    public Optional<TalkMenu.Answer> answer(ICitizenData citizen, ServerPlayer player, String option) {
        Optional<TalkMenu.Answer> answer = activities.stream().flatMap(activity -> activity.answer(citizen, player, option).stream()).findFirst();
        // An empty one is for what the menu no longer offers.
        answer.filter(said -> !said.occasion().isEmpty()).ifPresent(said -> friendship.spoke(citizen, player.getUUID()));
        return answer;
    }
}
