package me.bytefox.hearthvalley.client;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

import me.bytefox.hearthvalley.book.BookNews;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.colony.Citizens;
import me.bytefox.hearthvalley.gifts.Taste;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

/**
 * A colonist's page: name, job and hearts, and under them one of two sides. The past is {@link PastPage}'s. Now is, in a
 * frame, how they are, where, and what the player can do for them; when the player last talked to them, their birthday and
 * how well the player knows them, with their character; their gifts, a row for each taste, "?" where the player doesn't
 * know yet and a star on what is new until the player leaves the page; and whom they are friends with or at odds with,
 * each a link. Wide enough, the gifts and the people stand side by side.
 */
final class PersonPage {
    private static final int LINE = 11;
    private static final int SLOT = 18;
    private static final int MARK = BookStyle.MARK_WIDTH + 3;
    /** From this width the gifts and the people stand side by side, the gifts so wide. */
    private static final int WIDE = 360;
    private static final int GIFTS = 170;
    /** The frame's room around its words, and the words after their picture. */
    private static final int INSET = 6;
    private static final int TEXT = 19;
    private static final int BETWEEN_SIDES = 10;
    private static final ResourceLocation GIFT = BookStyle.picture("person_gift");

    private final BookCanvas canvas;
    private final BookState state;
    private final PeopleList.Person person;
    private final MayorBook.Friend friend;
    private final MayorBook.Known known;
    private final int x;
    private final int width;
    private final Consumer<String> open;
    /** Where the star by the name ends and its top; no star, no top. */
    private int starRight;
    private Integer starTop;

    /** @param open opens another colonist's page, by {@code colony:citizen} */
    PersonPage(BookCanvas canvas, BookState state, PeopleList.Person person, int x, int width, Consumer<String> open) {
        this.canvas = canvas;
        this.state = state;
        this.person = person;
        this.friend = person.friend();
        this.known = person.known();
        this.x = x;
        this.width = width;
        this.open = open;
    }

    /**
     * From {@code y} down; where it ends.
     *
     * @param back null where there is nothing to go back to
     * @param past which side is shown
     * @param turn shows the other: true for the past
     * @param name a click on somebody's name in the past, by their number in the chronicle
     */
    int draw(int y, Runnable back, boolean past, Consumer<Boolean> turn, IntConsumer name) {
        y = sides(header(back(canvas, x, y, width, back)) + 2, past, turn);
        return past ? PastPage.life(canvas, state.chronicle, known.past(), x, y, width, name) : present(y);
    }

    /** The way back over a page, if there is one; where the page begins. */
    static int back(BookCanvas canvas, int x, int y, int width, Runnable back) {
        return back == null ? y : canvas.link(Component.translatable("hearthvalley.book.album.back"), x, y, width, BookStyle.FADED, back) + 3;
    }

    /** Now and the past, the one shown underlined. */
    private int sides(int y, boolean past, Consumer<Boolean> turn) {
        int left = x;
        for (boolean side : new boolean[] {false, true}) {
            Component name = Component.translatable("hearthvalley.book.page.side." + (side ? "past" : "now"));
            int room = canvas.font.width(name);
            if (side == past) {
                canvas.text(name, left, y, BookStyle.TITLE);
                canvas.graphics.fill(left, y + 9, left + room - 1, y + 10, 0xFF000000 | BookStyle.TITLE);
            } else {
                canvas.link(name, left, y, room, BookStyle.FADED, () -> turn.accept(side));
            }
            left += room + BETWEEN_SIDES;
        }
        return y + LINE + 4;
    }

    private int present(int y) {
        y = facts(now(y));
        BookStyle.rule(canvas.graphics, x, y, width);
        y += 6;
        if (width >= WIDE) {
            int right = x + GIFTS + SheetLayout.GAP;
            return Math.max(gifts(y, GIFTS, true), company(right, y, x + width - right));
        }
        y = gifts(y, width, false) + 2;
        BookStyle.rule(canvas.graphics, x, y, width);
        return company(x, y + 6, width);
    }

