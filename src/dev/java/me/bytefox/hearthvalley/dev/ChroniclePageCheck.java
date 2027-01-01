package me.bytefox.hearthvalley.dev;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import me.bytefox.hearthvalley.book.ChroniclePages.Ask;
import me.bytefox.hearthvalley.book.ChroniclePages.Departed;
import me.bytefox.hearthvalley.book.ChroniclePages.Former;
import me.bytefox.hearthvalley.book.ChroniclePages.Line;
import me.bytefox.hearthvalley.book.ChroniclePages.Name;
import me.bytefox.hearthvalley.book.ChroniclePages.Page;
import me.bytefox.hearthvalley.book.ChroniclePages.Past;
import me.bytefox.hearthvalley.book.ChroniclePages.Season;
import me.bytefox.hearthvalley.book.ChroniclePages.State;
import me.bytefox.hearthvalley.book.ChroniclePages.Year;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.chronicle.Kind;
import me.bytefox.hearthvalley.chronicle.VillageChronicle;
import me.bytefox.hearthvalley.chronicle.VillageChronicle.Numbers;
import me.bytefox.hearthvalley.client.MayorBookScreen;
import me.bytefox.hearthvalley.network.ChronicleAnswer;
import me.bytefox.hearthvalley.network.ChronicleRequest;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import org.lwjgl.glfw.GLFW;

/**
 * The chronicle in the mayor's book. {@code real}: the server's pages of the world's own colony, a click on a name, the star
 * of a season's end until it is read; {@code handed}: what a chronicler wrote of themselves once another writes;
 * {@code narrowed}: the dead one picked on a wide sheet opens on a narrow one too. The others are pages made up on the client, of villages 1, 2 and 12 years old, with the
 * longest lines and names there are, on three screens. Screenshots {@code live-chronicle-page-*.png}.
 */
final class ChroniclePageCheck {
    private static final int STEP = 4;
    private static final int PATIENCE = 60;
    private static final String[] NAMES = {"Bartholomew X. Featherstonehaugh", "Ann Miller", "Maximiliana Q. Oppenheimer", "Olaf Berg", "Wilhelmina W. Wolfeschlegel"};
    private static final String[] JOBS = {"com.minecolonies.job.farmer", "", "com.minecolonies.job.netherworker", "com.minecolonies.job.builder"};

    private final Minecraft minecraft = Minecraft.getInstance();
    private final Scenes steps = new Scenes(STEP, PATIENCE, () -> { });
    private final IntSupplier colonist;
    private JsonObject lang;
    /** The other one in {@code handed}, by number. */
    private int second;

    /** @param colonist the one kept in front of the player, by number */
    ChroniclePageCheck(IntSupplier colonist) {
        this.colonist = colonist;
        steps.scene("real", this::real);
        steps.scene("handed", this::handed);
        steps.scene("narrowed", this::narrowed);
        steps.scene("small", () -> pictures(640, 480, 2));
        steps.scene("usual", () -> pictures(960, 540, 2));
        steps.scene("large", () -> pictures(1280, 800, 1));
    }

    boolean tick() {
        return steps.tick();
    }

    private interface Action {
        void run() throws ReflectiveOperationException;
    }

    private void then(Action action) {
        steps.add(() -> {
            action.run();
            return true;
        });
    }

    private void command(String words) {
        then(() -> minecraft.player.connection.sendCommand("hvdebug " + words.replace("ID", Integer.toString(colonist.getAsInt()))));
    }

    private void calendar(String day) {
        then(() -> minecraft.player.connection.sendCommand("hearthvalley calendar set " + day));
    }

    private void check(String what, Scenes.Step good) {
        then(() -> {
            boolean right = good.run();
            LiveRunsClient.report("{}: {}", right ? "ok" : "WRONG", what);
            if (!right) {
                steps.fail(what);
            }
        });
    }

    private void openBook() {
        then(() -> minecraft.setScreen(null));
        steps.add(() -> colonist.getAsInt() >= 0);
        then(() -> minecraft.gameMode.useItem(minecraft.player, InteractionHand.MAIN_HAND));
        steps.add(() -> minecraft.screen instanceof MayorBookScreen);
        steps.add(() -> true);
    }

    private void openChronicle() {
        openBook();
        then(() -> BookDriver.tab(minecraft, BookDriver.CHRONICLE));
        // The year comes from the server.
        steps.add(() -> (int) BookDriver.of(minecraft, "season") >= 0);
        steps.add(() -> true);
    }

