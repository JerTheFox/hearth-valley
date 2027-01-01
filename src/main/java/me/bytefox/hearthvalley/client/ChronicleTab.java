package me.bytefox.hearthvalley.client;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.IntStream;

import me.bytefox.hearthvalley.book.ChroniclePages;
import me.bytefox.hearthvalley.book.ChroniclePages.Ask;
import me.bytefox.hearthvalley.book.ChroniclePages.Departed;
import me.bytefox.hearthvalley.book.ChroniclePages.Season;
import me.bytefox.hearthvalley.book.ChroniclePages.State;
import me.bytefox.hearthvalley.book.ChroniclePages.Year;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The chronicle tab of the mayor's book. The village: a year's seasons on the left, what the chronicler wrote of the one
 * picked beside them; arrows go through the years, and a click on the year lists them all in the seasons' place. The former
 * colonists: everyone who has died, and the past of the one picked. A name in either opens that one's past in the page's
 * place, with a way back; a click on the chronicler's opens the choice of another. A narrow sheet has one of the two at a time.
 */
final class ChronicleTab implements BookTab {
    /** The seasons beside a page. */
    private static final int SEASONS = 150;
    private static final int LINE = BookCanvas.LINE;
    /** Under this the day stands over what happened on it. */
    private static final int WIDE = 230;
    private static final int INDENT = 13;
    /** One of the dead in the list: the name, and the job under it. */
    private static final int ROW = 25;
    /** The dead one can look through without a search. */
    private static final int FEW = 8;

    /** A past opened by a name, and how far down it the player is. */
    private record Visit(int number, Scroll scroll) {
    }

    private final ChronicleShelf shelf;
    private final boolean colony;
    private final SearchField search;
    private final ChroniclerPage chroniclers;
    private final Consumer<EditBox> focus;
    /** The choice of a chronicler is open over either section. */
    private boolean choosing;
    private boolean former;
    /** The year shown, 0 for the one it is while that isn't known. */
    private int year;
    /** The season picked, 0 to 3; -1 until the year is there to pick from. */
    private int season = -1;
    /** The list of years is open. */
    private boolean years;
    /** The one of the dead picked, 0 for none yet. */
    private int picked;
    private Scroll pickedScroll = new Scroll();
    /** Those whose pasts are open one over another, the last on top. */
    private final Deque<Visit> trail = new ArrayDeque<>();
    private final Scroll side = new Scroll();
    private final Scroll page = new Scroll();
    private final Scroll dead = new Scroll();

    ChronicleTab(BookState state, Consumer<EditBox> focus) {
        shelf = state.chronicle;
        colony = state.contents.chronicle().colonyId() != 0;
        search = new SearchField(focus, dead::toTop);
        chroniclers = new ChroniclerPage(state.chroniclers, focus);
        this.focus = focus;
    }

    @Override
    public Component title() {
        return Component.translatable("hearthvalley.book.chronicle");
    }

    @Override
    public String help() {
        return "chronicle";
    }

    @Override
    public ResourceLocation icon() {
        return BookStyle.picture("tab_chronicle");
    }

    @Override
    public boolean fresh() {
        return shelf.fresh();
    }

    @Override
    public void open() {
        turnTo(false);
        year = 0;
        season = -1;
        search.clear();
    }

    private void turnTo(boolean former) {
        this.former = former;
        choosing = false;
        years = false;
        trail.clear();
        page.toTop();
        side.toTop();
    }

    @Override
    public boolean escape() {
        if (choosing) {
            if (!chroniclers.escape()) {
                closeChoice();
            }
        } else if (!trail.isEmpty()) {
            back();
        } else if (years) {
            years = false;
        } else if (former && !search.words().isEmpty()) {
            search.clear();
        } else {
            return false;
        }
        return true;
    }

    private void visit(int number) {
        if (trail.isEmpty() ? former && number == picked : trail.peek().number() == number) {
            return;
        }
        read(number);
    }

    private void read(int number) {
        trail.push(new Visit(number, new Scroll()));
        MayorBookScreen.turnPage();
    }