    /**
     * The star by the name, over the page already drawn: at the top of its hop it is above where the page scrolls.
     *
     * @param top where the page begins on the sheet, {@code height} tall
     */
    void star(int top, int height) {
        if (starTop != null) {
            canvas.graphics.enableScissor(x, top - 1 - BookStyle.HOP, x + width + 3, top + height);
            BookStyle.star(canvas.graphics, starRight, starTop);
            canvas.graphics.disableScissor();
        }
    }

    /** How long a line of the name may be: with a star, short enough for the star to stand after it. */
    static int nameRoom(int width, boolean star) {
        return star ? width + 2 - BookStyle.STAR : width - 3;
    }

    /** The name, over two lines if it must; the job, and the hearts beside it or under a long one. */
    private int header(int y) {
        boolean star = state.marked(person, BookNews.LEVEL);
        int nameRoom = nameRoom(width, star);
        Component title = BookStyle.heading(canvas.font, Component.literal(friend.name()), nameRoom);
        List<FormattedCharSequence> name = canvas.font.split(title, nameRoom);
        int nameWidth = canvas.font.width(name.get(0));
        if (star) {
            starRight = SheetLayout.starRight(x, nameWidth, BookStyle.STAR, x + width);
            starTop = y - 1;
        }
        y = canvas.wrapped(title, x, y, nameRoom, BookStyle.INK) + 1;
        Component job = Component.literal(person.job());
        int heartsX = x + width - BookStyle.heartsWidth();
        if (canvas.font.width(job) > heartsX - 4 - x) {
            y = canvas.wrapped(job, x, y, width, BookStyle.FADED) + 1;
            heartsX = x;
        } else {
            canvas.text(job, x, y, BookStyle.FADED);
        }
        BookStyle.hearts(canvas.graphics, friend.halfHearts(), heartsX, y - 1);
        return titles(y + LINE);
    }

    /** A title from a holiday with its picture, and what it gives under the mouse. */
    private int titles(int y) {
        for (MayorBook.Title title : state.titles(friend)) {
            int top = y;
            ResourceLocation picture = BookStyle.titlePicture(title.holiday());
            int room = picture == null ? 0 : BookStyle.HEART + 3;
            if (picture != null) {
                BookStyle.mark(canvas.graphics, picture, x, y - 1);
            }
            y = canvas.wrapped(BookStyle.title(title.holiday()), x + room, y, width - room, BookStyle.TITLE) + 1;
            if (title.percent() > 0 && canvas.over(x, top - 1, width, y - top)) {
                canvas.tip(Component.translatable("hearthvalley.holiday." + title.holiday() + ".title.tip", title.percent()));
            }
        }
        return y;
    }

    /** The frame: troubles, the place, praise and gifts; at the Gift Exchange the button for a box under it. */
    private int now(int y) {
        List<MayorBook.Needed> needed = state.contents.villages().stream().filter(village -> village.colonyId() == friend.colonyId())
                .flatMap(village -> village.needed().stream()).toList();
        PersonNow now = PersonNow.of(friend, known, needed);
        int height = canvas.measure(at -> lines(now, at)) + 2 * INSET - 3;
        canvas.graphics.fill(x, y, x + width, y + height, BookStyle.HOVER);
        canvas.graphics.renderOutline(x, y, width, height, now.urgent() ? 0xFF000000 | BookStyle.URGENT : BookStyle.RULE);
        lines(now, y + INSET);
        y += height + 6;
        return ExchangePage.takes(state.calendar(friend.colonyId()), friend) ? ExchangePage.button(canvas, state, friend, x, y - 1) + 5 : y;
    }

