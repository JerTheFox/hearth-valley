package me.bytefox.hearthvalley.client;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import me.bytefox.hearthvalley.book.BookNews;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.network.BookSeen;

/**
 * What of the colonists has the star of something new in an open book. A name has it until the player opens the page;
 * there each new thing keeps its own until they leave.
 */
final class BookStars {
    /** What the server sent as new about a colonist: item ids and {@link BookNews#LEVEL}. */
    record News(int colony, int citizen, Set<String> what) {
        static News of(PeopleList.Person person) {
            Set<String> what = new HashSet<>(person.known().newTastes());
            if (person.friend().newLevel()) {
                what.add(BookNews.LEVEL);
            }
            return new News(person.friend().colonyId(), person.friend().citizenId(), what);
        }

        private String key() {
            return Citizens.inBook(colony, citizen);
        }
    }

    private final Consumer<BookSeen> server;
    /** What was new on the pages opened so far, by {@code colony:citizen}. */
    private final Map<String, Set<String>> seen = new HashMap<>();
    /** Whose page is open, or "", and what is marked on it. */
    private String page = "";
    private Set<String> marked = Set.of();

    /** @param server is told of everything seen */
    BookStars(Consumer<BookSeen> server) {
        this.server = server;
    }

    /** By the name in the list: there is something new on their page. */
    boolean fresh(News news) {
        return !seen.getOrDefault(news.key(), Set.of()).containsAll(news.what());
    }

    /** Their page is opened; again on the page already open nothing changes. */
    void open(News news) {
        if (page.equals(news.key())) {
            return;
        }
        page = news.key();
        marked = new HashSet<>();
        Set<String> before = seen.computeIfAbsent(page, key -> new HashSet<>());
        for (String what : news.what()) {
            if (before.add(what)) {
                marked.add(what);
                server.accept(new BookSeen(news.colony(), news.citizen(), what));
            }
        }
    }

    /** No page is open. */
    void leave() {
        page = "";
        marked = Set.of();
    }

    /** On their page: this was new when it was opened. */
    boolean marked(News news, String what) {
        return page.equals(news.key()) && marked.contains(what);
    }
}