    private void choose() {
        choosing = true;
        chroniclers.open();
        MayorBookScreen.turnPage();
    }

    private void closeChoice() {
        choosing = false;
        // The search is gone with the page and mustn't keep the keyboard.
        focus.accept(null);
        MayorBookScreen.turnPage();
    }

    private void back() {
        trail.pop();
        MayorBookScreen.turnPage();
    }

    @Override
    public void draw(BookCanvas canvas, SheetLayout sheet) {
        int x = sheet.bodyX();
        int width = sheet.bodyWidth();
        if (!colony) {
            canvas.wrapped(Component.translatable("hearthvalley.book.village.none").withStyle(ChatFormatting.ITALIC), x, sheet.bodyY(), width, BookStyle.FADED);
            return;
        }
        // The one it is says who writes, on every page.
        Year now = shelf.year(0);
        int y = head(canvas, now, x, sheet.bodyY(), width);
        int height = sheet.bodyY() + sheet.bodyHeight() - y;
        if (now == null) {
            PastPage.waiting(canvas, shelf.missing(Ask.YEAR, 0), x, y, width);
        } else if (choosing) {
            if (!chroniclers.draw(canvas, sheet, y, height)) {
                closeChoice();
            }
        } else if (former) {
            former(canvas, sheet, y, height);
        } else {
            village(canvas, now, x, y, width, height);
        }
    }

    /** The two sections and who writes: in the same line if there is room, or under it; where it ends. */
    private int head(BookCanvas canvas, Year now, int x, int y, int width) {
        int right = section(canvas, "hearthvalley.book.village", false, x, y) + LINE;
        right = section(canvas, "hearthvalley.book.chronicle.former", true, right, y);
        if (now != null) {
            Component by = choosing ? Component.translatable("hearthvalley.book.album.back") : now.chronicler() == null ? Component.translatable("hearthvalley.book.chronicle.nobody")
                    : Component.translatable("hearthvalley.book.chronicle.by", now.chronicler().name());
            if (right + 12 + canvas.font.width(by) <= x + width) {
                by(canvas, now, by, x + width - canvas.font.width(by), y);
            } else {
                y += LINE + 2;
                by(canvas, now, BookStyle.fit(canvas.font, by, width), x, y);
            }
        }
        y += LINE + 3;
        BookStyle.rule(canvas.graphics, x, y, width);
        return y + 7;
    }

    /** Who writes, or while another is chosen the way back; just words if nobody does. */
    private void by(BookCanvas canvas, Year now, Component by, int x, int y) {
        int width = canvas.font.width(by);
        if (choosing) {
            canvas.link(by, x, y, width, BookStyle.FADED, () -> {
                if (chroniclers.back()) {
                    MayorBookScreen.turnPage();
                } else {
                    closeChoice();
                }
            });
        } else if (now.chronicler() == null) {
            canvas.text(by, x, y, BookStyle.FADED);
        } else {
            canvas.link(by, x, y, width, BookStyle.FADED, this::choose);
            if (canvas.over(x, y - 1, width, LINE)) {
                canvas.tip(Component.translatable("hearthvalley.book.chronicler.choose"));
            }
        }
    }

    private int section(BookCanvas canvas, String key, boolean section, int x, int y) {
        Component name = Component.translatable(key);
        int width = canvas.font.width(name);
        if (section == former && !choosing) {
            canvas.text(name, x, y, BookStyle.TITLE);
            canvas.graphics.fill(x, y + 9, x + width - 1, y + 10, 0xFF000000 | BookStyle.TITLE);
        } else {
            canvas.link(name, x, y, width, BookStyle.FADED, () -> {
                turnTo(section);
                MayorBookScreen.turnPage();
            });
        }
        return x + width;
    }

    // The village

