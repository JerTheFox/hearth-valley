package me.bytefox.hearthvalley.needs;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.api.event.ColonistDied;
import me.bytefox.hearthvalley.api.event.ColonyDeleted;
import me.bytefox.hearthvalley.bonds.ColonistBonds;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.Birthdays;
import me.bytefox.hearthvalley.calendar.ColonyCalendar;
import me.bytefox.hearthvalley.colony.Colonies;
import me.bytefox.hearthvalley.colony.ColonyKey;
import me.bytefox.hearthvalley.events.ModEvents;
import me.bytefox.hearthvalley.friendship.FriendshipService;
import me.bytefox.hearthvalley.grief.Grief;
import me.bytefox.hearthvalley.needs.facts.ColonyFacts;
import me.bytefox.hearthvalley.needs.kinds.BirthdayTomorrow;
import me.bytefox.hearthvalley.needs.kinds.Grudge;
import me.bytefox.hearthvalley.needs.kinds.Homeless;
import me.bytefox.hearthvalley.needs.kinds.Hungry;
import me.bytefox.hearthvalley.needs.kinds.NeighborGrief;
import me.bytefox.hearthvalley.needs.kinds.NeighborLonely;
import me.bytefox.hearthvalley.needs.kinds.NeighborQuarrel;
import me.bytefox.hearthvalley.needs.kinds.RequestWaiting;
import me.bytefox.hearthvalley.needs.kinds.SickNoHealer;
import me.bytefox.hearthvalley.personality.Archetype;
import me.bytefox.hearthvalley.personality.PersonalityService;
import me.bytefox.hearthvalley.village.Cohesion;
import me.bytefox.hearthvalley.village.Loneliness;
import me.bytefox.hearthvalley.voice.LineBook;
import me.bytefox.hearthvalley.voice.Tone;
import me.bytefox.hearthvalley.voice.Voice;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * Who in the colony needs the mayor and why, in the words of the one who says it. The words stay the same while a need
 * lasts. Requests are noted once a game day ({@link #newDay}), so how long one waits doesn't depend on when the book is
 * opened. Server thread only.
 */
public final class Needs {
    /** How long what a player puts aside stays away: a game day in ticks, however the night is slept through. */
    private static final long ASIDE = 24000;

    /**
     * A need as it is shown: its speaker's name and words as a lang key, "" when there is nobody to say it or no words
     * for it; hidden while the player keeps it aside.
     */
    public record Card(Need need, String speaker, String line, boolean hidden) {
        public Component words() {
            return LineBook.read(line, need.args().toArray());
        }
    }

    private final Supplier<NeedsTable> table;
    private final List<Detector> detectors;
    private final LineBook lines;
    private final PersonalityService personalities;
    private final FriendshipService friendship;
    private final Function<IColony, ColonyFacts> facts;
    private final LongSupplier now;
    private final LongSupplier today;
    /** The needs last shown to each player, by {@code player|colony}: only these can be put aside. */
    private final Map<String, Set<String>> shown = new HashMap<>();
    private NeedsData data = new NeedsData();

    /**
     * @param facts reads the colony from MineColonies
     * @param now   the game time in ticks
     * @param today the mod's day
     */
    public Needs(Supplier<NeedsTable> table, LineBook lines, PersonalityService personalities, FriendshipService friendship,
                 Loneliness loneliness, Cohesion cohesion, ColonistBonds bonds, Grief grief, ColonyCalendar calendar, Birthdays birthdays,
                 Function<IColony, ColonyFacts> facts, LongSupplier now, LongSupplier today,
                 ModEvents events) {
        this.table = table;
        this.detectors = List.of(new SickNoHealer(), new Hungry(), new Grudge(friendship, cohesion), new RequestWaiting(), new Homeless(), new NeighborGrief(grief, bonds),
                new NeighborQuarrel(bonds), new NeighborLonely(loneliness, bonds), new BirthdayTomorrow(calendar, birthdays, bonds));
        this.lines = lines;
        this.personalities = personalities;
        this.friendship = friendship;
        this.facts = facts;
        this.now = now;
        this.today = today;
        events.on(ColonyDeleted.class, deleted -> {
            data.forget(deleted.colony());
            shown.keySet().removeIf(key -> key.endsWith("|" + deleted.colony()));
        });
        events.on(ColonistDied.class, died -> data.forget(ColonyKey.of(died.citizen().getColony()), died.citizen().getId()));
    }

    public void attach(NeedsData data) {
        this.data = data;
        shown.clear();
    }

    /** A new game day: every colony's open requests are noted, and those answered let go. */
    public void newDay() {
        long day = today.getAsLong();
        for (IColony colony : Colonies.all()) {
            Set<String> waiting = new HashSet<>();
            facts.apply(colony).citizens().forEach(citizen -> citizen.requests().forEach(request -> waiting.add("request:" + request)));
            data.waiting(ColonyKey.of(colony), waiting, day);
        }
    }

    /** Everyone who needs the player in the colony, most urgent kind first, the longest waiting first within a kind; not those put aside. */
    public List<Card> cards(IColony colony, UUID player) {
        return all(colony, player).stream().filter(card -> !card.hidden()).toList();
    }

    private List<Card> all(IColony colony, UUID player) {
        ColonyKey id = ColonyKey.of(colony);
        long time = now.getAsLong();
        NeedInput input = new NeedInput(colony, facts.apply(colony), table.get(), today.getAsLong(), (what, day) -> data.since(id, what, day), player);
        List<Need> found = new ArrayList<>();
        for (Detector detector : detectors) {
            found.addAll(detector.detect(input));
        }
        // Stable: what a detector put first stays first among equals.
        found.sort(Comparator.comparing(Need::kind).thenComparing(Comparator.comparingInt(Need::days).reversed()));
        shown.put(player + "|" + id, found.stream().map(Need::id).collect(Collectors.toCollection(HashSet::new)));
        return found.stream().map(need -> {
            ICitizenData speaker = need.speaker() < 0 ? null : colony.getCitizenManager().getCivilian(need.speaker());
            boolean hidden = data.snoozed(player, id, need.id()) > time;
            return speaker == null ? new Card(need, "", "", hidden) : new Card(need, speaker.getName(), line(speaker, need, player), hidden);
        }).toList();
    }

    /** The same as the mayor's book sends it, those put aside among them, marked. */
    public List<MayorBook.Needed> page(IColony colony, UUID player) {
        return all(colony, player).stream().map(card -> new MayorBook.Needed(card.need().kind().key(), card.need().who(), card.need().days(),
                card.line().isEmpty() ? -1 : card.need().speaker(), card.line().isEmpty() ? "" : card.line().substring(LineBook.PREFIX.length()), card.hidden())).toList();
    }

    /**
     * The player puts needs of a colony they have a place in aside, those of them they were last shown; how many.
     *
     * @param colony the one the player means, or null for one there isn't
     */
    public int aside(ServerPlayer player, IColony colony, List<String> needs) {
        if (colony == null || Colonies.role(player, colony) == Colonies.Role.OTHER) {
            return 0;
        }
        return (int) needs.stream().filter(need -> snooze(colony, player.getUUID(), need)).count();
    }

    /**
     * The player puts a need aside for a game day: it comes back then if the trouble is still there. Only one they were
     * last shown, and not what is aside already, so a client can neither fill the server with made-up ids nor put a need
     * off further and further; whether it was.
     */
    public boolean snooze(IColony colony, UUID player, String need) {
        ColonyKey id = ColonyKey.of(colony);
        long time = now.getAsLong();
        if (!shown.getOrDefault(player + "|" + id, Set.of()).contains(need) || data.snoozed(player, id, need) > time) {
            return false;
        }
        data.snooze(player, id, need, time + ASIDE, time);
        return true;
    }

    /** Everything the player put aside in a colony they have a place in comes back now; how much. */
    public int back(ServerPlayer player, IColony colony) {
        return colony == null || Colonies.role(player, colony) == Colonies.Role.OTHER ? 0 : back(colony, player.getUUID());
    }

    /** Everything the player put aside in the colony comes back now; how much (the debug command). */
    public int back(IColony colony, UUID player) {
        return data.back(player, ColonyKey.of(colony));
    }

    /** The speaker's words, in their voice and their friendship with the player; "" without lines. */
    private String line(ICitizenData speaker, Need need, UUID player) {
        Archetype archetype = personalities.archetype(speaker);
        Voice voice = Voice.of(speaker, archetype);
        return lines.fixed(need.kind().occasion(), voice, Tone.of(friendship.rapport(speaker, player)), need.id().hashCode()).orElse("");
    }
}
