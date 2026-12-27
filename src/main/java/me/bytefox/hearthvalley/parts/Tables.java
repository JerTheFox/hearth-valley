package me.bytefox.hearthvalley.parts;

import java.util.List;

import me.bytefox.hearthvalley.calendar.CalendarTable;
import me.bytefox.hearthvalley.care.CareTable;
import me.bytefox.hearthvalley.friendship.FriendshipLevels;
import me.bytefox.hearthvalley.gifts.GiftTastes;
import me.bytefox.hearthvalley.mood.MoodTable;
import me.bytefox.hearthvalley.needs.NeedsTable;
import me.bytefox.hearthvalley.personality.Archetype;
import me.bytefox.hearthvalley.requests.HuntTargets;
import me.bytefox.hearthvalley.requests.RequestTable;
import me.bytefox.hearthvalley.requests.RequestThings;
import me.bytefox.hearthvalley.village.CohesionTable;
import me.bytefox.hearthvalley.voice.Catchphrases;

/** What the content files say now; asked anew each time, as they may be read again. */
public interface Tables {
    List<Archetype> archetypes();

    FriendshipLevels friendship();

    GiftTastes tastes();

    Catchphrases catchphrases();

    CohesionTable cohesion();

    MoodTable moods();

    CareTable care();

    CalendarTable calendar();

    NeedsTable needs();

    RequestTable requests();

    RequestThings requestThings();

    HuntTargets huntTargets();
}
