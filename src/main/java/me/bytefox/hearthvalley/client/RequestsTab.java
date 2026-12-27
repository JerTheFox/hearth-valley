package me.bytefox.hearthvalley.client;

import java.util.List;
import java.util.function.Consumer;

import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.book.MayorBook.Asked;
import me.bytefox.hearthvalley.book.MayorBook.Standing;
import me.bytefox.hearthvalley.colony.Citizens;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * The requests tab of the mayor's book: the player's own on pinned leaves with how far they are, those free to take with
 * where their author is, and those other players took. Nothing is taken here: a request is taken from the colonist. On a
 * wide sheet the free ones have a column of their own.
 */
final class RequestsTab implements BookTab {
    private static final int LINE = BookCanvas.LINE;
    /** From this width the free ones stand beside the player's own. */
    private static final int COLUMNS = 380;
    /** From a row's picture to its words. */
    private static final int TEXT = 22;
    private static final int TITLE = 15;
    private static final int PIN = 8;
    /** An item as small as a mark. */
    private static final float SMALL = BookStyle.HEART / 16f;
    private static final int LEAF = 0xFFFFFAEE;
    private static final int SHADOW = 0xFFDCC9A2;
    private static final ResourceLocation CLOCK = BookStyle.picture("deadline_mark");
    private static final ResourceLocation CARD_PIN = BookStyle.picture("card_pin");
    private static final ResourceLocation GIFT = BookStyle.picture("person_gift");

    private final BookState state;
    private final Consumer<String> open;
    private final RequestList list;
    private final Scroll mine = new Scroll();
    private final Scroll free = new Scroll();

    /** @param open opens a colonist's page, by {@code colony:citizen} */
    RequestsTab(BookState state, Consumer<String> open) {
        this.state = state;
        this.open = open;
        this.list = state.requests();
    }

    @Override
    public Component title() {
        return Component.translatable("hearthvalley.book.requests");
    }

    @Override
    public String help() {
        return "requests";
    }