    private void village(BookCanvas canvas, Year now, int x, int y, int width, int height) {
        if (now.today() == null) {
            canvas.wrapped(Component.translatable("hearthvalley.book.calendar.not_begun").withStyle(ChatFormatting.ITALIC), x, y, width, BookStyle.FADED);
            return;
        }
        if (year == 0) {
            year = now.year();
        }
        Year shown = shelf.year(year);
        if (shown != null && (season < 0 || !open(shown, season))) {
            season = first(shown);
        }
        if (width >= SEASONS + SheetLayout.GAP + SheetLayout.MIN_DETAIL) {
            int below = years(canvas, now, x, y, SEASONS) + 5;
            canvas.scrolled(side, x, below, SEASONS, y + height - below, top -> years ? list(canvas, now, x, top, SEASONS) : seasons(canvas, shown, x, top, SEASONS));
            int left = x + SEASONS + SheetLayout.GAP;
            detail(canvas, shown, left, y, x + width - left, height);
        } else if (!trail.isEmpty()) {
            past(canvas, x, y, width, height);
        } else {
            int below = years(canvas, now, x, y, width - 4 * 16 - 8) + 5;
            marks(canvas, shown, x + width - 4 * 16, y);
            if (years) {
                canvas.scrolled(side, x, below, width, y + height - below, top -> list(canvas, now, x, top, width));
            } else {
                detail(canvas, shown, x, below, width, y + height - below);
            }
        }
    }

    /** Whether there is anything to read of the season. */
    private static boolean open(Year year, int season) {
        State state = year.seasons().get(season).state();
        return state == State.NOW || state == State.OVER;
    }

    /** The one going on, or else the first there is. */
    private static int first(Year year) {
        return IntStream.range(0, 4).filter(one -> year.seasons().get(one).state() == State.NOW).findFirst()
                .orElseGet(() -> IntStream.range(0, 4).filter(one -> open(year, one)).findFirst().orElse(0));
    }

    /** The year with its arrows. A click on it opens the list of years, if there are more. */
    private int years(BookCanvas canvas, Year now, int x, int y, int width) {
        boolean many = now.first() < now.last();
        Component name = Component.translatable("hearthvalley.book.chronicle.year", year).withStyle(ChatFormatting.BOLD);
        int nameWidth = canvas.font.width(name) + (many ? 10 : 0);
        // The star stands between the arrow and the year.
        int nameX = !many ? x : shelf.freshBefore(year) ? x + 9 + BookStyle.STAR + 3 : x + 14;
        boolean over = many && canvas.over(nameX, y - 2, nameWidth, 12);
        canvas.text(name, nameX, y, over ? BookStyle.TITLE : BookStyle.INK);
        if (many) {
            BookStyle.opener(canvas.graphics, nameX + nameWidth - 5, y + 2, years ? '^' : 'v');
            canvas.onClick(nameX, y - 2, nameWidth, 12, () -> {
                years = !years;
                side.toTop();
            });
            if (over) {
                canvas.tip(Component.translatable("hearthvalley.book.chronicle.year.choose"));
            }
            arrow(canvas, "\u2039", "previous", x, y, year > now.first(), -1, shelf.freshBefore(year));
            arrow(canvas, "\u203a", "next", nameX + nameWidth + 8, y, year < now.last(), 1, shelf.freshAfter(year));
        }
        return y + LINE;
    }

    private void arrow(BookCanvas canvas, String arrow, String which, int x, int y, boolean goes, int step, boolean fresh) {
        boolean over = goes && canvas.over(x - 3, y - 2, 11, 12);
        canvas.text(Component.literal(arrow), x, y, over ? BookStyle.TITLE : goes ? BookStyle.INK : 0xFF000000 | BookStyle.RULE);
        if (fresh) {
            BookStyle.star(canvas.graphics, x + 8 + BookStyle.STAR, y - 1);
        }
        if (goes) {
            canvas.onClick(x - 3, y - 2, 11, 12, () -> turnTo(year + step));
            if (over) {
                canvas.tip(Component.translatable("hearthvalley.book.chronicle.year." + which));
            }
        }
    }

    private void turnTo(int year) {
        this.year = year;
        turnTo(false);
        MayorBookScreen.turnPage();
    }

