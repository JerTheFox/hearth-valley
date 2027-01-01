package me.bytefox.hearthvalley.client;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import me.bytefox.hearthvalley.book.ChroniclePages;
import me.bytefox.hearthvalley.book.ChroniclePages.Ask;
import me.bytefox.hearthvalley.book.ChroniclePages.Page;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.network.ChronicleAnswer;
import me.bytefox.hearthvalley.network.ChronicleRequest;

/**
 * The pages of the chronicle an open book has so far. Each is asked for once, when the player turns to it, and kept until
 * the book is closed; also which season's end they haven't read of.
 */
final class ChronicleShelf {
    private record Place(Ask what, int number) {
    }

    private final int colony;
    private final Consumer<ChronicleRequest> server;
    private final Set<Place> asked = new HashSet<>();
    /** Those that came; null for one there isn't. */
    private final Map<Place, Page> pages = new HashMap<>();
    /** Those that came before the chronicle got another chronicler: shown until the new ones come. */
    private final Set<Place> stale = new HashSet<>();
    /** The season whose end the player hasn't read of, counted from the first spring; -1 for none. */
    private int unread;

    /** @param server is asked for pages, and told of what was read */
    ChronicleShelf(MayorBook.Chronicle chronicle, Consumer<ChronicleRequest> server) {
        this.colony = chronicle.colonyId();
        this.unread = chronicle.unread();
        this.server = server;
    }

    /** What the server sent; a page of another book, closed since, is let go. */
    void arrived(ChronicleAnswer answer) {
        if (answer.asked().colonyId() != colony) {
            return;
        }
        Place place = new Place(answer.asked().what(), answer.asked().number());
        pages.put(place, answer.page());
        stale.remove(place);
        if (answer.page() instanceof ChroniclePages.Year year) {
            // Asked for as the one it is, it is that year's too.
            pages.put(new Place(Ask.YEAR, year.year()), year);
            stale.remove(new Place(Ask.YEAR, year.year()));
        }
    }

    /** Who writes the chronicle now, 0 for nobody: with somebody else than on the pages here, each is asked for once more. */
    void chronicler(int number) {
        if (pages.get(new Place(Ask.YEAR, 0)) instanceof ChroniclePages.Year now && number != (now.chronicler() == null ? 0 : now.chronicler().number())) {
            asked.clear();
            stale.addAll(pages.keySet());
        }
    }

    /** The page, asked for the first time; null while it is on its way, and if there is none. */
    private Page page(Ask what, int number) {
        Place place = new Place(what, number);
        if ((!pages.containsKey(place) || stale.contains(place)) && asked.add(place)) {
            server.accept(new ChronicleRequest(colony, what, number));
        }
        return pages.get(place);
    }

    /** A year of the village, 0 for the one it is. */
    ChroniclePages.Year year(int year) {
        return (ChroniclePages.Year) page(Ask.YEAR, year);
    }

    ChroniclePages.Former former() {
        return (ChroniclePages.Former) page(Ask.FORMER, 0);
    }

    ChroniclePages.Past past(int number) {
        return (ChroniclePages.Past) page(Ask.PAST, number);
    }

    /** The server has no such page, or not for this player: the colony is gone, or their place in it. */
    boolean missing(Ask what, int number) {
        Place place = new Place(what, number);
        return pages.containsKey(place) && pages.get(place) == null;
    }

    boolean fresh() {
        return unread >= 0;
    }

    /** Whether the end the player hasn't read of is this season's. */
    boolean fresh(int year, int season) {
        return unread >= 0 && unread == (year - 1) * 4 + season;
    }

    /** Whether it is of a year before this one: the star shows the way there. */
    boolean freshBefore(int year) {
        return unread >= 0 && unread < (year - 1) * 4;
    }

    boolean freshAfter(int year) {
        return unread >= year * 4;
    }

    /** The player has this season's page before them. */
    void read(int year, int season) {
        if (fresh(year, season)) {
            server.accept(new ChronicleRequest(colony, Ask.SEEN, unread));
            unread = -1;
        }
    }
}
