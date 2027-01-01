package me.bytefox.hearthvalley.parts;

import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.mood.Mood;
import me.bytefox.hearthvalley.recollection.Recollection;
import me.bytefox.hearthvalley.recollection.Recollections;
import me.bytefox.hearthvalley.talk.TalkMenu;
import me.bytefox.hearthvalley.voice.Barks;
import me.bytefox.hearthvalley.voice.LineBook;

/** What colonists remember aloud of their past in the village. */
public final class RecollectionPart {
    /** A village that feels so has no mind for the past. */
    private static final Set<Mood> TROUBLE = EnumSet.of(Mood.PANIC, Mood.GRIEF, Mood.WORRY, Mood.GLOOM);
    /** The friendship of which the chronicle has "best friends". */
    private static final String BEST = "best";

    public final Recollections recollections;

    RecollectionPart(Outside outside, ModEvents events, FriendshipPart people, VillagePart village, CalendarPart feasts,
                     RequestPart requests, ChroniclePart chronicles) {
        recollections = new Recollections(chronicles.chronicle, feasts.calendar, feasts.pages::past, requests.memory,
                (citizen, player) -> people.friendship.atLeast(people.friendship.level(citizen, player).id(), BEST),
                (citizen, player) -> troubled(citizen, village) || feasts.birthdays.today(citizen)
                        || village.cohesion.grudge(people.friendship.rapport(citizen, player)),
                LineBook.bundled()::has, outside::today, events);
    }

    /** What comes to the colonist's mind instead of the word in passing they had for the player. */
    public Optional<Barks.Past> inPassing(ICitizenData citizen, UUID player, String occasion) {
        return recollections.inPassing(citizen, player, occasion).map(one -> remark(citizen, one));
    }

    /** It as a word in passing. */
    public Barks.Past remark(ICitizenData citizen, Recollection one) {
        return new Barks.Past(one.occasion(), one.names().toArray(), recollections.telling(citizen, one));
    }

    /** What the colonist opens a talk with the player with. */
    public Optional<TalkMenu.Answer> inTalk(ICitizenData citizen, UUID player) {
        return recollections.inTalk(citizen, player)
                .map(one -> new TalkMenu.Answer(one.occasion(), one.names().toArray()).counted(recollections.telling(citizen, one)));
    }

    private static boolean troubled(ICitizenData citizen, VillagePart village) {
        IColony colony = citizen.getColony();
        return colony.getRaiderManager().isRaided() || TROUBLE.contains(village.moods.leading(colony).mood()) || village.grief.grieving(citizen);
    }
}
