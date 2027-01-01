package me.bytefox.hearthvalley.client;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import me.bytefox.hearthvalley.HearthValley;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The colonists' tab: everyone in columns over the whole sheet; with someone picked, the list on the left and their page
 * on the right, or on a small screen their page alone. A name in somebody's past opens that one's past, also of the dead,
 * who aren't in the list.
 */
final class PeopleTab implements BookTab {
    /** The heading of a colony, when the book has several. */
    private static final int HEADING = 14;

    /** The order picked, while the game runs. */
    private static PeopleList.Sort sort = PeopleList.Sort.VISIT;

    private final BookState state;
    private final List<PeopleList.Person> people;
    private final boolean colonies;
    private final Consumer<EditBox> focus;
    private final Runnable leave;
    private final SearchField search;
    /** The colonists the search leaves, in their order; null to work out again. */
    private List<PeopleList.Person> shown;
    /** The page open, none for the list alone, and those that led to it by a name: "Back" goes to the last. */
    private final PersonTrail trail;
    /** The page was opened by a link on another tab: "Back" goes there. */
    private boolean visiting;
    /** The one picked is to be scrolled into the narrow list's view. */
    private boolean reveal;
    private boolean listShown;
    private final Scroll wideList = new Scroll();
    private final Scroll narrowList = new Scroll();

    /**
     * @param focus gives a field the keyboard, or takes it away with null
     * @param leave goes back to the tab whose link opened a colonist's page
     */
    PeopleTab(BookState state, Consumer<EditBox> focus, Runnable leave) {
        this.state = state;
        this.people = PeopleList.of(state.contents);
        this.colonies = people.stream().map(person -> person.friend().colonyId()).distinct().count() > 1;
        this.focus = focus;
        this.leave = leave;
        this.search = new SearchField(focus, this::relist);
        this.trail = new PersonTrail(people);
    }

    @Override
    public Component title() {
        return Component.translatable("hearthvalley.book.people");
    }

    @Override
    public String help() {
        return "people";
    }