    /** All the years there are, the last first. */
    private int list(BookCanvas canvas, Year now, int x, int y, int width) {
        for (int one = now.last(); one >= now.first(); one--) {
            int number = one;
            canvas.ground(x, y, width, 14, one == year);
            canvas.text(Component.translatable("hearthvalley.book.chronicle.year", one), x + 4, y + 3, BookStyle.INK);
            if (IntStream.range(0, 4).anyMatch(season -> shelf.fresh(number, season))) {
                BookStyle.star(canvas.graphics, x + width - 4, y + 3);
            }
            canvas.onClick(x, y, width, 14, () -> turnTo(number));
            y += 15;
        }
        return y;
    }

    /** The year's seasons with their numbers; those before the chronicle and those to come are pale. */
    private int seasons(BookCanvas canvas, Year shown, int x, int y, int width) {
        for (int i = 0; i < 4; i++) {
            Season one = shown == null ? null : shown.seasons().get(i);
            boolean open = one != null && open(shown, i);
            List<Component> numbers = open ? SeasonNumbers.lines(one, width - 19, canvas.font::width) : List.of();
            int height = 16 + numbers.stream().mapToInt(line -> canvas.font.split(line, width - 19).size() * LINE).sum();
            if (open) {
                canvas.ground(x, y, width, height, i == season && trail.isEmpty());
                int number = i;
                canvas.onClick(x, y, width, height, () -> pick(number));
            }
            BookStyle.mark(canvas.graphics, BookStyle.season(i), x + 4, y + 3);
            Component name = Component.translatable("hearthvalley.season." + CalendarDate.SEASONS[i]);
            canvas.text(name, x + 17, y + 4, open ? BookStyle.INK : BookStyle.FADED);
            if (shelf.fresh(year, i)) {
                BookStyle.star(canvas.graphics, x + 17 + canvas.font.width(name) + 1 + BookStyle.STAR, y + 2);
            }
            int below = y + 14;
            for (Component line : numbers) {
                below = canvas.wrapped(line, x + 17, below, width - 19, BookStyle.FADED);
            }
            y += height + 3;
        }
        return y;
    }

    /** The same on a narrow sheet: their pictures alone. */
    private void marks(BookCanvas canvas, Year shown, int x, int y) {
        GuiGraphics graphics = canvas.graphics;
        for (int i = 0; i < 4; i++) {
            int left = x + i * 16;
            boolean open = shown != null && open(shown, i);
            if (open) {
                canvas.ground(left, y - 3, 15, 14, i == season);
                int number = i;
                canvas.onClick(left, y - 3, 15, 14, () -> pick(number));
            }
            graphics.setColor(1, 1, 1, open ? 1 : 0.35f);
            BookStyle.mark(graphics, BookStyle.season(i), left + 3, y - 1);
            graphics.setColor(1, 1, 1, 1);
            if (shelf.fresh(year, i)) {
                BookStyle.star(graphics, left + 16, y - 6);
            }
            if (canvas.over(left, y - 3, 15, 14)) {
                canvas.tip(Component.translatable("hearthvalley.season." + CalendarDate.SEASONS[i]));
            }
        }
    }

    private void pick(int season) {
        this.season = season;
        years = false;
        trail.clear();
        page.toTop();
        MayorBookScreen.turnPage();
    }

    /** The season picked, or the past opened over it. */
    private void detail(BookCanvas canvas, Year shown, int x, int y, int width, int height) {
        if (!trail.isEmpty()) {
            past(canvas, x, y, width, height);
        } else if (shown == null) {
            PastPage.waiting(canvas, shelf.missing(Ask.YEAR, year), x, y, width);
        } else {
            shelf.read(year, season);
            canvas.scrolled(page, x, y, width, height, top -> season(canvas, shown, shown.seasons().get(season), x, top, width));
        }
    }