    private int lines(PersonNow now, int y) {
        for (PersonNow.Line line : now.lines()) {
            int top = y;
            switch (line.icon()) {
                case "place" -> BookStyle.pin(canvas.graphics, x + INSET + 2, y);
                case "praise", "gift" -> BookStyle.mark(canvas.graphics, BookStyle.picture("person_" + line.icon()), x + INSET, y - 1);
                default -> BookStyle.need(canvas.graphics, line.icon(), x + INSET, y - 1);
            }
            y = canvas.wrapped(BookStyle.capital(line.words()), x + TEXT, y, width - TEXT - INSET,
                    line.urgent() ? BookStyle.URGENT : line.now() ? BookStyle.INK : BookStyle.FADED);
            if (line.tip() != null && canvas.over(x, top - 1, width, y - top)) {
                canvas.tip(line.tip());
            }
            y += 3;
        }
        return y;
    }

    /** The last talk, the birthday beside it if there is room, and how much of their tastes is known. */
    private int facts(int y) {
        Component visit = visit(friend.days());
        canvas.text(visit, x, y, BookStyle.FADED);
        MayorBook.Date birthday = known.birthday();
        if (birthday != null) {
            Component date = Component.translatable("hearthvalley.date." + CalendarDate.SEASONS[birthday.season()], birthday.day());
            int at = x + canvas.font.width(visit) + 12;
            if (at + 12 + canvas.font.width(date) > x + width) {
                at = x;
                y += LINE;
            }
            BookStyle.mark(canvas.graphics, BookStyle.BIRTHDAY, at, y - 1);
            if (canvas.over(at, y - 1, BookStyle.HEART, LINE)) {
                canvas.tip(Component.translatable("hearthvalley.book.birthday"));
            }
            canvas.text(date, at + 12, y, BookStyle.FADED);
        }
        y += 12;
        int barRight = tastes(canvas, known, x, y, width);
        Component count = Component.translatable("hearthvalley.book.album.count", known.known(), known.size());
        if (barRight + 7 + canvas.font.width(count) <= x + width) {
            canvas.text(count, barRight + 7, y - 1, BookStyle.FADED);
            return character(y + 11);
        }
        canvas.text(count, x, y + 8, BookStyle.FADED);
        return character(y + 20);
    }

    /** What they are like, and how they are in a quarrel, once the player has had to do with them: it helps to find the way to talk. */
    private int character(int y) {
        if (known.character().isEmpty()) {
            return y;
        }
        String key = "hearthvalley.character." + known.character();
        y = canvas.wrapped(Component.translatable(key + ".album").withStyle(ChatFormatting.ITALIC), x, y + 2, width, BookStyle.INK);
        // Children don't quarrel.
        return (friend.child() ? y : canvas.wrapped(Component.translatable(key + ".quarrel").withStyle(ChatFormatting.ITALIC), x, y, width, BookStyle.INK)) + 4;
    }

    /** How many of a colonist's tastes the player knows, in numbers under the mouse. */
    static void bar(BookCanvas canvas, MayorBook.Known known, int x, int y, int width) {
        int right = tastes(canvas, known, x, y, width);
        if (canvas.over(x, y - 2, right - x, BookStyle.HEART)) {
            canvas.tip(Component.translatable("hearthvalley.book.album.count", known.known(), known.size()));
        }
    }

    /** The bar of known tastes with a gift before it, which tells it from the hearts above; where it ends. */
    private static int tastes(BookCanvas canvas, MayorBook.Known known, int x, int y, int width) {
        int barX = x + BookStyle.HEART + 3;
        int barWidth = Math.min(x + width - barX, BookStyle.BAR_WIDTH);
        BookStyle.mark(canvas.graphics, GIFT, x, y - 2);
        BookStyle.knownBar(canvas.graphics, known.known(), known.size(), barX, y, barWidth);
        return barX + barWidth;
    }

    private int company(int x, int y, int width) {
        List<MayorBook.Friend> friends = people(known.friends());
        List<MayorBook.Friend> odds = people(known.odds());
        y = friends.isEmpty() ? canvas.wrapped(Component.translatable("hearthvalley.book.page.friends.none").withStyle(ChatFormatting.ITALIC),
                x, y, width, BookStyle.FADED) + 6 : people("friends", friends, x, y, width);
        return odds.isEmpty() ? y : people("odds", odds, x, y, width);
    }