    @Override
    public ResourceLocation icon() {
        return ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "textures/gui/tab_album.png");
    }

    @Override
    public boolean fresh() {
        return people.stream().anyMatch(state::fresh);
    }

    @Override
    public void open() {
        search.clear();
        // Back from someone's page the list is where it was.
        if (trail.page() == null) {
            wideList.toTop();
        }
        close();
        visiting = false;
    }

    /** A colonist's page opened from another tab, by {@code colony:citizen}. */
    void visit(String key) {
        search.clear();
        close();
        visiting = true;
        find(key).ifPresent(person -> pick(person, true));
    }

    /** From one page to another, by the name of a friend. */
    private void follow(String key) {
        find(key).ifPresent(person -> {
            trail.follow(person);
            show(true);
        });
    }

    /** From one past to another, by a name in it. */
    private void past(int number) {
        PersonTrail.Page before = trail.page();
        trail.past(number);
        if (trail.page() != before) {
            state.leavePage();
            show(true);
        }
    }

    /** How they are now, or what happened to them. */
    private void turn(boolean past) {
        trail.turn(past);
        show(false);
    }

    private Optional<PeopleList.Person> find(String key) {
        return people.stream().filter(person -> person.key().equals(key)).findFirst();
    }

    private void pick(PeopleList.Person person, boolean scrollTo) {
        trail.open(person);
        show(scrollTo);
    }

    /** What is new about a colonist stands on the page of how they are now: only there is it seen. */
    private void show(boolean scrollTo) {
        PersonTrail.Page page = trail.page();
        if (!page.past()) {
            state.open(page.person());
        }
        reveal = scrollTo && page.person() != null;
        focus.accept(null);
        MayorBookScreen.turnPage();
    }

    private void close() {
        trail.close();
        state.leavePage();
    }

    private void back() {
        if (trail.back()) {
            state.leavePage();
            show(true);
            return;
        }
        close();
        if (visiting) {
            visiting = false;
            leave.run();
        }
        MayorBookScreen.turnPage();
    }

    /** The search or the order changed: the list begins at its top. */
    private void relist() {
        shown = null;
        wideList.toTop();
        narrowList.toTop();
    }

    @Override
    public boolean escape() {
        if (!listShown || search.words().isEmpty()) {
            return false;
        }
        search.clear();
        return true;
    }

    @Override
    public void draw(BookCanvas canvas, SheetLayout sheet) {
        int x = sheet.bodyX();
        int y = sheet.bodyY();
        int height = sheet.bodyHeight();
        if (people.isEmpty()) {
            canvas.wrapped(Component.translatable("hearthvalley.book.friends.none").withStyle(ChatFormatting.ITALIC), x, y, sheet.bodyWidth(), BookStyle.FADED);
            return;
        }
        PersonTrail.Page page = trail.page();
        listShown = page == null || sheet.split();
        if (page == null) {
            list(canvas, wideList, x, y, sheet.bodyWidth(), height);
            return;
        }
        int pageX = x;
        int pageWidth = sheet.bodyWidth();
        if (sheet.split()) {
            list(canvas, narrowList, x, y, SheetLayout.LIST, height);
            int line = x + SheetLayout.LIST + 11;
            canvas.graphics.fill(line, y, line + 1, y + height, BookStyle.RULE);
            pageX = sheet.detailX();
            pageWidth = sheet.detailWidth();
        }
        // Beside the list there is nothing to go back to, unless a name led here.
        Runnable back = sheet.split() && !visiting && !trail.leads() ? null : this::back;
        if (page.person() == null) {
            int left = pageX;
            int width = pageWidth;
            canvas.scrolled(page.scroll(), left, y, width, height, top -> PastPage.draw(canvas, state.chronicle, page.number(), left,
                    PersonPage.back(canvas, left, top, width, back), width, this::past));
            return;
        }
        PersonPage person = new PersonPage(canvas, state, page.person(), pageX, pageWidth, this::follow);
        canvas.scrolled(page.scroll(), pageX, y, pageWidth, height, top -> person.draw(top, back, page.past(), this::turn, this::past));
        person.star(y, height);
    }

    private void list(BookCanvas canvas, Scroll scroll, int x, int y, int width, int height) {
        if (shown == null) {
            shown = PeopleList.shown(people, sort, search.words());
        }
        int listY = head(canvas, x, y, width) + 2;
        int listHeight = y + height - listY;
        if (reveal && scroll == narrowList) {
            reveal = false;
            narrowList.reveal(shown.indexOf(trail.page().person()) * SheetLayout.ROW, shown.size() * SheetLayout.ROW, listHeight);
        }
        canvas.scrolled(scroll, x, listY, width, listHeight, top -> cards(canvas, x, top + 2, width));
    }

    /** How many there are, the search field and the order, on one line or on two; where they end. */
    private int head(BookCanvas canvas, int x, int y, int width) {
        boolean searching = !search.words().isEmpty();
        Component learned = Component.translatable("hearthvalley.book.album.learned", state.contents.albumPercent());
        Component brief = Component.translatable("hearthvalley.book.friends.count", people.size());
        Component full = brief.copy().append(" \u00b7 ").append(learned);
        Component found = Component.translatable("hearthvalley.book.search.found", shown.size());
        Component order = Component.literal("\u2195 ").append(Component.translatable("hearthvalley.book.sort." + sort.key()));
        int orderWidth = canvas.font.width(order);
        int orderX = x + width - orderWidth;
        boolean over = canvas.over(orderX, y - 1, orderWidth, 11);
        canvas.text(order, orderX, y, over ? BookStyle.TITLE : BookStyle.FADED);
        if (over) {
            orderTip(canvas, y + 11);
        }
        canvas.onClick(orderX, y - 1, orderWidth, 11, () -> {
            sort = sort.next();
            relist();
            MayorBookScreen.turnPage();
        });
        // By the words at rest: the field stays in its place while it is typed in.
        int free = width - canvas.font.width(full) - orderWidth - 24;
        if (free >= SearchField.MIN_WIDTH) {
            int field = Math.min(SearchField.MAX_WIDTH, free);
            canvas.text(searching ? found : full, x, y, BookStyle.FADED);
            search.draw(canvas, orderX - 12 - field, y - 3, field);
            return y + 14;
        }
        int room = width - orderWidth - 6;
        boolean whole = canvas.font.width(full) <= room;
        Component count = BookStyle.fit(canvas.font, searching ? found : whole ? full : brief, room);
        canvas.text(count, x, y, BookStyle.FADED);
        if (!whole && !searching && canvas.over(x, y - 1, canvas.font.width(count), 11)) {
            canvas.tip(learned);
        }
        search.draw(canvas, x, y + 11, width);
        return y + 27;
    }

    /** What a click does, and who comes first when the order finds two alike. */
    private static void orderTip(BookCanvas canvas, int top) {
        Component click = Component.translatable("hearthvalley.book.sort");
        if (sort.plain()) {
            canvas.tipBelow(top, click);
        } else {
            canvas.tipBelow(top, click, Component.translatable("hearthvalley.book.sort." + sort.key() + ".then").withStyle(ChatFormatting.GRAY));
        }
    }

    private int cards(BookCanvas canvas, int x, int y, int width) {
        if (shown.isEmpty()) {
            return canvas.wrapped(Component.translatable("hearthvalley.book.search.none").withStyle(ChatFormatting.ITALIC), x, y + 2, width, BookStyle.FADED);
        }
        int columns = SheetLayout.columns(width);
        int column = SheetLayout.columnWidth(width);
        int step = column + SheetLayout.columnGap(width);
        int at = 0;
        String colony = null;
        for (PeopleList.Person person : shown) {
            if (colonies && !person.friend().colony().equals(colony)) {
                colony = person.friend().colony();
                y += at > 0 ? SheetLayout.ROW : 0;
                at = 0;
                canvas.text(BookStyle.fit(canvas.font, Component.literal(colony).withStyle(ChatFormatting.BOLD), width), x, y, BookStyle.INK);
                y += HEADING;
            }
            if (canvas.visible(y - 3, SheetLayout.CARD + 5)) {
                card(canvas, person, x + at * step, y, column);
            }
            if (++at == columns) {
                at = 0;
                y += SheetLayout.ROW;
            }
        }
        return at > 0 ? y + SheetLayout.ROW : y;
    }

    /** A colonist: their name; the job after the pictures of their titles, and the hearts; how well the player knows them and the days since a visit. */
    private void card(BookCanvas canvas, PeopleList.Person person, int x, int y, int width) {
        var graphics = canvas.graphics;
        var friend = person.friend();
        boolean open = trail.page() != null && person == trail.page().person();
        canvas.ground(x - 3, y - 3, width + 6, SheetLayout.CARD + 5, open);
        canvas.onClick(x - 3, y - 3, width + 6, SheetLayout.CARD + 5, () -> {
            visiting = false;
            pick(person, trail.page() == null);
        });
        int nameX = x;
        if (friend.birthday()) {
            BookStyle.mark(graphics, BookStyle.BIRTHDAY, x, y - 1);
            if (canvas.over(x, y - 1, BookStyle.HEART, BookStyle.HEART)) {
                // The cake stands in the status dot's place, so its words name the status too.
                Component today = Component.translatable("hearthvalley.book.friends.birthday");
                canvas.tip(friend.status().isEmpty() ? today
                        : Component.translatable("hearthvalley.book.status.and", today, BookStyle.statusWords(friend.status())));
            }
            nameX += BookStyle.HEART + 3;
        } else if (!friend.status().isEmpty()) {
            BookStyle.dot(graphics, BookStyle.statusColor(friend.status()), x, y - 1);
            if (canvas.over(x, y - 1, 6, BookStyle.HEART)) {
                canvas.tip(BookStyle.statusWords(friend.status()));
            }
            nameX += 8;
        }
        // The last letter's own gap may stick out: the longest name with a cake is that much wider.
        Component name = BookStyle.fit(canvas.font, Component.literal(friend.name()), x + width + 1 - nameX);
        canvas.text(name, nameX, y, open ? BookStyle.TITLE : BookStyle.INK);
        if (state.fresh(person)) {
            BookStyle.star(graphics, SheetLayout.starRight(nameX, canvas.font.width(name), BookStyle.STAR, x + width), y - 1);
        }
        int heartsX = x + width - BookStyle.heartsWidth();
        int jobX = x;
        for (var title : state.titles(friend)) {
            ResourceLocation picture = BookStyle.titlePicture(title.holiday());
            if (picture != null) {
                BookStyle.mark(graphics, picture, jobX, y + 9);
                if (canvas.over(jobX, y + 9, BookStyle.HEART, BookStyle.HEART)) {
                    canvas.tip(BookStyle.title(title.holiday()));
                }
                jobX += BookStyle.HEART + 3;
            }
        }
        canvas.text(BookStyle.fit(canvas.font, Component.literal(person.job()), heartsX - 4 - jobX), jobX, y + 10, BookStyle.FADED);
        BookStyle.hearts(graphics, friend.halfHearts(), heartsX, y + 9);
        PersonPage.bar(canvas, person.known(), x, y + 21, width);
        canvas.right(visit(friend.days()), x + width, y + 20, BookStyle.FADED);
    }

    /** Days since a visit, short. */
    private static Component visit(int days) {
        return days < 0 ? Component.literal("\u2014") : days == 0 ? Component.translatable("hearthvalley.book.visit.short.today")
                : Component.translatable("hearthvalley.book.visit.short.days", days);
    }
}