    private int season(BookCanvas canvas, Year shown, Season told, int x, int y, int width) {
        Component heading = Component.translatable("hearthvalley.season." + CalendarDate.SEASONS[season]).append(", ")
                .append(Component.translatable("hearthvalley.book.calendar.year", year));
        BookStyle.mark(canvas.graphics, BookStyle.season(season), x, y - 1);
        canvas.text(BookStyle.heading(canvas.font, heading, width - INDENT), x + INDENT, y, BookStyle.INK);
        y += 15;
        if (shown.begins() != null && shown.begins().year() == year && shown.begins().season() == season) {
            y = canvas.wrapped(Component.translatable("hearthvalley.book.chronicle.begins", PastPage.date(shown.begins())).withStyle(ChatFormatting.ITALIC),
                    x, y, width, BookStyle.FADED) + 4;
        }
        if (told.state() == State.BEFORE) {
            // Nobody wrote then: "no changes" would be a guess.
            return canvas.wrapped(Component.translatable("hearthvalley.book.chronicle.before").withStyle(ChatFormatting.ITALIC), x, y, width, BookStyle.FADED);
        }
        if (told.lines().isEmpty() && told.state() == State.NOW) {
            y = canvas.wrapped(Component.translatable("hearthvalley.book.chronicle.nothing").withStyle(ChatFormatting.ITALIC), x, y, width, BookStyle.FADED) + 4;
        }
        int days = width < WIDE ? 0 : told.lines().stream().mapToInt(line -> canvas.font.width(day(line))).max().orElse(0) + 8;
        for (ChroniclePages.Line line : told.lines()) {
            y = line(canvas, line, x, y, width, days) + 5;
        }
        if (told.left() > 0) {
            Component more = Component.translatable("hearthvalley.book.village.more", told.left());
            canvas.text(more, x + days + INDENT, y, BookStyle.FADED);
            if (canvas.over(x + days + INDENT, y - 1, canvas.font.width(more), LINE)) {
                canvas.tip(Component.translatable("hearthvalley.book.chronicle.left"));
            }
            y += LINE + 5;
        }
        return end(canvas, told, x, y, width);
    }

    private static Component day(ChroniclePages.Line line) {
        return Component.translatable("hearthvalley.book.chronicle.day", line.date().day());
    }

    private int line(BookCanvas canvas, ChroniclePages.Line line, int left, int y, int width, int days) {
        BookStyle.mark(canvas.graphics, PastPage.picture(line.kind()), left + days, y - 1);
        int x = left + days + INDENT;
        int room = left + width - x;
        canvas.text(day(line), days > 0 ? left : x, y, BookStyle.FADED);
        y += days > 0 ? 0 : LINE;
        y = words(canvas, line.words().isEmpty() ? List.of(line.fact()) : line.words(), x, y, room, BookStyle.INK);
        return line.unnamed() ? words(canvas, List.of(line.fact()), x, y, room, BookStyle.FADED) : y;
    }

    private int words(BookCanvas canvas, List<Component> words, int x, int y, int width, int color) {
        for (Component one : words) {
            y = canvas.people(one, x, y, width, color, key -> visit(Integer.parseInt(key)));
        }
        return y;
    }

    /** What the season came to and the chronicler's last word, on a ground of their own. */
    private int end(BookCanvas canvas, Season told, int x, int y, int width) {
        int inside = width - 12;
        List<Component> numbers = SeasonNumbers.whole(told, inside, canvas.font::width);
        if (numbers.isEmpty() && told.end().isEmpty()) {
            return y;
        }
        java.util.function.IntUnaryOperator draw = top -> {
            int at = top;
            for (Component line : numbers) {
                at = canvas.wrapped(line, x + 6, at, inside, BookStyle.FADED);
            }
            // One lived through before, by seasons of another length, has its end even while it goes on again.
            at = told.end().isEmpty() ? at : words(canvas, told.end(), x + 6, at + 3, inside, BookStyle.INK);
            if (told.state() == State.NOW) {
                return canvas.wrapped(Component.translatable("hearthvalley.book.chronicle.later").withStyle(ChatFormatting.ITALIC), x + 6, at + 3, inside, BookStyle.FADED);
            }
            return at;
        };
        int height = canvas.measure(draw);
        canvas.graphics.fill(x, y, x + width, y + height + 9, BookStyle.SLOT_INSIDE);
        return draw.applyAsInt(y + 5) + 4;
    }

    // One who lived here

