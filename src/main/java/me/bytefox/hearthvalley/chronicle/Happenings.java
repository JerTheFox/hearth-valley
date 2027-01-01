package me.bytefox.hearthvalley.chronicle;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;

import com.minecolonies.api.colony.ICitizenData;
import com.minecolonies.api.colony.IColony;
import me.bytefox.hearthvalley.api.FeedEntry;
import me.bytefox.hearthvalley.api.event.BouquetGiven;
import me.bytefox.hearthvalley.api.event.ColonistBondTurned;
import me.bytefox.hearthvalley.api.event.ColonistCared;
import me.bytefox.hearthvalley.api.event.FeedEntryAdded;
import me.bytefox.hearthvalley.api.event.FriendshipLevelReached;
import me.bytefox.hearthvalley.api.event.RequestDone;
import me.bytefox.hearthvalley.api.event.RequestHandedIn;
import me.bytefox.hearthvalley.api.event.TitleReceived;
import me.bytefox.hearthvalley.calendar.RemembranceDay;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.events.ModEvents;

/** Writes into the {@link VillageChronicle} what the mod's own events tell. Server thread only. */
public final class Happenings {
    private static final String RECONCILE = "reconcile";

    private final VillageChronicle chronicle;
    /** The two a request to reconcile is about, by its id; empty if one of them is gone. */
    private final Function<RequestDone, List<ICitizenData>> sides;

    public Happenings(VillageChronicle chronicle, Function<RequestDone, List<ICitizenData>> sides, ModEvents events, RemembranceDay remembrance) {
        this.chronicle = chronicle;
        this.sides = sides;
        events.on(TitleReceived.class, this::title);
        events.on(FeedEntryAdded.class, added -> helped(added.entry()));
        events.on(ColonistBondTurned.class, turned -> {
            if (!turned.friends()) {
                both(Kind.QUARREL, turned.first(), turned.second(), null);
            }
        });
        events.on(RequestDone.class, this::done);
        events.on(BouquetGiven.class, bouquet -> {
            if (bouquet.outcome().equals("peace")) {
                both(Kind.RECONCILED, bouquet.from(), bouquet.to(), bouquet.player());
            }
        });
        events.on(RequestHandedIn.class, this::handedIn);
        events.on(FriendshipLevelReached.class, reached -> {
            if (reached.level().equals("best")) {
                one(Kind.BEST_FRIEND, reached.citizen(), reached.player());
            }
        });
        events.on(ColonistCared.class, cared -> {
            if (cared.kind().equals(ColonistCared.DEFEND)) {
                one(Kind.DEFENDED, cared.citizen(), cared.player());
            }
        });
        remembrance.onLit(this::candle);
    }

    private void one(Kind kind, ICitizenData citizen, UUID mayor) {
        chronicle.write(citizen.getColony(), kind, List.of(chronicle.person(citizen).number()), mayor, 0);
    }

    /** Of two alike, whoever is named first: the same two are always written the same. */
    private void both(Kind kind, ICitizenData first, ICitizenData second, UUID mayor) {
        chronicle.write(first.getColony(), kind, Stream.of(first, second).map(chronicle::person).map(Person::number)
                .sorted(Comparator.naturalOrder()).toList(), mayor, 0);
    }

    private void title(TitleReceived received) {
        switch (received.title()) {
            case "fair" -> one(Kind.FAIR, received.citizen(), received.player());
            case "tournament" -> one(Kind.TOURNAMENT, received.citizen(), received.player());
            default -> {
            }
        }
    }

    /** On the Founding Day the feed names the newcomer first, then who will help them. */
    private void helped(FeedEntry entry) {
        if (!entry.kind().equals("holiday.founding.craft") && !entry.kind().equals("holiday.founding.neighbors") || entry.citizens().size() < 2) {
            return;
        }
        IColony colony = Citizens.colony(entry.colony());
        if (colony == null) {
            return;
        }
        ICitizenData newcomer = colony.getCitizenManager().getCivilian(entry.citizens().get(0));
        ICitizenData helper = colony.getCitizenManager().getCivilian(entry.citizens().get(1));
        if (newcomer != null && helper != null) {
            chronicle.write(colony, Kind.HELPED, List.of(chronicle.person(helper).number(), chronicle.person(newcomer).number()), null, 0);
        }
    }

    private void done(RequestDone done) {
        if (done.kind().equals(RECONCILE)) {
            List<ICitizenData> two = sides.apply(done);
            if (two.size() == 2) {
                both(Kind.RECONCILED, two.get(0), two.get(1), done.player());
            }
        }
    }

    /** Peace is told of already. */
    private void handedIn(RequestHandedIn handed) {
        if (handed.difficulty().equals("hard") && !handed.kind().equals(RECONCILE)) {
            one(Kind.HARD_REQUEST, handed.citizen(), handed.player());
        }
    }

    private void candle(IColony colony, RemembranceDay.Lit lit) {
        chronicle.write(colony, Kind.CANDLE, List.of(chronicle.departed(colony, lit.departed(), lit.name(), lit.day(), lit.job()).number()), lit.mayor(), 0);
    }
}
