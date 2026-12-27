package me.bytefox.hearthvalley.client;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.IntFunction;

import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.book.MayorBook.Asked;
import me.bytefox.hearthvalley.book.MayorBook.Standing;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.requests.Ending;
import me.bytefox.hearthvalley.requests.HuntErrand;
import me.bytefox.hearthvalley.requests.ReconcileErrand;
import net.minecraft.network.chat.Component;

/**
 * The requests of the book put in order, and the words for them; how they are drawn is {@link RequestsTab}'s.
 *
 * @param mine   the player's own, what can't wait on top, and at the bottom those that ended today without a reward
 * @param free   the nearest first, for the player has to walk to them; those whose place isn't known last
 * @param others taken by other players
 */
record RequestList(List<Asked> mine, List<Asked> free, List<Asked> others) {
    private static final String KEY = "hearthvalley.book.request.";
    /** Kinds with words of their own before what is asked. */
    private static final Set<String> KINDS = Set.of("check_on", "deliver", "bring", "reconcile", "hunt");
    private static final char UNBROKEN = '\u00a0';

    /** @param places where a colonist is, by number; null for unknown */
    static RequestList of(List<Asked> all, IntFunction<MayorBook.Place> places) {
        return new RequestList(
                all.stream().filter(asked -> asked.standing() != Standing.FREE && asked.standing() != Standing.OTHERS)
                        .sorted(Comparator.comparingInt(RequestList::rank).thenComparingInt(Asked::due)).toList(),
                all.stream().filter(asked -> asked.standing() == Standing.FREE).sorted(Comparator.comparingInt(asked -> away(places.apply(asked.author())))).toList(),
                all.stream().filter(asked -> asked.standing() == Standing.OTHERS).toList());
    }

    private static int away(MayorBook.Place place) {
        return place == null || place.away() < 0 ? Integer.MAX_VALUE : place.away();
    }

    private static int rank(Asked asked) {
        return urgent(asked) ? 0 : asked.standing() == Standing.DONE ? 1 : asked.standing() == Standing.MINE ? 2 : 3;
    }

    /** How many count against the most a player can have taken. */
    int taken() {
        return (int) mine.stream().filter(RequestList::open).count();
    }

    /** Not over yet: its author can still be found and has something to give. */
    static boolean open(Asked asked) {
        return asked.standing() != Standing.FAILED && asked.standing() != Standing.CLOSED;
    }

    /** The player's own with its last day tomorrow or today. */
    static boolean urgent(Asked asked) {
        return asked.standing() == Standing.MINE && asked.due() <= 1;
    }

    /** "today", "tomorrow", "3d". */
    static Component when(int due) {
        return due <= 0 ? Component.translatable("hearthvalley.book.visit.short.today") : due == 1 ? Component.translatable("hearthvalley.book.calendar.tomorrow")
                : Component.translatable("hearthvalley.book.visit.short.days", due);
    }

    /**
     * The row on the home page.
     *
     * @param mine left out where a reward waits, as 0
     * @param news what comes first today: a term nearly up, or rewards that wait; null for neither
     */
    record Home(int free, int mine, Component news, boolean late) {
    }

    /** Null when there is nothing for the player to do. */
    Home home() {
        int taken = taken();
        if (free.isEmpty() && taken == 0) {
            return null;
        }
        if (!mine.isEmpty() && urgent(mine.getFirst())) {
            return new Home(free.size(), taken, Component.translatable("hearthvalley.book.requests.home." + (mine.getFirst().due() <= 0 ? "today" : "tomorrow")), true);
        }
        int done = (int) mine.stream().filter(asked -> asked.standing() == Standing.DONE).count();
        return done == 0 ? new Home(free.size(), taken, null, false)
                : new Home(free.size(), 0, Component.translatable("hearthvalley.book.requests.home.done", done), false);
    }