    private void past(BookCanvas canvas, int x, int y, int width, int height) {
        Visit last = trail.peek();
        int below = canvas.link(Component.translatable("hearthvalley.book.album.back"), x, y, width, BookStyle.FADED, this::back) + 3;
        canvas.scrolled(last.scroll(), x, below, width, y + height - below, top -> PastPage.draw(canvas, shelf, last.number(), x, top, width, this::visit));
    }

    private void former(BookCanvas canvas, SheetLayout sheet, int y, int height) {
        int x = sheet.bodyX();
        ChroniclePages.Former all = shelf.former();
        if (all == null) {
            PastPage.waiting(canvas, shelf.missing(Ask.FORMER, 0), x, y, sheet.bodyWidth());
            return;
        }
        if (all.all().isEmpty()) {
            canvas.wrapped(Component.translatable("hearthvalley.book.chronicle.former.none").withStyle(ChatFormatting.ITALIC), x, y, sheet.bodyWidth(), BookStyle.FADED);
            return;
        }
        if (!sheet.split()) {
            if (trail.isEmpty()) {
                // Nobody's past is beside the list here, not even that of the one picked on a wider sheet.
                people(canvas, all.all(), x, y, sheet.bodyWidth(), height, 0, this::read);
            } else {
                past(canvas, x, y, sheet.bodyWidth(), height);
            }
            return;
        }
        if (picked == 0) {
            picked = all.all().getFirst().number();
        }
        people(canvas, all.all(), x, y, SheetLayout.LIST, height, picked, number -> {
            picked = number;
            pickedScroll = new Scroll();
            trail.clear();
            MayorBookScreen.turnPage();
        });
        int left = sheet.detailX();
        int width = sheet.detailWidth();
        if (trail.isEmpty()) {
            canvas.scrolled(pickedScroll, left, y, width, height, top -> PastPage.draw(canvas, shelf, picked, left, top, width, this::visit));
        } else {
            past(canvas, left, y, width, height);
        }
    }

    /** Those who have died, the last first, narrowed to what the player looks for. */
    private void people(BookCanvas canvas, List<Departed> all, int x, int y, int width, int height, int shown, java.util.function.IntConsumer pick) {
        int top = y;
        if (all.size() > FEW) {
            search.draw(canvas, x, y - 1, Math.min(width, SearchField.MAX_WIDTH));
            top += SearchField.HEIGHT + 4;
        }
        List<Departed> found = all.size() > FEW ? found(all, search.words()) : all;
        canvas.scrolled(dead, x, top, width, y + height - top, from -> {
            if (found.isEmpty()) {
                return canvas.wrapped(Component.translatable("hearthvalley.book.search.none").withStyle(ChatFormatting.ITALIC), x, from, width, BookStyle.FADED);
            }
            int at = from;
            for (Departed one : found) {
                if (canvas.visible(at, ROW)) {
                    row(canvas, one, x, at, width, one.number() == shown, pick);
                }
                at += ROW + 1;
            }
            return at;
        });
    }

    /** Those whose name or last job has the words in it. */
    static List<Departed> found(List<Departed> all, String query) {
        String words = PeopleList.plain(query.strip());
        return all.stream().filter(one -> PeopleList.plain(one.name()).contains(words)
                || !one.job().isEmpty() && PeopleList.plain(BookStyle.job(one.job()).getString()).contains(words)).toList();
    }

    private static void row(BookCanvas canvas, Departed one, int x, int y, int width, boolean shown, java.util.function.IntConsumer pick) {
        canvas.ground(x, y, width, ROW, shown);
        Component died = one.died() == null ? Component.empty() : Component.translatable("hearthvalley.book.chronicle.year", one.died().year());
        canvas.right(died, x + width - 4, y + 3, BookStyle.FADED);
        canvas.text(BookStyle.fit(canvas.font, Component.literal(one.name()), width - 14 - canvas.font.width(died)), x + 4, y + 3, BookStyle.INK);
        if (!one.job().isEmpty()) {
            canvas.text(BookStyle.fit(canvas.font, BookStyle.job(one.job()), width - 8), x + 4, y + 14, BookStyle.FADED);
        }
        canvas.onClick(x, y, width, ROW, () -> pick.accept(one.number()));
    }
}
