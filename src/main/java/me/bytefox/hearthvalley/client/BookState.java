package me.bytefox.hearthvalley.client;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import me.bytefox.hearthvalley.book.BookNews;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.ExchangeWords;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.network.BookSeen;
import me.bytefox.hearthvalley.network.LetterAction;
import me.bytefox.hearthvalley.network.NeedsAside;
import me.bytefox.hearthvalley.network.NeedsBack;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.network.PacketDistributor;

/** An open mayor's book: what the server sent, and what the player has looked at, read and taken since. */
final class BookState {
    final MayorBook.Contents contents;
    /** What the player looked at, by {@code colony:citizen}: item ids and {@link BookNews#LEVEL}. */
    private final Map<String, Set<String>> looked = new HashMap<>();
    /** Names the mouse passed over in the list: their star is gone there, though what is new waits on their page. */
    private final Set<String> glanced = new HashSet<>();
    /** Names the mouse passed over on their page. */
    private final Set<String> met = new HashSet<>();
    private final Set<Integer> opened = new HashSet<>();
    private final Set<Integer> emptied = new HashSet<>();
    private final Set<Integer> cleared = new HashSet<>();
    /** Those who need the mayor, hidden since the book was opened: {@code colony|need}. */
    private final Set<String> hidden = new HashSet<>();
    /** Colonies whose hidden ones the player had back since the book was opened. */
    private final Set<Integer> back = new HashSet<>();
    /** By {@code colony:citizen}. */
    private final Map<String, MayorBook.Friend> people = new HashMap<>();

    /** The candle the player took since the book was opened, by colony. */
    private final Map<Integer, String> candles = new HashMap<>();
    /** Whom the player took a box for since then, by colony, as they are on the holiday's page. */
    private final Map<Integer, MayorBook.Somebody> boxes = new HashMap<>();

    private final RequestList requests;

    BookState(MayorBook.Contents contents) {
        this.contents = contents;
        contents.friends().forEach(friend -> people.put(Citizens.inBook(friend.colonyId(), friend.citizenId()), friend));
        List<MayorBook.Asked> asked = contents.requests().all();
        // A book is of one colony.
        requests = RequestList.of(asked, author -> {
            MayorBook.Friend friend = person(asked.getFirst().colonyId(), author);
            return friend == null ? null : friend.place();
        });
    }

    /** The requests, put in order; a request has only the place its author was at when the book was opened. */
    RequestList requests() {
        return requests;
    }

    /** The player takes a candle on the Night of Remembrance; the server hands it over. */
    void candle(int colony, String ask) {
        candles.put(colony, ask);
        PacketDistributor.sendToServer(new me.bytefox.hearthvalley.network.HolidayRequest(colony, ask));
    }

    /** The player takes a box for them at the Gift Exchange; the server hands it over. */
    void box(MayorBook.Friend friend) {
        MayorBook.Calendar today = calendar(friend.colonyId());
        // Somebody the page didn't have comes without their address: the server says it in the chat, and the book once it is opened again.
        String note = today == null || today.festivity() == null ? "" : today.festivity().people().stream()
                .filter(one -> one.citizenId() == friend.citizenId()).findFirst().map(one -> one.note().replace("*", "").replaceFirst(";", "*;")).orElse("");
        boxes.put(friend.colonyId(), new MayorBook.Somebody(friend.citizenId(), friend.name(), note));
        PacketDistributor.sendToServer(new me.bytefox.hearthvalley.network.HolidayRequest(friend.colonyId(), ExchangeWords.ask(friend.citizenId())));
    }

    /** The colony's calendar with {@link #today}, null if the book has none. */
    MayorBook.Calendar calendar(int colony) {
        return today(contents.calendars().stream().filter(one -> one.colonyId() == colony).findFirst().orElse(null));
    }

    /** The colony's holiday as it stands with what the player has done since the book was opened. */
    MayorBook.Calendar today(MayorBook.Calendar calendar) {
        String asked = calendar == null ? null : candles.get(calendar.colonyId());
        MayorBook.Somebody box = calendar == null ? null : boxes.get(calendar.colonyId());
        return asked == null && box == null ? calendar : new MayorBook.Calendar(calendar.colony(), calendar.colonyId(), calendar.date(), calendar.today(), calendar.holiday(),
                calendar.seasonDays(), calendar.holidays(), calendar.birthdays(), calendar.year(), calendar.last(), calendar.departed(),
                box != null ? ExchangePage.now(calendar.festivity(), box) : CandlePage.now(calendar.festivity(), asked), calendar.past(), calendar.titles());
    }

    /** Who reads the book, by the name the colony's chronicle has them under. */
    static String reader() {
        return Minecraft.getInstance().player == null ? "" : Minecraft.getInstance().player.getGameProfile().getName();
    }

    /** A colonist by their colony's id and their own, or null if the book doesn't know them. */
    MayorBook.Friend person(int colony, int citizen) {
        return people.get(Citizens.inBook(colony, citizen));
    }

