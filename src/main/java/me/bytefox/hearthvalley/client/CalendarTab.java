package me.bytefox.hearthvalley.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntUnaryOperator;
import java.util.stream.Stream;

import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.colony.Citizens;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

/**
 * The calendar tab of the mayor's book: on the left the day picked (today at first), its holiday and whose birthday it
 * is, and what is coming next; on the right a season as a grid of its days, with a picture on the holidays, a cake on the
 * birthdays the player knows and today framed; arrows go through the seasons. A holiday's page opens in the grid's place,
 * on a large sheet over a smaller grid, on the smallest over the whole sheet.
 */
final class CalendarTab implements BookTab {
    /** The garland: a holiday of any kind. */
    static final ResourceLocation HOLIDAY = ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "textures/gui/holiday_mark.png");
    private static final int COLUMNS = SeasonGrid.COLUMNS;
    private static final int LINE = 11;
    /** The least the list of coming events holds, even if it takes scrolling. */
    private static final int AHEAD = 4;
    /** The least width of the grid. */
    private static final int MIN_GRID = 132;
    /** Under this the sheet is too narrow for a holiday beside the day. */
    private static final int TWO = 300;
    /** The least height of a day in the grid under a holiday. */
    private static final int MIN_CELL_HEIGHT = 30;
    /** The least width of the list where a birthday shows the hearts. */
    private static final int HEARTS = 170;

    private final BookState state;
    private final Consumer<String> openPerson;
    /** The first colony's; null for no colony. */
    private final MayorBook.Calendar calendar;
    /** The star is for a holiday or a known birthday today, until the tab is opened. */
    private boolean seen;
    /** The season shown (0-3) and the day picked, by day of the year. */
    private int season;
    private int picked;
    /** The holiday whose page is open, or null. */
    private String holiday;
    private final Scroll side = new Scroll();
    private final Scroll page = new Scroll();

    CalendarTab(BookState state, Consumer<String> openPerson) {
        this.state = state;
        this.openPerson = openPerson;
        this.calendar = state.contents.calendars().isEmpty() ? null : state.contents.calendars().get(0);
        toToday();
    }

    private void toToday() {
        if (calendar != null) {
            season = calendar.date() == null ? 0 : calendar.date().season();
            picked = Coming.today(calendar);
        }
    }

    @Override
    public Component title() {
        return Component.translatable("hearthvalley.book.calendar");
    }

    @Override
    public String help() {
        return "calendar";
    }

    @Override
    public ResourceLocation icon() {
        return ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "textures/gui/tab_calendar.png");
    }

    @Override
    public boolean fresh() {
        return !seen && state.contents.calendars().stream().anyMatch(one -> one.today() && (!one.holiday().isEmpty()
                || one.date() != null && one.birthdays().stream().anyMatch(day -> day.day() == Coming.today(one))));
    }

    @Override
    public void open() {
        seen = true;
        holiday = null;
        side.toTop();
        toToday();
    }

    void openHoliday(String id) {
        holiday = id;
        page.toTop();
        calendar.holidays().stream().filter(one -> one.what().equals(id)).findFirst().ifPresent(one -> {
            picked = one.day();
            season = picked / calendar.seasonDays();
            side.toTop();
        });
        MayorBookScreen.turnPage();
    }

    private void closeHoliday() {
        holiday = null;
        MayorBookScreen.turnPage();
    }

    @Override
    public void draw(BookCanvas canvas, SheetLayout sheet) {
        int x = sheet.bodyX();
        int y = sheet.bodyY();
        int width = sheet.bodyWidth();
        int height = sheet.bodyHeight();
        if (calendar == null) {
            canvas.wrapped(Component.translatable("hearthvalley.book.village.none").withStyle(ChatFormatting.ITALIC), x, y, width, BookStyle.FADED);
            return;
        }
        if (holiday != null && width < TWO) {
            canvas.scrolled(page, x, y, width, height, top -> HolidayPage.draw(canvas, holiday, calendar, x, top, width, true, this::closeHoliday, state, openPerson));
            return;
        }
        if (calendar.date() == null) {
            canvas.wrapped(Component.translatable("hearthvalley.book.calendar.not_begun").withStyle(ChatFormatting.ITALIC), x, colony(canvas, x, y, width), width, BookStyle.FADED);
            return;
        }
        int sideWidth = Math.clamp(width - SheetLayout.GAP - MIN_GRID, SheetLayout.MIN_DETAIL, SheetLayout.LIST);
        int gridX = x + sideWidth + SheetLayout.GAP;
        int gridWidth = width - sideWidth - SheetLayout.GAP;
        int gridY = colony(canvas, gridX, y, gridWidth);
        right(canvas, gridX, gridY, gridWidth, y + height - gridY);
        canvas.scrolled(side, x, y, sideWidth, height, top -> {
            int end = day(canvas, x, top, sideWidth) + 2;
            BookStyle.rule(canvas.graphics, x, end, sideWidth);
            return ahead(canvas, x, end + 7, sideWidth, top + height);
        });
    }

    /** The colony's name, only for a player with several; where it ends. */
    private int colony(BookCanvas canvas, int x, int y, int width) {
        if (state.contents.calendars().size() < 2) {
            return y;
        }
        canvas.text(BookStyle.fit(canvas.font, Component.literal(calendar.colony()).withStyle(ChatFormatting.BOLD), width), x, y, BookStyle.INK);
        return y + 14;
    }

    /** The season, or a holiday's page, with the season under it if there is room. */
    private void right(BookCanvas canvas, int x, int y, int width, int height) {
        if (holiday == null) {
            grid(canvas, x, y, width, height);
            return;
        }
        IntUnaryOperator story = top -> HolidayPage.draw(canvas, holiday, calendar, x, top, width, false, this::closeHoliday, state, openPerson);
        int under = canvas.measure(story) + 12;
        if (width >= TWO && SeasonGrid.cellHeight(height - under - 14, calendar.seasonDays()) >= MIN_CELL_HEIGHT) {
            story.applyAsInt(y);
            BookStyle.rule(canvas.graphics, x, y + under - 8, width);
            grid(canvas, x, y + under, width, height - under);
        } else {
            canvas.scrolled(page, x, y, width, height, story);
        }
    }

    /** The season's heading with its arrows, and its days. */
    private void grid(BookCanvas canvas, int x, int y, int width, int height) {
        Component heading = Component.translatable("hearthvalley.season." + CalendarDate.SEASONS[season]).append(", ")
                .append(Component.translatable("hearthvalley.book.calendar.year", calendar.date().year()));
        int room = width - 20;
        // On the smallest screen the words need the picture's place too.
        int indent = canvas.font.width(heading) <= room - 12 ? 12 : 0;
        if (indent > 0) {
            BookStyle.mark(canvas.graphics, BookStyle.season(season), x, y - 1);
        }
        // Bold only where the grid is wide: beside a long date it would be the louder of the two.
        Component words = width > 150 ? BookStyle.heading(canvas.font, heading, room - indent) : heading;
        canvas.text(BookStyle.fit(canvas.font, words, room - indent), x + indent, y, BookStyle.INK);
        arrow(canvas, "\u2039", x + width - 18, y, -1);
        arrow(canvas, "\u203a", x + width - 7, y, 1);
        int cellWidth = (width + 2) / COLUMNS;
        int cellHeight = SeasonGrid.cellHeight(height - 14, calendar.seasonDays());
        for (int i = 0; i < calendar.seasonDays(); i++) {
            cell(canvas, i, x + (i % COLUMNS) * cellWidth, y + 14 + (i / COLUMNS) * cellHeight, cellWidth, cellHeight);
        }
    }

    private void arrow(BookCanvas canvas, String arrow, int x, int y, int step) {
        canvas.text(Component.literal(arrow), x, y, canvas.over(x - 3, y - 2, 11, 12) ? BookStyle.TITLE : BookStyle.INK);
        canvas.onClick(x - 3, y - 2, 11, 12, () -> season = Math.floorMod(season + step, 4));
    }

    /** A day: its number, its marks, and what is on it where the words fit whole. */
    private void cell(BookCanvas canvas, int index, int x, int y, int width, int height) {
        GuiGraphics graphics = canvas.graphics;
        int day = season * calendar.seasonDays() + index;
        boolean today = day == Coming.today(calendar);
        boolean past = day < Coming.today(calendar);
        // Today stands out warm even when another is picked; days gone by this year fade, as crossed off.
        graphics.fill(x, y, x + width - 2, y + height - 2, today ? BookStyle.DAY_TODAY : past ? BookStyle.DAY_PAST : BookStyle.SLOT_INSIDE);
        boolean over = canvas.over(x, y, width - 2, height - 2);
        if (today || day == picked || over) {
            graphics.renderOutline(x - 1, y - 1, width, height, today || day == picked ? BookStyle.FRAME : BookStyle.SLOT_EDGE);
        }
        int ink = past ? BookStyle.FADED : BookStyle.INK;
        canvas.text(Component.literal(Integer.toString(index + 1)), x + 2, y + 2, ink);
        String feast = holiday(day);
        List<Integer> birthdays = birthdays(day);
        if (feast != null || !birthdays.isEmpty()) {
            BookStyle.mark(graphics, feast != null ? BookStyle.holiday(feast) : BookStyle.BIRTHDAY, x + width - 12, y + height - 12);
        }
        if (feast != null && !birthdays.isEmpty()) {
            graphics.fill(x + 2, y + height - 5, x + 5, y + height - 3, 0xFF000000 | BookStyle.NEW);
        }
        int at = y + 13;
        for (Component name : words(canvas, feast, birthdays, width, height)) {
            for (FormattedCharSequence line : canvas.font.split(name, width - 5)) {
                graphics.drawString(canvas.font, line, x + 2, at, ink, false);
                at += SeasonGrid.LINE;
            }
            at += SeasonGrid.APART;
        }
        if (over) {
            canvas.tip(Component.translatable("hearthvalley.date." + CalendarDate.SEASONS[season], index + 1));
        }
        canvas.onClick(x, y, width - 2, height - 2, () -> pick(day));
    }

    /** The holiday and those born on the day if all of it fits in its cell, else the holiday alone, else nothing. */
    private List<Component> words(BookCanvas canvas, String feast, List<Integer> birthdays, int width, int height) {
        List<Component> holiday = feast == null ? List.of() : List.of(Component.translatable("hearthvalley.holiday." + feast));
        List<Component> all = new ArrayList<>(holiday);
        state.names(calendar.colonyId(), birthdays).forEach(name -> all.add(Component.literal(name)));
        return fits(canvas, all, width, height) ? all : fits(canvas, holiday, width, height) ? holiday : List.of();
    }

    private static boolean fits(BookCanvas canvas, List<Component> names, int width, int height) {
        List<Integer> words = names.stream().flatMap(name -> Stream.of(name.getString().split(" "))).map(canvas.font::width).toList();
        int lines = names.stream().mapToInt(name -> canvas.font.split(name, width - 5).size()).sum();
        return SeasonGrid.fits(words, lines, names.size(), width, height);
    }

    /** Another day; with a holiday's page open, its own holiday's, or the grid again. */
    private void pick(int day) {
        String feast = holiday(day);
        if (holiday != null && feast != null) {
            openHoliday(feast);
            return;
        }
        holiday = null;
        picked = day;
        side.toTop();
    }

    /** Whether a day's holiday is explained under its name: the words say "today", and beside its page it has been said. */
    static boolean explained(int day, int today, String feast, String page) {
        return day == today && !feast.equals(page);
    }

    /** The day picked: its holiday and whose birthday it is, each a link. */
    private int day(BookCanvas canvas, int x, int y, int width) {
        Component today = Component.translatable("hearthvalley.book.calendar.today");
        Component date = BookStyle.capital(Component.translatable("hearthvalley.date." + CalendarDate.SEASONS[picked / calendar.seasonDays()],
                picked % calendar.seasonDays() + 1));
        boolean now = picked == Coming.today(calendar);
        canvas.text(BookStyle.heading(canvas.font, date, now ? width - canvas.font.width(today) - 6 : width), x, y, BookStyle.INK);
        if (now) {
            canvas.right(today, x + width, y, BookStyle.FADED);
        }
        y += 14;
        String feast = holiday(picked);
        List<Integer> birthdays = birthdays(picked);
        if (feast != null) {
            y = feast(canvas, feast, x, y, width) + 1;
            y = explained(picked, Coming.today(calendar), feast, holiday)
                    ? canvas.wrapped(Component.translatable("hearthvalley.holiday." + feast + ".about"), x, y, width, BookStyle.FADED) + 4 : y + 2;
        }
        for (int citizen : birthdays) {
            MayorBook.Friend friend = state.person(calendar.colonyId(), citizen);
            if (friend == null) {
                continue;
            }
            y = birthday(canvas, friend, x, y, width);
            canvas.text(BookStyle.fit(canvas.font, BookStyle.job(friend.jobKey()), width - 12), x + 12, y, BookStyle.FADED);
            y += LINE;
            if (width >= HEARTS) {
                BookStyle.hearts(canvas.graphics, friend.halfHearts(), x + 12, y - 1);
                y += 10;
            }
            y += 3;
        }
        return feast == null && birthdays.isEmpty()
                ? canvas.wrapped(Component.translatable("hearthvalley.book.calendar.ordinary").withStyle(ChatFormatting.ITALIC), x, y, width, BookStyle.FADED) + 1 : y;
    }

    /** What's coming after today, as much of it as fits: holidays and the birthdays the player knows, and in how many days. */
    private int ahead(BookCanvas canvas, int x, int y, int width, int bottom) {
        Component heading = Component.translatable("hearthvalley.book.calendar.ahead");
        canvas.text(BookStyle.heading(canvas.font, heading, width), x, y, BookStyle.INK);
        y += 14;
        List<Coming> ahead = Coming.after(calendar).stream()
                .filter(one -> one.feast() || state.person(calendar.colonyId(), one.citizen()) != null).toList();
        if (ahead.isEmpty()) {
            return canvas.wrapped(Component.translatable("hearthvalley.book.calendar.none").withStyle(ChatFormatting.ITALIC), x, y, width, BookStyle.FADED);
        }
        int room = bottom - y;
        int gap = room > 250 ? 10 : 4;
        int shown = SeasonGrid.shown(ahead.size(), i -> canvas.measure(at -> coming(canvas, ahead.get(i), x, at, width)), gap, room, AHEAD);
        for (Coming one : ahead.subList(0, shown)) {
            y = coming(canvas, one, x, y, width) + gap;
        }
        return y - gap;
    }

    private int coming(BookCanvas canvas, Coming one, int x, int y, int width) {
        Component when = one.in() == 1 ? one.when() : Component.translatable("hearthvalley.book.visit.short.days", one.in());
        canvas.right(when, x + width, y, BookStyle.FADED);
        int room = width - canvas.font.width(when) - 6;
        return one.feast() ? feast(canvas, one.holiday(), x, y, room) : birthday(canvas, state.person(calendar.colonyId(), one.citizen()), x, y, room);
    }

    /** A holiday's picture and name, a link to its page. */
    private int feast(BookCanvas canvas, String id, int x, int y, int width) {
        mark(canvas, BookStyle.holiday(id), "hearthvalley.book.holiday", x, y);
        return canvas.link(Component.translatable("hearthvalley.holiday." + id), x + 12, y, width - 12, BookStyle.INK, () -> openHoliday(id));
    }

    /** A cake and a name, a link to the colonist's page. */
    private int birthday(BookCanvas canvas, MayorBook.Friend friend, int x, int y, int width) {
        mark(canvas, BookStyle.BIRTHDAY, "hearthvalley.book.birthday", x, y);
        return canvas.link(Component.literal(friend.name()), x + 12, y, width - 12, BookStyle.INK,
                () -> openPerson.accept(Citizens.inBook(calendar.colonyId(), friend.citizenId())));
    }

    private static void mark(BookCanvas canvas, ResourceLocation mark, String words, int x, int y) {
        BookStyle.mark(canvas.graphics, mark, x, y - 1);
        if (canvas.over(x, y - 1, BookStyle.HEART, LINE)) {
            canvas.tip(Component.translatable(words));
        }
    }

    private String holiday(int day) {
        return calendar.holidays().stream().filter(h -> h.day() == day).map(MayorBook.Day::what).findFirst().orElse(null);
    }

    private List<Integer> birthdays(int day) {
        return calendar.birthdays().stream().filter(b -> b.day() == day).map(MayorBook.Birthday::citizenId).toList();
    }
}