    @Override
    public ResourceLocation icon() {
        return ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "textures/gui/tab_requests.png");
    }

    @Override
    public boolean fresh() {
        return false;
    }

    @Override
    public void open() {
        mine.toTop();
        free.toTop();
    }

    @Override
    public void draw(BookCanvas canvas, SheetLayout sheet) {
        int x = sheet.bodyX();
        int y = sheet.bodyY();
        int width = sheet.bodyWidth();
        int height = sheet.bodyHeight();
        if (width < COLUMNS) {
            canvas.scrolled(mine, x, y, width, height, top -> others(canvas, x, free(canvas, x, mine(canvas, x, top, width) + 2, width) + 4, width));
            return;
        }
        int column = (width - SheetLayout.GAP) / 2;
        int right = x + column + SheetLayout.GAP;
        canvas.scrolled(mine, x, y, column, height, top -> others(canvas, x, mine(canvas, x, top, column) + 4, column));
        canvas.graphics.fill(x + column + 10, y, x + column + 11, y + height, BookStyle.RULE);
        canvas.scrolled(free, right, y, column, height, top -> free(canvas, right, top, column));
    }

    // The three lists

    private int mine(BookCanvas canvas, int x, int y, int width) {
        y = head(canvas, "mine", Component.translatable("hearthvalley.book.requests.of", list.taken(), state.contents.requests().most()), x, y);
        if (list.mine().isEmpty()) {
            return note(canvas, list.free().isEmpty() ? "none.mine" : "none.mine.free", x, y, width);
        }
        y += 4;
        for (Asked asked : list.mine()) {
            y = leaf(canvas, asked, x, y, width);
        }
        return y;
    }

    private int free(BookCanvas canvas, int x, int y, int width) {
        if (list.free().isEmpty()) {
            y = head(canvas, "free", Component.empty(), x, y);
            boolean none = list.mine().isEmpty() && list.others().isEmpty();
            return note(canvas, none ? "none" : "none.free", x, y, width);
        }
        y = head(canvas, "free", number(list.free()), x, y) + 2;
        for (int i = 0; i < list.free().size(); i++) {
            if (i > 0) {
                BookStyle.rule(canvas.graphics, x, y - 4, width);
            }
            y = row(canvas, list.free().get(i), x, y, width) + 8;
        }
        return y;
    }

    private int others(BookCanvas canvas, int x, int y, int width) {
        if (list.others().isEmpty()) {
            return y;
        }
        y = head(canvas, "others", number(list.others()), x, y) + 2;
        for (Asked asked : list.others()) {
            y = row(canvas, asked, x, y, width) + 6;
        }
        return y;
    }

    private static Component number(List<Asked> all) {
        return Component.literal(Integer.toString(all.size()));
    }

    private static int head(BookCanvas canvas, String key, Component count, int x, int y) {
        Component title = Component.translatable("hearthvalley.book.requests." + key).withStyle(ChatFormatting.BOLD);
        canvas.text(title, x, y, BookStyle.INK);
        canvas.text(count, x + canvas.font.width(title) + 6, y, BookStyle.FADED);
        return y + TITLE;
    }

    private static int note(BookCanvas canvas, String key, int x, int y, int width) {
        return canvas.wrapped(Component.translatable("hearthvalley.book.requests." + key).withStyle(ChatFormatting.ITALIC), x, y, width, BookStyle.FADED) + 5;
    }

    // One request

    /** The player's own: on a leaf of its own under a pin, its edge red a day before the term is up. */
    private int leaf(BookCanvas canvas, Asked asked, int x, int y, int width) {
        int height = canvas.measure(at -> row(canvas, asked, x, at, width)) + 8;
        int left = x - 3;
        int top = y - 6;
        int right = x + width + 2;
        canvas.graphics.fill(left + 1, top + 1, right + 1, top + height + 1, SHADOW);
        canvas.graphics.fill(left, top, right, top + height, LEAF);
        canvas.graphics.renderOutline(left, top, right - left, height, RequestList.urgent(asked) ? 0xFF000000 | BookStyle.URGENT : BookStyle.RULE);
        BookStyle.mark(canvas.graphics, CARD_PIN, x + width / 2 - 4, y - 10);
        return row(canvas, asked, x, y, width) + 12;
    }

    /**
     * The picture, and beside it who asks and till when; what for and the reward, or who took it; how far the player is; and
     * where the author is now.
     */
    private int row(BookCanvas canvas, Asked asked, int x, int y, int width) {
        boolean others = asked.standing() == Standing.OTHERS;
        boolean open = RequestList.open(asked);
        boolean urgent = RequestList.urgent(asked);
        int ink = others || !open ? BookStyle.FADED : BookStyle.INK;
        int top = y;
        picture(canvas, asked, x, y, urgent);
        int textX = x + TEXT;
        int room = width - TEXT;
        int right = x + width;
        MayorBook.Friend author = open ? state.person(asked.colonyId(), asked.author()) : null;
        Component name = author == null ? Component.literal(asked.name()) : BookCanvas.person(asked.name(), Citizens.inBook(asked.colonyId(), asked.author()));
        int taken = others ? taker(canvas, asked, right, y, room) : asked.standing() == Standing.FREE || asked.standing() == Standing.MINE ? when(canvas, asked, right, y, urgent) : 0;
        y = canvas.flow(name, textX, y, room, taken, ink, this.open);
        taken = others ? when(canvas, asked, right, y, false) : reward(canvas, asked, right, y);
        y = canvas.flow(RequestList.what(asked), textX, y, room, taken, ink, this.open);
        for (RequestList.Line line : RequestList.progress(asked)) {
            y = canvas.flow(line.words(), textX, y, room, 0, line.done() ? BookStyle.BONUS : urgent ? BookStyle.URGENT : BookStyle.FADED, this.open);
        }
        if (open && !others) {
            y = place(canvas, author, textX, y, room);
        }
        return Math.max(y, top + 17);
    }

    private static void picture(BookCanvas canvas, Asked asked, int x, int y, boolean urgent) {
        BookStyle.slot(canvas.graphics, x, y);
        if (urgent) {
            canvas.graphics.renderOutline(x, y, 17, 17, 0xFF000000 | BookStyle.URGENT);
        }
        String kind = switch (asked.kind()) {
            case "check_on" -> "kind_visit";
            case "reconcile" -> "kind_reconcile";
            case "hunt" -> "kind_hunt";
            default -> "";
        };
        if (kind.isEmpty() && asked.icon().isEmpty()) {
            BookStyle.mark(canvas.graphics, BookStyle.picture("requests_mark"), x + 4, y + 4);
            return;
        }
        // Sixteen pixels in the middle of seventeen.
        canvas.graphics.pose().pushPose();
        canvas.graphics.pose().translate(0.5f, 0.5f, 0);
        if (kind.isEmpty()) {
            canvas.item(asked.icon(), x, y);
        } else {
            BookStyle.mark(canvas.graphics, BookStyle.picture(kind), x, y, 16);
        }
        canvas.graphics.pose().popPose();
        if (kind.isEmpty() && canvas.over(x, y, 17, 17)) {
            canvas.tip(asked.icon());
        }
    }

    /** Till when, with a clock; how much of the line it takes. Nothing for one that is done. */
    private static int when(BookCanvas canvas, Asked asked, int right, int y, boolean urgent) {
        if (asked.due() == Asked.NO_TERM) {
            return 0;
        }
        Component words = RequestList.when(asked.due());
        int width = canvas.font.width(words);
        canvas.right(words, right, y, urgent ? BookStyle.URGENT : BookStyle.FADED);
        BookStyle.mark(canvas.graphics, CLOCK, right - width - 11, y - 1);
        return width + 17;
    }

    private static int taker(BookCanvas canvas, Asked asked, int right, int y, int room) {
        Component name = BookStyle.fit(canvas.font, Component.literal(asked.taker()), room / 2);
        canvas.right(name, right, y, BookStyle.FADED);
        return canvas.font.width(name) + 6;
    }

    /** The pay, coin by coin, and a present for the thing, whose trade it is of under the mouse. */
    private static int reward(BookCanvas canvas, Asked asked, int right, int y) {
        int at = right;
        if (asked.whose() != null) {
            at -= BookStyle.HEART;
            BookStyle.mark(canvas.graphics, GIFT, at, y - 1);
            if (canvas.over(at, y - 1, BookStyle.HEART, LINE)) {
                canvas.tip(Component.translatable("hearthvalley.book.request.thing", asked.whose()),
                        Component.translatable("hearthvalley.book.request.thing.surprise").withStyle(ChatFormatting.GRAY));
            }
            at -= 4;
        }
        for (ItemStack money : asked.money().reversed()) {
            Component count = Component.literal(Integer.toString(money.getCount()));
            int width = canvas.font.width(count) + 1 + BookStyle.HEART;
            at -= width;
            canvas.text(count, at, y, BookStyle.INK);
            canvas.graphics.pose().pushPose();
            canvas.graphics.pose().translate(at + width - BookStyle.HEART, y - 1, 0);
            canvas.graphics.pose().scale(SMALL, SMALL, 1);
            canvas.item(money, 0, 0);
            canvas.graphics.pose().popPose();
            if (canvas.over(at, y - 1, width, LINE)) {
                canvas.tip(Component.empty().append(money.getHoverName()).append(" ×" + money.getCount()));
            }
            at -= 4;
        }
        return right - at;
    }

    /** Where the author is: the building and how far, which way under the mouse; outdoors all of it at once. */
    private static int place(BookCanvas canvas, MayorBook.Friend author, int x, int y, int width) {
        MayorBook.Place place = author == null ? null : author.place();
        Component where = ColonyPeople.place(place);
        Component away = place == null ? null : ColonyPeople.away(place);
        int top = y;
        BookStyle.pin(canvas.graphics, x, y);
        if (where != null && away != null && !place.building().isEmpty()) {
            where = ColonyPeople.near(place) ? Component.empty().append(where).append(", ").append(away)
                    : Component.translatable("hearthvalley.book.request.place", where, place.away());
        } else {
            away = null;
        }
        y = canvas.wrapped(where == null ? Component.translatable("hearthvalley.book.request.place.none") : where, x + PIN, y, width - PIN, BookStyle.FADED);
        if (away != null && canvas.over(x, top - 1, width, y - top)) {
            canvas.tip(away);
        }
        return y;
    }

    /** The row on the home page, on a tinted ground; it opens this page. Nothing when there is nothing to do. */
    static int home(BookCanvas canvas, BookState state, int x, int y, int width, Runnable open) {
        RequestList.Home home = state.requests().home();
        if (home == null) {
            return y;
        }
        y += 2;
        boolean over = canvas.over(x - 3, y - 3, width + 6, 14);
        canvas.graphics.fill(x - 3, y - 3, x + width + 3, y + 11, BookStyle.HOVER);
        canvas.onClick(x - 3, y - 3, width + 6, 14, open);
        BookStyle.mark(canvas.graphics, BookStyle.picture("requests_mark"), x, y - 1);
        Component title = Component.translatable("hearthvalley.book.requests.home").withStyle(ChatFormatting.BOLD);
        int at = x + 12;
        canvas.text(title, at, y, over ? BookStyle.TITLE : BookStyle.INK);
        at += canvas.font.width(title) + 5;
        Component news = home.news() == null ? Component.literal("\u2192") : home.news();
        Component free = home.free() == 0 ? Component.empty() : Component.translatable("hearthvalley.book.requests.home.free", home.free());
        Component mine = home.mine() == 0 ? Component.empty() : Component.translatable("hearthvalley.book.requests.home.mine", home.mine());
        Component both = Component.empty().append(free).append(home.free() == 0 || home.mine() == 0 ? "" : ", ").append(mine);
        // On the least screen the news speak for the player's own.
        boolean fits = home.free() == 0 || at + canvas.font.width(both) + 8 + canvas.font.width(news) <= x + width;
        canvas.text(fits ? both : free, at, y, over ? BookStyle.TITLE : BookStyle.INK);
        canvas.right(news, x + width, y,
                home.news() == null ? BookStyle.FADED : home.late() ? BookStyle.URGENT : BookStyle.BONUS);
        return y + 17;
    }
}
