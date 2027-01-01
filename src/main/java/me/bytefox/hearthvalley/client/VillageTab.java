package me.bytefox.hearthvalley.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.api.FeedEntry;
import me.bytefox.hearthvalley.bonus.ColonyEffects;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.calendar.ExchangeWords;
import me.bytefox.hearthvalley.calendar.CalendarDate;
import me.bytefox.hearthvalley.feed.Feed;
import net.minecraft.ChatFormatting;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * The village tab of the mayor's book, its home page. On top the colony, the date, its mood and cohesion with what it
 * gives; on the left today's holiday if there is one, then what the requests are up to, who needs the mayor, and why and where they are, or on a quiet day what is coming; beside it the
 * news; at the bottom how many there are, a click on a number opening its list. A narrow sheet has it all in one scroll.
 */
final class VillageTab implements BookTab {
    private static final int LINE = BookCanvas.LINE;
    /** From a block's title to what is under it. */
    private static final int TITLE = 14;
    /** Under this width everything goes in one scroll; from the next the news have a third. */
    private static final int COLUMNS = 300;
    private static final int THIRDS = 560;
    private static final int NEWS = 136;
    /** From a row's picture to its words. */
    private static final int TEXT = 23;
    private static final int CROSS = 11;
    private static final int LONG_BAR = 220;
    private static final int SHORT_BAR = 70;
    /** What a colonist says in a tooltip is no wider. */
    private static final int SAYING = 200;
    /** Coming events go under the cards with this much room left, or this few cards. */
    private static final int ROOM = 70;
    private static final int FEW = 4;

    /** A number at the bottom with its list, "" for one without. */
    private record Number(Component words, String list) {
    }

    private final BookState state;
    private final Consumer<String> openPerson;
    private final Consumer<String> openHoliday;
    private final Runnable openRequests;
    /** The kind of the group that is open, or "". */
    private String group = "";
    /** The number whose list is open, or "". */
    private String number = "";
    private final Scroll cards = new Scroll();
    private final Scroll list = new Scroll();
    private final Scroll news = new Scroll();

    VillageTab(BookState state, Consumer<String> openPerson, Consumer<String> openHoliday, Runnable openRequests) {
        this.openRequests = openRequests;
        this.openHoliday = openHoliday;
        this.state = state;
        this.openPerson = openPerson;
    }

    @Override
    public Component title() {
        return Component.translatable("hearthvalley.book.village");
    }

    @Override
    public String help() {
        return "village";
    }