    /** "Bring: Lantern ×6", "Check on: Amy". Those who have lines of their own under it aren't named here. */
    static Component what(Asked asked) {
        if (asked.kind().equals("reconcile") && asked.standing() == Standing.MINE && asked.people().size() > 1) {
            return Component.translatable(KEY + "two");
        }
        // With everything handed over there is nobody left to name, whoever's it is.
        if (asked.kind().equals("deliver") && (asked.standing() == Standing.MINE || asked.what().getString().isEmpty())) {
            return Component.translatable(KEY + "kind.deliver", asked.icon().getHoverName());
        }
        // For a thing to deliver these are the people's names: how many is said on a line of its own.
        Component thing = asked.count() > 1 && !asked.kind().equals("deliver") ? Component.empty().append(asked.what()).append(UNBROKEN + "×" + asked.count())
                : asked.kind().equals("check_on") && asked.people().size() == 1 ? person(asked, asked.people().getFirst()) : asked.what();
        String kind = asked.kind().equals("hunt") && !asked.icon().isEmpty() ? "loot" : asked.kind();
        return KINDS.contains(asked.kind()) ? Component.translatable(KEY + "kind." + kind, thing) : thing;
    }

    private static Component person(Asked asked, MayorBook.Side side) {
        return BookCanvas.person(side.name(), Citizens.inBook(asked.colonyId(), side.citizenId()));
    }

    /** A line of how far it is; {@code done} for what is behind already. */
    record Line(Component words, boolean done) {
    }

    /** How far the player is with it, or how it ended; for a free one how many things several people are to get; nothing for another's. */
    static List<Line> progress(Asked asked) {
        return switch (asked.standing()) {
            case FREE -> severalWait(asked) ? List.of(new Line(Component.translatable(KEY + "all", owed(asked), asked.icon().getCount()), false)) : List.of();
            case OTHERS -> List.of();
            case DONE -> List.of(new Line(Component.translatable(KEY + "done"), true));
            case FAILED -> List.of(new Line(Component.translatable(KEY + "failed"), false));
            case CLOSED -> List.of(new Line(closed(asked), false));
            case MINE -> mine(asked);
        };
    }

    private static List<Line> mine(Asked asked) {
        if (asked.kind().equals("check_on")) {
            return List.of(new Line(Component.translatable(KEY + "unmet"), false));
        }
        List<Line> lines = new ArrayList<>();
        if (!asked.icon().isEmpty()) {
            int count = asked.people().isEmpty() ? asked.count() : owed(asked);
            int have = Math.min(asked.have(), count);
            lines.add(new Line(Component.translatable(KEY + "have", have, count), have >= count));
        }
        if (severalWait(asked)) {
            lines.add(new Line(Component.translatable(KEY + "each", asked.icon().getCount()), false));
        }
        if (asked.kind().equals("hunt") && asked.icon().isEmpty()) {
            lines.add(new Line(Component.translatable(KEY + "killed", asked.have(), asked.count()), false));
        }
        for (MayorBook.Side side : asked.people()) {
            String state = side.done() ? "done" : side.tomorrow() ? "tomorrow" : asked.kind().equals("deliver") ? "owed" : asked.mistakes() == 0 ? "unmet" : "left";
            lines.add(new Line(Component.translatable(KEY + "side." + state, person(asked, side)), side.done()));
        }
        if (asked.mistakes() > 0) {
            lines.add(new Line(Component.translatable(KEY + "mistakes", asked.mistakes(), asked.allowed()), false));
        }
        return lines;
    }

    private static boolean severalWait(Asked asked) {
        return asked.kind().equals("deliver") && waiting(asked) > 1;
    }

    private static int waiting(Asked asked) {
        return (int) asked.people().stream().filter(side -> !side.done()).count();
    }

    /** Of a thing for several people, each is to get as many. */
    private static int owed(Asked asked) {
        return asked.icon().getCount() * waiting(asked);
    }

    private static Component closed(Asked asked) {
        return switch (asked.ending()) {
            case Ending.AUTHOR_GONE -> Component.translatable(KEY + "closed.author", asked.name());
            case Ending.NEEDED_GONE -> Component.translatable(KEY + "closed.needed");
            case HuntErrand.NO_MONSTERS -> Component.translatable(KEY + "closed.monsters");
            case ReconcileErrand.MADE_UP -> Component.translatable(KEY + "closed.peace");
            default -> Component.translatable(KEY + "closed");
        };
    }
}