    /** The titles they have from holidays. */
    List<MayorBook.Title> titles(MayorBook.Friend friend) {
        return contents.calendars().stream().filter(calendar -> calendar.colonyId() == friend.colonyId())
                .flatMap(calendar -> calendar.titles().stream()).filter(title -> title.citizenId() == friend.citizenId()).toList();
    }

    /** Their names, those the book knows. */
    List<String> names(int colony, List<Integer> citizens) {
        return citizens.stream().map(citizen -> person(colony, citizen)).filter(Objects::nonNull).map(MayorBook.Friend::name).toList();
    }

    boolean hidden(int colony, MayorBook.Needed need) {
        return hidden.contains(colony + "|" + need.id()) || need.hidden() && !back.contains(colony);
    }

    /** Everyone the player hid in the colony is on its page again; the server forgets it too. */
    void back(int colony) {
        hidden.removeIf(key -> key.startsWith(colony + "|"));
        back.add(colony);
        PacketDistributor.sendToServer(new NeedsBack(colony));
    }

    /** Hides those who need the mayor for a day; the server remembers. */
    void hide(int colony, List<MayorBook.Needed> needs) {
        List<String> ids = needs.stream().map(MayorBook.Needed::id).toList();
        ids.forEach(id -> hidden.add(colony + "|" + id));
        for (int i = 0; i < ids.size(); i += NeedsAside.MOST) {
            PacketDistributor.sendToServer(new NeedsAside(colony, List.copyOf(ids.subList(i, Math.min(ids.size(), i + NeedsAside.MOST)))));
        }
    }

    private boolean looked(PeopleList.Person person, String what) {
        return looked.getOrDefault(person.key(), Set.of()).contains(what);
    }

    /** The player looked at something new about a colonist; the server remembers. */
    private void look(PeopleList.Person person, String what) {
        if (looked.computeIfAbsent(person.key(), key -> new HashSet<>()).add(what)) {
            PacketDistributor.sendToServer(new BookSeen(person.friend().colonyId(), person.friend().citizenId(), what));
        }
    }

    private boolean grown(PeopleList.Person person) {
        return person.friend().newLevel() && !looked(person, BookNews.LEVEL);
    }

    boolean newTaste(PeopleList.Person person, String item) {
        return person.known().newTastes().contains(item) && !looked(person, item);
    }

    /** The mouse passed over a gift on their page. */
    void lookAtTaste(PeopleList.Person person, String item) {
        if (newTaste(person, item)) {
            look(person, item);
        }
    }

    private boolean newTastes(PeopleList.Person person) {
        return person.known().newTastes().stream().anyMatch(item -> !looked(person, item));
    }

    /** A star on the tab: a friendship grew or a taste was learned. */
    boolean fresh(PeopleList.Person person) {
        return grown(person) || newTastes(person);
    }

    /** A star by the name in the list. */
    boolean freshInList(PeopleList.Person person) {
        return grown(person) || newTastes(person) && !glanced.contains(person.key());
    }

    /** The mouse passed over a name in the list: the hearts beside it show the friendship that grew. */
    void glance(PeopleList.Person person) {
        glanced.add(person.key());
        if (grown(person)) {
            look(person, BookNews.LEVEL);
        }
    }

    /** A star by the name on their page: the friendship grew, until the mouse passes over it there. */
    boolean freshOnPage(PeopleList.Person person) {
        return person.friend().newLevel() && !met.contains(person.key());
    }

    void meet(PeopleList.Person person) {
        met.add(person.key());
        if (grown(person)) {
            look(person, BookNews.LEVEL);
        }
    }

    /** The letters not thrown away, newest first as the server sends them. */
    List<MayorBook.Letter> letters() {
        return contents.letters().stream().filter(letter -> !cleared.contains(letter.id())).toList();
    }

    boolean read(MayorBook.Letter letter) {
        return letter.read() || opened.contains(letter.id());
    }

    void read(int letter) {
        if (opened.add(letter) && contents.letters().stream().anyMatch(one -> one.id() == letter && !one.read())) {
            PacketDistributor.sendToServer(new LetterAction(letter, LetterAction.READ));
        }
    }

    boolean taken(MayorBook.Letter letter) {
        return letter.taken() || emptied.contains(letter.id());
    }

    void take(MayorBook.Letter letter) {
        if (!taken(letter)) {
            emptied.add(letter.id());
            PacketDistributor.sendToServer(new LetterAction(letter.id(), LetterAction.TAKE));
        }
    }

    /** Read letters with nothing left in them. */
    List<MayorBook.Letter> clearable() {
        return letters().stream().filter(letter -> read(letter) && taken(letter)).toList();
    }

    void clearRead() {
        List<MayorBook.Letter> done = clearable();
        done.forEach(letter -> cleared.add(letter.id()));
        done.stream().map(MayorBook.Letter::colony).distinct()
                .forEach(colony -> PacketDistributor.sendToServer(new LetterAction(colony, LetterAction.CLEAR)));
    }
}