    @Override
    public ResourceLocation icon() {
        return ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "textures/gui/tab_village.png");
    }

    @Override
    public boolean fresh() {
        return false;
    }

    @Override
    public void open() {
        group = "";
        number = "";
        cards.toTop();
        news.toTop();
    }

    @Override
    public void draw(BookCanvas canvas, SheetLayout sheet) {
        int x = sheet.bodyX();
        int top = sheet.bodyY();
        int width = sheet.bodyWidth();
        int height = sheet.bodyHeight();
        if (state.contents.villages().isEmpty()) {
            canvas.wrapped(Component.translatable("hearthvalley.book.village.none").withStyle(ChatFormatting.ITALIC), x, top, width, BookStyle.FADED);
            return;
        }
        // A book is of one colony.
        MayorBook.Village village = state.contents.villages().get(0);
        ColonyPeople people = new ColonyPeople(canvas, state, village.colonyId(), openPerson);
        if (width < COLUMNS) {
            if (!number.isEmpty()) {
                canvas.scrolled(list, x, top, width, height, y -> numberList(people, village, x, y, width));
                return;
            }
            canvas.scrolled(cards, x, top, width, height, from -> {
                int y = head(canvas, village, x, from, width);
                y = RequestsTab.home(canvas, state, x, holiday(people, x, y, width), width, openRequests);
                y = needs(people, village, x, y, width, 0) + 3;
                BookStyle.rule(canvas.graphics, x, y, width);
                y = news(people, village, x, y + 7, width) + 2;
                return numbers(canvas, village, x, y, width) + 2;
            });
            return;
        }
        int y = head(canvas, village, x, top, width);
        int footer = top + height - canvas.measure(at -> numbers(canvas, village, x, at, width)) + 3;
        int room = footer - y - 4;
        int newsWidth = width >= THIRDS ? (width - SheetLayout.GAP) / 3 : NEWS;
        int left = width - newsWidth - SheetLayout.GAP;
        if (number.isEmpty()) {
            canvas.scrolled(cards, x, y, left, room, at -> {
                int under = RequestsTab.home(canvas, state, x, holiday(people, x, at, left), left, openRequests);
                return needs(people, village, x, under, left, room - (under - at));
            });
        } else {
            canvas.scrolled(list, x, y, left, room, at -> numberList(people, village, x, at, left));
        }
        canvas.graphics.fill(x + left + 10, y, x + left + 11, y + room, BookStyle.RULE);
        int newsX = x + left + SheetLayout.GAP;
        canvas.scrolled(news, newsX, y, newsWidth, room, at -> news(people, village, newsX, at, newsWidth));
        numbers(canvas, village, x, footer, width);
    }

    /** The colony, the date and the mood; cohesion with its steps and what it gives. */
    private static int head(BookCanvas canvas, MayorBook.Village village, int x, int y, int width) {
        int moodWidth = mood(canvas, village, x + width, y, width >= COLUMNS);
        Component colony = BookStyle.fit(canvas.font, Component.literal(village.colony()).withStyle(ChatFormatting.BOLD), width - moodWidth - 8);
        canvas.text(colony, x, y, BookStyle.INK);
        MayorBook.Date date = village.date();
        Component day = date == null ? Component.translatable("hearthvalley.book.village.date.none")
                : Component.translatable("hearthvalley.book.village.date", Component.translatable("hearthvalley.season." + CalendarDate.SEASONS[date.season()]), date.day(), date.year());
        int dayX = x + canvas.font.width(colony) + 10;
        boolean beside = dayX + 12 + canvas.font.width(day) + 8 <= x + width - moodWidth;
        if (!beside) {
            dayX = x;
            y += 11;
        }
        if (date != null) {
            BookStyle.mark(canvas.graphics, BookStyle.season(date.season()), dayX, y - 1);
            dayX += 12;
        }
        canvas.text(day, dayX, y, BookStyle.FADED);
        y = cohesion(canvas, village, x, y + (beside ? 15 : 13), width);
        BookStyle.rule(canvas.graphics, x, y, width);
        return y + 7;
    }

    /**
     * The mood on the right: its picture and word, or on a narrow sheet the picture alone; what it is under the mouse, on a
     * holiday of the real world with its greeting, otherwise with what it comes from. How wide it is.
     */
    private static int mood(BookCanvas canvas, MayorBook.Village village, int right, int y, boolean word) {
        String mood = village.mood();
        Component words = Component.translatable("hearthvalley.mood." + mood);
        int width = word ? canvas.font.width(words) + 11 : BookStyle.HEART;
        RealHoliday holiday = RealHoliday.over(mood, HearthHoliday.holidays(), HearthHoliday.today());
        BookStyle.hearth(canvas.graphics, mood, holiday, right - width, y - 1);
        if (word) {
            canvas.right(words, right, y, BookStyle.INK);
        }
        if (canvas.over(right - width, y - 1, width, LINE)) {
            Component what = Component.translatable("hearthvalley.book.village.mood", words);
            String more = holiday == null ? why(village.why()) : holiday.greeting();
            if (more == null) {
                canvas.tipBelow(y + LINE, what);
            } else {
                canvas.tipBelow(y + LINE, what, Component.translatable(more).withStyle(ChatFormatting.GRAY));
            }
        }
        return width;
    }

    /** The lang key of what a mood comes from, by its occasion; null for a calm village and a holiday, whose picture says it. */
    static String why(String occasion) {
        return switch (occasion) {
            case "raid", "raid_over", "death", "birth", "grown_up", "newcomer", "illness", "unhappy" -> "hearthvalley.mood.why." + occasion;
            case "building_built", "building_upgraded" -> "hearthvalley.mood.why.building";
            default -> null;
        };
    }

    private static int cohesion(BookCanvas canvas, MayorBook.Village village, int x, int y, int width) {
        String arrow = village.trend() > 0 ? " \u2191" : village.trend() < 0 ? " \u2193" : "";
        Component value = Component.translatable("hearthvalley.book.village.cohesion", Component.literal(village.cohesion() + arrow).withStyle(ChatFormatting.BOLD));
        canvas.text(value, x, y, BookStyle.INK);
        int barX = x + canvas.font.width(value) + 8;
        boolean gives = !village.steps().good().none();
        boolean now = gives && !village.effect().none();
        Component from = gives ? Component.translatable("hearthvalley.book.village.bonuses_from", ColonyEffects.GOOD) : Component.empty();
        int bonusWidth = now ? BonusRow.width(canvas, village.effect()) : canvas.font.width(from);
        int free = x + width - barX - bonusWidth - 14;
        boolean beside = free >= SHORT_BAR;
        int barWidth = beside ? Math.min(LONG_BAR, free) : x + width - barX;
        bar(canvas, village.cohesion(), barX, y, barWidth, gives);
        if (gives && canvas.over(x, y - 3, width, 22)) {
            boolean mark = canvas.over(barX + CohesionBar.step(barWidth, ColonyEffects.LOW) - 8, y - 3, 17, 22);
            List<Component> steps = mark && village.cohesion() >= ColonyEffects.LOW ? low(village) : steps(village);
            if (!steps.isEmpty()) {
                canvas.tipBelow(y + 19, steps.toArray(Component[]::new));
            }
        }
        if (beside) {
            bonuses(canvas, village, now, from, barX + barWidth + 13, y);
            return y + (gives ? 20 : 14);
        }
        if (bonusWidth <= barX + CohesionBar.step(barWidth, ColonyEffects.LOW) - 14 - x) {
            bonuses(canvas, village, now, from, x, y + 10);
            return y + 21;
        }
        bonuses(canvas, village, now, from, x, y + 20);
        return y + 33;
    }

    /** What the village has now, or from where on it will. */
    private static void bonuses(BookCanvas canvas, MayorBook.Village village, boolean now, Component from, int x, int y) {
        if (now) {
            BonusRow.draw(canvas, village.effect(), x, y);
        } else {
            canvas.text(from, x, y, BookStyle.FADED);
        }
    }

    private static void bar(BookCanvas canvas, int cohesion, int x, int y, int width, boolean steps) {
        var graphics = canvas.graphics;
        boolean slow = steps && cohesion < ColonyEffects.LOW;
        CohesionBar.draw(graphics, cohesion, slow, x, y, width);
        for (int at : steps ? new int[] {ColonyEffects.LOW, ColonyEffects.GOOD, ColonyEffects.TOP} : new int[0]) {
            int markX = x + CohesionBar.step(width, at);
            graphics.fill(markX, y - 2, markX + 1, y + 8, BookStyle.FRAME);
            canvas.text(Component.literal(Integer.toString(at)), markX - 5, y + 10, slow && at == ColonyEffects.LOW ? BookStyle.URGENT : BookStyle.FADED);
        }
    }

    /** What the mark of the slowdown means, and what brings a village there. */
    static List<Component> low(MayorBook.Village village) {
        return List.of(Component.translatable("hearthvalley.book.village.step.low", ColonyEffects.LOW, BonusRow.words(ColonyEffects.low(village.steps().good()))),
                Component.translatable("hearthvalley.book.village.step.low.why").withStyle(ChatFormatting.GRAY));
    }

    /**
     * What the pictures in the row are, and what the top step gives if it is still ahead, with the research it waits for; in
     * a village that works slower, why it does and what helps.
     */
    static List<Component> steps(MayorBook.Village village) {
        if (village.cohesion() < ColonyEffects.LOW) {
            return List.of(Component.translatable("hearthvalley.book.village.step.slow", BonusRow.words(ColonyEffects.low(village.steps().good()))),
                    Component.translatable("hearthvalley.book.village.step.slow.help").withStyle(ChatFormatting.GRAY));
        }
        List<Component> lines = new ArrayList<>();
        var steps = village.steps();
        if (!village.effect().none()) {
            lines.add(Component.translatable("hearthvalley.book.village.step.now", BonusRow.words(village.effect())));
        } else {
            lines.add(Component.translatable("hearthvalley.book.village.step", ColonyEffects.GOOD, BonusRow.words(steps.good())));
        }
        if (village.cohesion() < ColonyEffects.TOP || !steps.open()) {
            lines.add(steps.open() ? Component.translatable("hearthvalley.book.village.step", ColonyEffects.TOP, BonusRow.words(steps.top()))
                    : Component.translatable("hearthvalley.book.village.step.research", ColonyEffects.TOP,
                            Component.translatable("com.hearthvalley.research.community.strong_community.name"), BonusRow.words(steps.top())));
        }
        return lines;
    }

    private MayorBook.Calendar calendar(int colony) {
        return state.contents.calendars().stream().filter(one -> one.colonyId() == colony).findFirst().orElse(null);
    }

    /** Today's holiday on a tinted ground: what there is to do with whom, or what came of it. Its title opens its page. */
    private int holiday(ColonyPeople people, int x, int y, int width) {
        MayorBook.Calendar calendar = state.today(calendar(people.colony()));
        if (calendar == null || ExchangeWords.told(calendar).isEmpty()) {
            return y;
        }
        int height = people.canvas().measure(at -> holiday(people, calendar, x, at, width));
        people.canvas().graphics.fill(x - 3, y - 4, x + width + 3, y + height + 1, BookStyle.HOVER);
        return holiday(people, calendar, x, y, width) + 10;
    }

    private int holiday(ColonyPeople people, MayorBook.Calendar calendar, int x, int y, int width) {
        BookCanvas canvas = people.canvas();
        String id = ExchangeWords.told(calendar);
        BookStyle.framed(canvas.graphics, BookStyle.holiday(id), x, y);
        int textX = x + TEXT;
        int textWidth = width - TEXT;
        Component title = Component.translatable("hearthvalley.book.village." + (calendar.holiday().isEmpty() ? "holiday.yesterday" : "holiday"), Component.translatable("hearthvalley.holiday." + id))
                .withStyle(ChatFormatting.BOLD);
        int end = canvas.link(title, textX, y, textWidth - 8, BookStyle.INK, () -> openHoliday.accept(id));
        if (canvas.font.width(title) <= textWidth - 8) {
            BookStyle.opener(canvas.graphics, textX + canvas.font.width(title) + 3, y + 1, '>');
        }
        Component task = HolidayToday.task(calendar, BookState.reader());
        end = canvas.wrapped(task == null ? Component.translatable("hearthvalley.holiday." + id + ".about") : task, textX, end + 2, textWidth, BookStyle.INK);
        if (task != null) {
            end = HolidayToday.people(people, calendar, textX, end, textWidth, false);
        }
        return Math.max(end, y + 18);
    }

    /** Everyone who needs the mayor, then what is coming if there is room; on a quiet day that alone. */
    private int needs(ColonyPeople people, MayorBook.Village village, int x, int y, int width, int room) {
        BookCanvas canvas = people.canvas();
        ComingUp coming = new ComingUp(people, calendar(village.colonyId()));
        List<NeedGroup> groups = NeedGroup.of(village.needed(), need -> state.hidden(village.colonyId(), need));
        long hidden = village.needed().stream().filter(need -> state.hidden(village.colonyId(), need)).count();
        int top = y;
        canvas.text(Component.translatable("hearthvalley.book.village.need").withStyle(ChatFormatting.BOLD), x, y, groups.isEmpty() ? BookStyle.INK : BookStyle.TITLE);
        y += TITLE;
        if (groups.isEmpty()) {
            y = (hidden > 0 ? hidden(canvas, village.colonyId(), hidden, x, y, width)
                    : canvas.wrapped(Component.translatable("hearthvalley.book.village.attention.none").withStyle(ChatFormatting.ITALIC), x, y, width, BookStyle.FADED)) + 6;
            return coming.draw(x, y, width, room - (y - top), true);
        }
        for (NeedGroup one : groups) {
            y = one.single() ? row(people, one, x, y, width) : group(people, one, x, y, width);
        }
        if (hidden > 0) {
            y = hidden(canvas, village.colonyId(), hidden, x, y, width) + 4;
        }
        int left = room - (y - top);
        if (left <= ROOM && groups.size() >= FEW) {
            return y;
        }
        int from = y + 9;
        int end = coming.draw(x, from, width, left - 9, false);
        if (end == from) {
            return y;
        }
        BookStyle.rule(canvas.graphics, x, y + 2, width);
        return end;
    }

    /** How many the player hid; a click has them all back. */
    private int hidden(BookCanvas canvas, int colony, long count, int x, int y, int width) {
        return canvas.link(Component.translatable("hearthvalley.book.village.hidden", count), x, y, width, BookStyle.FADED, () -> {
            state.back(colony);
            MayorBookScreen.turnPage();
        });
    }

    /** The mod's picture of a need; hunger has none ({@link BookStyle#need}). */
    static ResourceLocation picture(String kind) {
        return switch (kind) {
            case "birthday_tomorrow" -> BookStyle.BIRTHDAY;
            case "sick", "sick_no_healer" -> BookStyle.picture("village_sick");
            case "grudge" -> BookStyle.picture("village_grudge");
            case "request_waiting" -> BookStyle.picture("village_request");
            case "neighbor_grief" -> BookStyle.picture("village_grief");
            case "neighbor_quarrel" -> BookStyle.picture("village_quarrel");
            case "neighbor_lonely" -> BookStyle.picture("village_lonely");
            default -> BookStyle.picture("village_homeless");
        };
    }

    static boolean urgent(String kind) {
        return kind.equals("sick_no_healer") || kind.equals("hungry");
    }

    private static Component reason(MayorBook.Needed need) {
        return Component.translatable("hearthvalley.book.need." + need.kind(), need.days());
    }

    /** One who needs the mayor: their name, why and where they are; their words under the mouse. */
    private int row(ColonyPeople people, NeedGroup one, int x, int y, int width) {
        BookCanvas canvas = people.canvas();
        MayorBook.Needed need = one.needs().get(0);
        int top = y;
        int height = canvas.measure(at -> row(people, need, x, at, width));
        if (canvas.over(x - 3, top - 3, width + 6, height + 2)) {
            say(people, need);
        }
        BookStyle.framedNeed(canvas.graphics, one.kind(), x, y);
        y = row(people, need, x, y, width);
        cross(canvas, people.colony(), one, x + width, top);
        return y;
    }

    private static int row(ColonyPeople people, MayorBook.Needed need, int x, int y, int width) {
        int textWidth = width - TEXT;
        int end = people.names(need.who(), x + TEXT, y, textWidth - CROSS - 3) + 1;
        end = why(people, need, x + TEXT, end, textWidth);
        return Math.max(end, y + 17) + 7;
    }

    /** Why, and where they are beside it or under it. */
    private static int why(ColonyPeople people, MayorBook.Needed need, int x, int y, int width) {
        BookCanvas canvas = people.canvas();
        Component reason = reason(need);
        int end = canvas.wrapped(reason, x, y, width, urgent(need.kind()) ? BookStyle.URGENT : BookStyle.INK);
        int beside = canvas.font.width(reason) + 8;
        return beside + people.placesWidth(need.who()) <= width ? Math.max(end, people.places(need.who(), x + beside, y, width - beside))
                : people.places(need.who(), x, end, width);
    }

    /** What they say or who says it of them, and how far they are. */
    private static void say(ColonyPeople people, MayorBook.Needed need) {
        tipDistances(people, need.who(), new ArrayList<>(people.says(need, SAYING)));
    }

    private static void tipDistances(ColonyPeople people, List<Integer> who, List<Component> lines) {
        people.distances(who).forEach(line -> lines.add(line.copy().withStyle(ChatFormatting.GRAY)));
        if (!lines.isEmpty()) {
            people.canvas().tip(lines.toArray(Component[]::new));
        }
    }

    /** How tall each row of the open group is, for as long as nothing it goes by changes: laying out a big colony takes time. */
    private record Rows(MayorBook.Contents contents, int colony, Language words, int width, List<MayorBook.Needed> needs, int[] heights) {
        int height() {
            return java.util.Arrays.stream(heights).sum();
        }
    }

    private Rows rows = new Rows(null, 0, null, 0, List.of(), new int[0]);

    private Rows rows(ColonyPeople people, List<MayorBook.Needed> needs, int width) {
        MayorBook.Contents contents = people.state().contents;
        Language words = Language.getInstance();
        if (rows.contents() != contents || rows.colony() != people.colony() || rows.words() != words || rows.width() != width || !rows.needs().equals(needs)) {
            rows = new Rows(contents, people.colony(), words, width, List.copyOf(needs), needs.stream()
                    .mapToInt(need -> people.canvas().measure(at -> memberRow(people, need, 0, at, width))).toArray());
        }
        return rows;
    }

    /** Several with the same trouble: how many and their names, or once opened each with where they are. */
    private int group(ColonyPeople people, NeedGroup one, int x, int y, int width) {
        BookCanvas canvas = people.canvas();
        boolean open = group.equals(one.kind());
        int textX = x + TEXT;
        int textWidth = width - TEXT;
        int height = open ? 14 + rows(people, one.needs(), textWidth).height() : 21;
        if (open || canvas.over(x - 3, y - 4, width + 6, height + 4)) {
            canvas.graphics.fill(x - 3, y - 4, x + width + 3, y + height, BookStyle.HOVER);
        }
        canvas.onClick(x - 3, y - 4, width + 6, 21, () -> {
            group = open ? "" : one.kind();
            MayorBookScreen.turnPage();
        });
        BookStyle.framedNeed(canvas.graphics, one.kind(), x, y);
        Component head = Component.translatable("hearthvalley.book.need." + one.kind() + ".head", one.needs().size());
        canvas.text(head, textX, y, urgent(one.kind()) ? BookStyle.URGENT : BookStyle.INK);
        BookStyle.opener(canvas.graphics, textX + canvas.font.width(head) + 3, y + (open ? 3 : 1), open ? 'v' : '>');
        cross(canvas, people.colony(), one, x + width, y);
        if (open) {
            return members(people, one.needs(), textX, y + 14, textWidth) + 8;
        }
        String names = String.join(", ", one.needs().stream().map(need -> people.words(need.who())).filter(java.util.Objects::nonNull).map(Component::getString).toList());
        canvas.text(BookStyle.fit(canvas.font, Component.literal(names), textWidth), textX, y + 11, BookStyle.FADED);
        return y + 28;
    }

    private int members(ColonyPeople people, List<MayorBook.Needed> needs, int x, int y, int width) {
        int[] heights = rows(people, needs, width).heights();
        for (int i = 0; i < heights.length; i++) {
            if (people.canvas().visible(y - 2, heights[i] + 2)) {
                memberRow(people, needs.get(i), x, y, width);
                if (people.canvas().over(x, y - 2, width, heights[i])) {
                    say(people, needs.get(i));
                }
            }
            y += heights[i];
        }
        return y;
    }

    private static int memberRow(ColonyPeople people, MayorBook.Needed need, int x, int y, int width) {
        return need.days() > 0 ? why(people, need, x, people.names(need.who(), x, y, width), width) + 4 : member(people, need.who(), x, y, width);
    }

    /** One of a list: where they are goes on the right, or under a long name. */
    private static int member(ColonyPeople people, List<Integer> who, int x, int y, int width) {
        Component words = people.words(who);
        if (words == null) {
            return y;
        }
        int places = people.placesWidth(who);
        if (who.size() == 1 && people.canvas().font.width(words) + places + 10 <= width) {
            people.places(who, x + width - places, y, places);
            return people.names(who, x, y, width) + 3;
        }
        return people.places(who, x, people.names(who, x, y, width), width) + 4;
    }

    /** The cross that hides a row or a whole group for a day. */
    private void cross(BookCanvas canvas, int colony, NeedGroup one, int right, int y) {
        int x = right - CROSS;
        boolean over = canvas.over(x, y - 3, CROSS + 3, 13);
        BookStyle.cross(canvas.graphics, right - 6, y + 1, over ? BookStyle.TITLE : BookStyle.FADED);
        if (over) {
            canvas.tip(Component.translatable("hearthvalley.book.need.hide" + (one.single() ? "" : ".all")), Component.translatable("hearthvalley.book.need.hide.back").withStyle(ChatFormatting.GRAY));
        }
        canvas.onClick(x, y - 3, CROSS + 3, 13, () -> state.hide(colony, one.needs()));
    }

    /** Today's news and yesterday's, a picture before each; the names lead to the colonists' pages. */
    private static int news(ColonyPeople people, MayorBook.Village village, int x, int y, int width) {
        y = news(people, "today", "quiet", village.today(), village.todayMore(), x, y, width) + 3;
        BookStyle.rule(people.canvas().graphics, x, y, width);
        return news(people, "yesterday", "quiet_yesterday", village.yesterday(), village.yesterdayMore(), x, y + 6, width);
    }

    private static int news(ColonyPeople people, String day, String quiet, List<FeedEntry> entries, int more, int x, int y, int width) {
        BookCanvas canvas = people.canvas();
        canvas.text(Component.translatable("hearthvalley.book.village." + day).withStyle(ChatFormatting.BOLD), x, y, BookStyle.INK);
        y += TITLE - 1;
        if (entries.isEmpty()) {
            return canvas.wrapped(Component.translatable("hearthvalley.book.village." + quiet).withStyle(ChatFormatting.ITALIC), x, y, width, BookStyle.FADED) + 4;
        }
        for (FeedEntry entry : entries) {
            BookStyle.mark(canvas.graphics, newsPicture(entry.kind()), x, y - 1);
            y = canvas.people(people.news(entry), x + 13, y, width - 13, BookStyle.INK, people.open()) + 4;
        }
        return more > 0 ? canvas.wrapped(Component.translatable("hearthvalley.book.village.more", more), x + 13, y, width - 13, BookStyle.FADED) + 4 : y;
    }

    /** The picture of a piece of news. */
    static ResourceLocation newsPicture(String kind) {
        return switch (Feed.one(kind)) {
            case "birth", "newcomer" -> BookStyle.picture("village_" + Feed.one(kind));
            case "building_built", "building_upgraded" -> BookStyle.picture("village_built");
            case "raid", "raid_over" -> BookStyle.picture("village_raid");
            case "bond.odds" -> BookStyle.picture("village_quarrel");
            case "bond.friends" -> BookStyle.picture("friendship_heart_full");
            case "comfort", "death" -> BookStyle.picture("village_grief");
            case "grown_up", "care", "lonely" -> BookStyle.picture("village_" + kind);
            case "birthday" -> BookStyle.BIRTHDAY;
            default -> kind.startsWith("milestone") ? BookStyle.picture("friendship_heart_full")
                    : kind.startsWith("holiday.") ? BookStyle.holiday(kind.split("\\.")[1]) : CalendarTab.HOLIDAY;
        };
    }

    private static List<Number> numbers(MayorBook.Village village) {
        List<Number> numbers = new ArrayList<>();
        numbers.add(number("grown_ups", village.grownUps(), false));
        numbers.add(number("friend_pairs", village.friendPairs(), true));
        numbers.add(number("quarrel_count", village.quarrelCount(), true));
        numbers.add(number("lonely_count", village.lonelyCount(), true));
        if (village.happiness() >= 0) {
            numbers.add(new Number(counted("happiness", String.format(Locale.ROOT, "%.1f / 10", village.happiness())), ""));
        }
        return numbers;
    }

    private static Number number(String what, int count, boolean list) {
        return new Number(counted(what, Integer.toString(count)), list && count > 0 ? what : "");
    }

    private static Component counted(String what, String count) {
        return Component.translatable("hearthvalley.book.village." + what, Component.literal(count).withColor(BookStyle.INK));
    }

    /** The numbers under a rule, on one line or on two; one with a list opens it. */
    private int numbers(BookCanvas canvas, MayorBook.Village village, int x, int y, int width) {
        BookStyle.rule(canvas.graphics, x, y, width);
        y += 6;
        List<Number> all = numbers(village);
        boolean one = all.stream().mapToInt(number -> width(canvas, number) + 8).sum() - 8 <= width;
        for (List<Number> row : one ? List.of(all) : List.of(all.subList(0, 2), all.subList(2, all.size()))) {
            int free = width - row.stream().mapToInt(number -> width(canvas, number)).sum();
            int gap = Math.min(70, free / Math.max(1, row.size() - 1));
            int at = x;
            for (Number each : row) {
                number(canvas, each, at, y);
                at += width(canvas, each) + gap;
            }
            y += 11;
        }
        return y;
    }

    private static int width(BookCanvas canvas, Number number) {
        return canvas.font.width(number.words()) + (number.list().isEmpty() ? 0 : 8);
    }

    private void number(BookCanvas canvas, Number one, int x, int y) {
        int words = canvas.font.width(one.words());
        boolean leads = !one.list().isEmpty();
        boolean open = leads && one.list().equals(number);
        if (leads) {
            canvas.ground(x - 3, y - 3, words + 14, 13, open);
            BookStyle.opener(canvas.graphics, x + words + 2, y + 3, open ? '^' : 'v');
            canvas.onClick(x - 3, y - 3, words + 14, 13, () -> openNumber(open ? "" : one.list()));
        }
        canvas.text(one.words(), x, y, BookStyle.FADED);
    }

    private void openNumber(String what) {
        number = what;
        list.toTop();
        MayorBookScreen.turnPage();
    }

    /** Who is behind a number, in place of who needs the mayor. */
    private int numberList(ColonyPeople people, MayorBook.Village village, int x, int y, int width) {
        BookCanvas canvas = people.canvas();
        List<List<Integer>> all = switch (number) {
            case "friend_pairs" -> village.friends();
            case "quarrel_count" -> village.quarrels();
            default -> village.lonely().stream().map(List::of).toList();
        };
        int count = switch (number) {
            case "friend_pairs" -> village.friendPairs();
            case "quarrel_count" -> village.quarrelCount();
            default -> village.lonelyCount();
        };
        y = canvas.link(Component.translatable("hearthvalley.book.album.back"), x, y, width, BookStyle.FADED, () -> openNumber("")) + 4;
        canvas.text(Component.translatable("hearthvalley.book.village." + number, count).withStyle(ChatFormatting.BOLD), x, y, BookStyle.INK);
        y += TITLE;
        for (List<Integer> who : all) {
            int top = y;
            y = member(people, who, x, y, width);
            if (canvas.over(x, top - 2, width, y - top)) {
                tipDistances(people, who, new ArrayList<>());
            }
        }
        return count > all.size() ? canvas.wrapped(Component.translatable("hearthvalley.book.village.more", count - all.size()), x, y, width, BookStyle.FADED) + 1 : y;
    }
}