    /** A click on the first thing to click in this part of the body. */
    private void click(int left, int right, int from) {
        then(() -> {
            int[] at = BookDriver.clickable(minecraft, left, right, from);
            if (at == null) {
                steps.fail("nothing to click from " + left + " to " + right + " under " + from);
            } else {
                BookDriver.body(minecraft, at[0], at[1]);
            }
        });
        steps.add(() -> true);
    }

    private int trail() throws ReflectiveOperationException {
        return ((java.util.Collection<?>) BookDriver.of(minecraft, "trail")).size();
    }

    /** Whose past is open, by number. */
    private int visited() throws ReflectiveOperationException {
        Object visit = ((java.util.Deque<?>) BookDriver.of(minecraft, "trail")).peek();
        var number = visit.getClass().getDeclaredMethod("number");
        number.setAccessible(true);
        return (int) number.invoke(visit);
    }

    private static final int UNDER_YEAR = 32;
    private static final int PAGE = 168;

    private void real() {
        calendar("spring 1");
        openChronicle();
        steps.shot("first-day");
        click(40, 160, 0);
        steps.shot("nobody-died");
        command("chronicle add died ID");
        command("chronicle add tournament ID");
        openChronicle();
        steps.shot("today");
        click(PAGE, 1000, UNDER_YEAR);
        check("a name in an entry opens that one's past", () -> trail() == 1);
        steps.shot("past");
        then(() -> minecraft.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
        check("Esc goes back to the season, not out of the book", () -> minecraft.screen instanceof MayorBookScreen && trail() == 0);
        calendar("summer 1");
        openBook();
        check("the season's end is new", () -> BookDriver.contents(minecraft).chronicle().unread() >= 0);
        steps.shot("star-on-the-tab");
        openChronicle();
        check("it opens on the season going on", () -> (int) BookDriver.of(minecraft, "season") == 1);
        steps.shot("star-by-the-season");
        click(0, 150, UNDER_YEAR);
        check("the season before is open", () -> (int) BookDriver.of(minecraft, "season") == 0);
        steps.shot("season-over");
        openBook();
        check("what was read has no star", () -> BookDriver.contents(minecraft).chronicle().unread() < 0);
    }

    /** Somebody else who could write, near enough to be seen; -1 for nobody. */
    private int other() {
        return StreamSupport.stream(minecraft.level.entitiesForRendering().spliterator(), false).filter(AbstractEntityCitizen.class::isInstance)
                .map(AbstractEntityCitizen.class::cast).filter(body -> body.isAlive() && !body.isBaby()).mapToInt(AbstractEntityCitizen::getCivilianID)
                .filter(id -> id > 0 && id != colonist.getAsInt()).min().orElse(-1);
    }

    private void both(String words) {
        then(() -> minecraft.player.connection.sendCommand("hvdebug chronicle "
                + words.replace("ID", Integer.toString(colonist.getAsInt())).replace("OTHER", Integer.toString(second))));
    }

    private void handed() {
        calendar("spring 1");
        steps.add(() -> colonist.getAsInt() >= 0 && (second = other()) > 0);
        both("chronicler ID");
        both("add fair ID");
        both("add tournament ID");
        both("add helped ID OTHER");
        both("add reconciled OTHER ID");
        calendar("spring 2");
        both("chronicler OTHER");
        openChronicle();
        for (int[] screen : new int[][] {{960, 540}, {640, 480}}) {
            then(() -> BookDriver.screen(minecraft, screen[0], screen[1], 2));
            then(() -> BookDriver.scroll(minecraft, "page"));
            steps.shot(screen[0] == 960 ? "wide" : "narrow");
            then(() -> minecraft.screen.mouseScrolled(BookDriver.sheet(minecraft, "bodyX") + BookDriver.sheet(minecraft, "bodyWidth") - 20, minecraft.screen.height * 0.6, 0, -20));
            steps.shot(screen[0] == 960 ? "wide-end" : "narrow-end");
        }
    }

    private void narrowed() {
        openChronicle();
        then(() -> BookDriver.screen(minecraft, 960, 540, 2));
        village(2, "fqna", null, 3, -1);
        then(() -> BookDriver.call(minecraft, "turnTo", boolean.class, true));
        steps.add(() -> true);
        click(0, 200, 20);
        check("one of the dead is picked on a wide sheet", () -> (int) BookDriver.of(minecraft, "picked") == 1 && trail() == 0);
        then(() -> BookDriver.screen(minecraft, 640, 480, 2));
        steps.add(() -> true);
        steps.shot("list");
        for (int row = 0; row < 3; row++) {
            int number = row + 1;
            click(0, 1000, 30 + row * 26);
            check("number " + number + " opens on a narrow one", () -> trail() == 1 && visited() == number);
            then(() -> minecraft.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
            steps.add(() -> true);
        }
    }

    // Made up

    private String longest(String occasion) {
        if (lang == null) {
            try (var file = new InputStreamReader(ChroniclePageCheck.class.getResourceAsStream("/assets/hearthvalley/lang/ru_ru.json"), StandardCharsets.UTF_8)) {
                lang = JsonParser.parseReader(file).getAsJsonObject();
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
        return lang.keySet().stream().filter(key -> key.startsWith("hearthvalley.line.chronicle." + occasion + ".") && !key.endsWith(".f"))
                .max(Comparator.comparingInt((String key) -> lang.get(key).getAsString().length()).thenComparing(key -> key)).orElseThrow();
    }

    private static Component name(int number) {
        return Component.literal(NAMES[number % NAMES.length]).withStyle(style -> style.withInsertion(Integer.toString(number)));
    }

    private Line line(int day, int season, int year, Kind kind, boolean words, Object... args) {
        return new Line(new MayorBook.Date(season, day, year), kind, false, Component.translatable("hearthvalley.chronicle.fact." + kind.id(), args),
                words ? List.of(Component.translatable(longest(kind.id()), args)) : List.of());
    }

    /** A year by what its seasons are: over and full, over and quiet, going on, going on with nothing yet, still ahead. */
    private Year year(int year, int first, int last, String seasons, MayorBook.Date begins) {
        List<Season> all = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            List<Line> full = List.of(line(1, i, year, Kind.DIED, true, name(5)), line(2, i, year, Kind.DIED_RAID, true, VillageChronicle.together(List.of(name(1), name(2), name(3), name(4)))),
                    line(3, i, year, Kind.HELPED, false, name(2), name(4)), line(4, i, year, Kind.HANDED, true, name(2), name(4)), line(7, i, year, Kind.FAIR, true, name(4)));
            Numbers many = new Numbers(12, 3, 2, 11, 1);
            Numbers none = new Numbers(0, 0, 0, 0, 0);
            all.add(switch (seasons.charAt(i)) {
                case 'f' -> new Season(State.OVER, many, 148, full, 4, List.of(Component.translatable(longest("season.hard")), Component.translatable(longest("year_ago.died"), name(5))));
                // Known from before there was a chronicle: facts alone, one of them about somebody with nothing but a name.
                case 'r' -> new Season(State.OVER, new Numbers(1, 0, 0, 1, 0), -1, List.of(line(1, i, year, Kind.RETURNED, false, name(2)),
                        line(4, i, year, Kind.DIED, false, name(5)), line(6, i, year, Kind.FAIR, false, Component.literal(NAMES[0]))), 0, List.of());
                case 'q' -> new Season(State.OVER, none, 150, List.of(), 0, List.of(Component.translatable(longest("season.quiet"))));
                // Whatever the book may say of a village in its own words.
                case 'w' -> new Season(State.OVER, many, 148, List.of(line(1, i, year, Kind.OLD_VILLAGE, false), line(1, i, year, Kind.FOUNDED, false),
                        line(2, i, year, Kind.PEOPLE, false, 100), line(3, i, year, Kind.BORN_FIRST, false, name(4)), line(4, i, year, Kind.DIED, false, name(5)),
                        line(5, i, year, Kind.DIED_RAID, false, VillageChronicle.together(List.of(name(2), name(4)))), line(6, i, year, Kind.RETURNED, false, name(5)),
                        line(7, i, year, Kind.CANDLE, false, name(5)), line(8, i, year, Kind.FAIR, false, name(4)), line(9, i, year, Kind.TOURNAMENT, false, name(5)),
                        line(10, i, year, Kind.HELPED, false, name(4), name(5)), line(11, i, year, Kind.RECONCILED, false, name(4), name(5)),
                        line(12, i, year, Kind.HANDED, false, name(4), name(5))), 0, List.of());
                // The day somebody began to write, in a village older than that.
                case 'o' -> new Season(State.NOW, none, 149, List.of(line(2, i, year, Kind.OLD_VILLAGE, true)), 0, List.of());
                case 'n' -> new Season(State.NOW, new Numbers(1, 0, 0, 1, 0), 149, full.subList(0, 1), 0, List.of());
                case 'e' -> new Season(State.NOW, none, 4, List.of(), 0, List.of());
                case 'b' -> new Season(State.BEFORE, none, -1, List.of(), 0, List.of());
                default -> new Season(State.AHEAD, none, -1, List.of(), 0, List.of());
            });
        }
        return new Year(year, first, last, new MayorBook.Date(2, 3, last), begins, new Name(4, NAMES[4]), all);
    }

    private static Optional<Kind> kind(String id) {
        return Stream.of(Kind.values()).filter(kind -> kind.id().equals(id)).findFirst();
    }

    /** Whose past has a line of every kind. */
    private static final int EVERYTHING = 9;

    private Past past(int number, boolean dead) {
        List<Line> lines = new ArrayList<>();
        String past = "hearthvalley.chronicle.past.";
        if (number == EVERYTHING) {
            int day = 1;
            for (String what : List.of("founded", "born", "arrived", "grew_up", "died", "died_raid", "returned", "candle", "fair", "tournament", "best_friend", "defended", "hard_request")) {
                Kind kind = kind(what).orElseThrow();
                lines.add(new Line(new MayorBook.Date(0, day++, 1), kind, kind.personal(), Component.translatable(past + what), List.of()));
            }
            lines.add(new Line(new MayorBook.Date(0, day++, 1), Kind.PEOPLE, false, Component.translatable(past + "people", 100), List.of()));
            for (String what : List.of("child", "helped", "settled", "quarrel", "reconciled", "handed", "took_over")) {
                Kind kind = kind(what).orElse(what.equals("child") ? Kind.BORN : what.equals("settled") ? Kind.HELPED : Kind.HANDED);
                lines.add(new Line(new MayorBook.Date(0, day++, 1), kind, false, Component.translatable(past + what, name(5)), List.of()));
            }
        }
        for (int year = 1; number != EVERYTHING && year <= 3; year++) {
            lines.add(new Line(new MayorBook.Date(0, 1, year), Kind.ARRIVED, false, Component.translatable(past + "arrived"), List.of()));
            lines.add(new Line(new MayorBook.Date(1, 7, year), Kind.QUARREL, false, Component.translatable(past + "quarrel", name(number + 1)), List.of()));
            lines.add(new Line(new MayorBook.Date(2, 3, year), Kind.HARD_REQUEST, true, Component.translatable(past + "hard_request"), List.of()));
            lines.add(new Line(new MayorBook.Date(3, 28, year), Kind.HANDED, false, Component.translatable(past + "took_over", name(number + 2)),
                    List.of(Component.translatable(longest("handed"), name(number + 2), name(number)))));
        }
        return new Past(number, NAMES[number % NAMES.length], dead, dead ? JOBS[2] : "", dead && number != 3 ? new MayorBook.Date(2, 28, 1) : null, dead && number != 3 ? new MayorBook.Date(3, 28, 3) : null, lines);
    }

    /** Twelve years, or fewer; {@code now} are the seasons of the last. */
    private Page answer(ChronicleRequest asked, int years, String now, MayorBook.Date begins, int dead) {
        return switch (asked.what()) {
            case YEAR -> asked.number() == 0 || asked.number() == years ? year(years, 1, years, now, begins) : year(asked.number(), 1, years, "fqfq", null);
            case FORMER -> new Former(IntStream.range(0, dead).mapToObj(i -> new Departed(i + 1, NAMES[(i + 1) % NAMES.length], JOBS[i % JOBS.length],
                    i == 2 ? null : new MayorBook.Date(3, 2, Math.max(1, years - i / 4)))).toList());
            case PAST -> past(asked.number(), asked.number() % 2 == 1);
            case SEEN -> null;
        };
    }

    private void village(int years, String now, MayorBook.Date begins, int dead, int unread) {
        shelf(unread, asked -> answer(asked, years, now, begins, dead));
    }

    /** The open book is given pages of a village that isn't there. */
    private void shelf(int unread, java.util.function.Function<ChronicleRequest, Page> server) {
        then(() -> {
            BookDriver.noMouse(minecraft);
            Object tab = BookDriver.tab(minecraft);
            Class<?> type = Class.forName("me.bytefox.hearthvalley.client.ChronicleShelf");
            var make = type.getDeclaredConstructor(MayorBook.Chronicle.class, Consumer.class);
            make.setAccessible(true);
            var arrived = type.getDeclaredMethod("arrived", ChronicleAnswer.class);
            arrived.setAccessible(true);
            Object[] made = new Object[1];
            made[0] = make.newInstance(new MayorBook.Chronicle(1, unread), (Consumer<ChronicleRequest>) asked -> {
                try {
                    if (asked.what() != Ask.SEEN) {
                        arrived.invoke(made[0], new ChronicleAnswer(asked, server.apply(asked)));
                    }
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
            });
            BookDriver.set(tab, "shelf", made[0]);
            BookDriver.tab(minecraft, BookDriver.CHRONICLE);
        });
        steps.add(() -> true);
    }

    private void pictures(int width, int height, int scale) {
        openChronicle();
        then(() -> BookDriver.screen(minecraft, width, height, scale));
        village(1, "eaaa", null, 0, -1);
        steps.shot("year-1-first-day");
        then(() -> BookDriver.call(minecraft, "turnTo", boolean.class, true));
        steps.shot("nobody-died");
        village(2, "fqna", null, 3, 5);
        steps.shot("year-2");
        then(() -> BookDriver.call(minecraft, "pick", int.class, 1));
        steps.shot("year-2-quiet");
        village(12, "fqna", null, 40, 43);
        steps.shot("year-12-star-before");
        then(() -> BookDriver.call(minecraft, "pick", int.class, 0));
        steps.shot("year-12-full");
        scrolls("year-12-full");
        then(() -> BookDriver.set(BookDriver.tab(minecraft), "years", true));
        steps.shot("years");
        then(() -> BookDriver.call(minecraft, "turnTo", int.class, 7));
        steps.shot("year-7");
        then(() -> BookDriver.call(minecraft, "visit", int.class, 5));
        steps.shot("past-dead");
        scrolls("past-dead");
        then(() -> BookDriver.call(minecraft, "visit", int.class, 6));
        check("one past over another", () -> trail() == 2);
        steps.shot("past-living");
        then(() -> BookDriver.call(minecraft, "turnTo", boolean.class, true));
        steps.shot("former");
        village(1, "bbna", new MayorBook.Date(2, 2, 1), 0, -1);
        steps.shot("begun-late");
        village(1, "wnaa", null, 0, -1);
        then(() -> BookDriver.call(minecraft, "pick", int.class, 0));
        steps.shot("every-fact");
        scrolls("every-fact");
        then(() -> BookDriver.call(minecraft, "visit", int.class, EVERYTHING));
        steps.shot("every-past");
        scrolls("every-past");
        village(1, "bboa", new MayorBook.Date(2, 2, 1), 0, -1);
        steps.shot("old-introduction");
        // Older than its chronicle: a year with facts alone, and one nobody knows anything of.
        shelf(-1, asked -> asked.what() == Ask.YEAR && asked.number() == 1 ? year(1, 1, 3, "rbrb", null)
                : asked.what() == Ask.YEAR && asked.number() == 2 ? year(2, 1, 3, "bbbb", null) : answer(asked, 3, "bbna", new MayorBook.Date(2, 2, 3), 4));
        then(() -> BookDriver.call(minecraft, "turnTo", int.class, 1));
        steps.shot("old-facts-alone");
        then(() -> BookDriver.call(minecraft, "turnTo", int.class, 2));
        steps.shot("old-unknown");
        then(() -> BookDriver.call(minecraft, "visit", int.class, 3));
        steps.shot("past-no-date");
        then(() -> BookDriver.call(minecraft, "turnTo", boolean.class, true));
        steps.shot("former-no-date");
        shelf(-1, asked -> asked.what() == Ask.YEAR ? new Year(1, 1, 1, null, null, null, List.of()) : null);
        steps.shot("no-calendar");
        shelf(-1, asked -> null);
        steps.shot("unavailable");
        then(() -> {
            var help = MayorBookScreen.class.getDeclaredMethod("help");
            help.setAccessible(true);
            help.invoke(minecraft.screen);
            // The first time it opens on the basics, after that on the tab it is asked over.
            help.invoke(minecraft.screen);
            help.invoke(minecraft.screen);
        });
        steps.shot("help");
    }

    private void scrolls(String name) {
        for (int turn = 1; turn <= (name.startsWith("every") ? 5 : 2); turn++) {
            then(() -> minecraft.screen.mouseScrolled(BookDriver.sheet(minecraft, "bodyX") + BookDriver.sheet(minecraft, "bodyWidth") - 20, minecraft.screen.height * 0.6, 0, -5));
            steps.shot(name + "-scrolled-" + turn);
        }
    }
}