    private List<MayorBook.Friend> people(List<Integer> who) {
        return who.stream().map(citizen -> state.person(known.colonyId(), citizen)).filter(Objects::nonNull).toList();
    }

    /** Each on a line of their own, a link to their page, with their job under it. */
    private int people(String key, List<MayorBook.Friend> people, int x, int y, int width) {
        canvas.text(heading("hearthvalley.book.page." + key, width), x, y, BookStyle.INK);
        y += LINE + 2;
        int indent = key.equals("odds") ? 8 : 0;
        for (MayorBook.Friend one : people) {
            if (indent > 0) {
                BookStyle.dot(canvas.graphics, BookStyle.ODDS, x, y - 1);
            }
            y = canvas.link(Component.literal(one.name()), x + indent, y, width - indent, BookStyle.INK,
                    () -> open.accept(Citizens.inBook(one.colonyId(), one.citizenId())));
            canvas.text(BookStyle.fit(canvas.font, BookStyle.job(one.jobKey()), width - indent), x + indent, y, BookStyle.FADED);
            y += 14;
        }
        return y + 4;
    }

    private Component heading(String key, int width) {
        return BookStyle.heading(canvas.font, Component.translatable(key), width);
    }

    private static Component visit(int days) {
        return days < 0 ? Component.translatable("hearthvalley.book.visit.never")
                : days == 0 ? Component.translatable("hearthvalley.book.visit.today")
                : Component.translatable("hearthvalley.book.visit.days", days);
    }

    /** @param words each taste is named over its row; otherwise its mark stands before the row and is named under the mouse */
    private int gifts(int y, int width, boolean words) {
        canvas.text(heading("hearthvalley.book.page.gifts", width), x, y, BookStyle.INK);
        y += LINE + 2;
        int left = words ? x : x + MARK;
        int perRow = Math.max(1, (x + width - left + 1) / SLOT);
        for (Taste taste : Taste.values()) {
            Component word = Component.translatable("hearthvalley.book.taste." + taste.name().toLowerCase(Locale.ROOT));
            List<String> items = known.tastes().get(taste.ordinal());
            int height = Math.max(1, (items.size() + perRow - 1) / perRow) * SLOT - 1;
            if (words) {
                BookStyle.tasteMark(canvas.graphics, taste.name(), x, y - 1);
                canvas.text(word, x + MARK, y, BookStyle.FADED);
                y += LINE;
            } else {
                // The mark in the middle of its rows, however many there are.
                BookStyle.tasteMark(canvas.graphics, taste.name(), x, y + (height - BookStyle.HEART) / 2);
                if (canvas.over(x, y, MARK, height)) {
                    canvas.tip(word);
                }
            }
            for (int i = 0; i < items.size(); i++) {
                gift(items.get(i), word, left + (i % perRow) * SLOT, y + (i / perRow) * SLOT);
            }
            y += height + (words ? 5 : 4);
        }
        return y;
    }

    private void gift(String id, Component word, int x, int y) {
        BookStyle.slot(canvas.graphics, x, y);
        ResourceLocation item = id.isEmpty() ? null : ResourceLocation.tryParse(id);
        ItemStack stack = item == null ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(item));
        boolean over = canvas.over(x, y, SLOT - 1, SLOT - 1);
        if (stack.isEmpty()) {
            canvas.text(Component.literal("?"), x + (SLOT - 1 - canvas.font.width("?")) / 2, y + 5, BookStyle.FADED);
            if (over) {
                canvas.tip(Component.translatable("hearthvalley.book.album.unknown"));
            }
            return;
        }
        canvas.graphics.renderItem(stack, x, y);
        if (over) {
            canvas.tip(stack.getHoverName().copy().append(Component.literal(" — ").append(word).withColor(BookStyle.FADED)));
        }
        if (state.marked(person, id)) {
            BookStyle.star(canvas.graphics, x + SLOT - 1, y);
        }
    }
}
