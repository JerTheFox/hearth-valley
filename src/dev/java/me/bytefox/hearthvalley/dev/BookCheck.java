package me.bytefox.hearthvalley.dev;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.client.MayorBookScreen;
import me.bytefox.hearthvalley.network.MayorBookContents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;

/**
 * The mayor's book, client side: in hand it opens with a right click on the village tab. How it behaves: the search
 * field, Esc, the wheel, a colonist's page and back. Then every tab with a colony of a hundred ({@link BigBook}), in
 * English and Russian, on three screens: large, a common one at a large scale, and the smallest. What a frame of the
 * pages that depend on the colony's size costs is reported too, to compare two builds.
 * Screenshots {@code live-book-<language>-<width>-*.png}.
 */
final class BookCheck {
    private static final int STEP = 8;
    /** Width, height and interface scale; the interface sees 1280×800, 480×270 and 320×240. */
    private static final int[][] SCREENS = {{1280, 800, 1}, {1920, 1080, 4}, {640, 480, 2}};

    private interface Step {
        void run() throws Exception;
    }

    private final Minecraft minecraft = Minecraft.getInstance();
    private final Deque<Step> steps = new ArrayDeque<>();
    private final List<String> failures = new ArrayList<>();
    private int ticks;
    private MayorBook.Contents real;

    BookCheck() {
        steps.add(() -> {
            minecraft.options.pauseOnLostFocus = false;
            for (int id = 1; id <= 12; id++) {
                command("learn " + id + " all");
            }
            command("bond 1 2 -45");
            command("bond 3 4 45");
            command("calendar set autumn 14");
            language("en_us");
        });
        steps.add(() -> BookDriver.screen(minecraft, 960, 540, 2));
        steps.add(() -> minecraft.gameMode.useItem(minecraft.player, InteractionHand.MAIN_HAND));
        steps.add(() -> { });
        steps.add(() -> {
            // The server's warning about chat covers the corner.
            minecraft.getToasts().clear();
            check(minecraft.screen instanceof MayorBookScreen, "the book opens with a right click");
            real = BookDriver.contents(minecraft);
            LiveRunsClient.shot(minecraft, "live-book-real-village");
            BookDriver.tab(minecraft, BookDriver.PEOPLE);
        });
        steps.add(() -> {
            LiveRunsClient.report("{} colonists in the world's own colony", real.friends().size());
            LiveRunsClient.shot(minecraft, "live-book-real-people");
        });
        hiding();
        steps.add(() -> openBig(BigBook.Scene.FULL));
        frames();
        village();
        behaviour();
        for (String language : new String[] {"en_us", "ru_ru"}) {
            steps.add(() -> language(language));
            for (int[] screen : SCREENS) {
                pictures(language.substring(0, 2) + "-" + screen[0] / screen[2], screen);
            }
        }
    }

    /** The time of a frame with the village's groups closed, with the longest open, and with the calendar. */
    private void frames() {
        steps.add(() -> {
            BookDriver.tab(minecraft, BookDriver.VILLAGE);
            openGroup("");
            frame("the village page");
            openGroup("hungry");
            frame("the village page with a group open");
            openGroup("");
            BookDriver.tab(minecraft, BookDriver.CALENDAR);
            frame("the calendar");
            BookDriver.tab(minecraft, BookDriver.VILLAGE);
        });
    }

    private void frame(String what) {
        double[] micros = new double[600];
        for (int i = 0; i < 2 * micros.length; i++) {
            var graphics = new net.minecraft.client.gui.GuiGraphics(minecraft, minecraft.renderBuffers().bufferSource());
            long start = System.nanoTime();
            minecraft.screen.render(graphics, 0, 0, 0);
            graphics.flush();
            // The first half warms the code up.
            micros[i % micros.length] = (System.nanoTime() - start) / 1e3;
        }
        java.util.Arrays.sort(micros);
        LiveRunsClient.report("a frame of {}: {} us ({} to {})", what, Math.round(micros[300]), Math.round(micros[150]), Math.round(micros[450]));
    }

    private void command(String command) {
        minecraft.player.connection.sendCommand("hvdebug " + command);
    }

    private void language(String code) {
        minecraft.options.languageCode = code;
        minecraft.getLanguageManager().setSelected(code);
        minecraft.reloadResourcePacks();
    }

    private void openBig(BigBook.Scene scene) throws Exception {
        MayorBookScreen.apply(new MayorBookContents(BigBook.of(real, scene)));
    }

    private void check(boolean good, String what) {
        LiveRunsClient.report("{}: {}", good ? "ok" : "WRONG", what);
        if (!good) {
            failures.add(what);
        }
    }

    private int width() throws ReflectiveOperationException {
        return BookDriver.sheet(minecraft, "bodyWidth");
    }

    private boolean split() throws ReflectiveOperationException {
        return width() >= 349;
    }

    /** A click in the middle of the search field, and letters typed as the keyboard would send them. */
    private void type(String words) throws ReflectiveOperationException {
        BookDriver.search(minecraft);
        letters(words);
    }

    private void letters(String words) {
        for (char letter : words.toCharArray()) {
            // The inventory key among them: "e".
            minecraft.screen.keyPressed(InputConstants.KEY_E, 0, 0);
            minecraft.screen.charTyped(letter, 0);
        }
    }

    private void escape() {
        minecraft.screen.keyPressed(InputConstants.KEY_ESCAPE, 0, 0);
    }

    /** The least width of the village page's two columns. */
    private boolean columns() throws ReflectiveOperationException {
        return width() >= 300;
    }

    /** How wide the cards of the village page are. */
    private int cards() throws ReflectiveOperationException {
        return !columns() ? width() : width() - 18 - (width() >= 560 ? (width() - 18) / 3 : 136);
    }

    /** The first card's top, by the first name that leads to a page. */
    private int cardY() throws ReflectiveOperationException {
        return BookDriver.clickable(minecraft, 23, cards() - 12, 30)[1] - 4;
    }

    private void openGroup(String kind) throws ReflectiveOperationException {
        BookDriver.noMouse(minecraft);
        BookDriver.set(BookDriver.tab(minecraft), "group", kind);
    }

    /** The middle of "Hidden: 2", the only link at the very edge; null when it is out of sight. */
    private int[] hiddenLink() throws ReflectiveOperationException {
        return BookDriver.edgeLink(minecraft, 30);
    }

    private static List<String> needed(MayorBook.Contents contents) {
        return contents.villages().get(0).needed().stream().filter(need -> !need.hidden()).map(MayorBook.Needed::id).toList();
    }

    /**
     * On the server's own colony: a colonist hidden with the cross isn't in the book when it is opened again, until they are
     * asked back.
     */
    private void hiding() {
        List<String> before = new ArrayList<>();
        steps.add(() -> BookDriver.tab(minecraft, BookDriver.VILLAGE));
        steps.add(() -> {
            before.addAll(needed(real));
            LiveRunsClient.report("needs in the world's own colony: {}", before);
            check(!before.isEmpty(), "someone in the world's colony needs the mayor");
            int[] cross = BookDriver.clickable(minecraft, cards() - 11, cards() + 4, 30);
            BookDriver.body(minecraft, cross[0], cross[1]);
        });
        picture("real-hidden");
        steps.add(() -> minecraft.setScreen(null));
        steps.add(() -> minecraft.gameMode.useItem(minecraft.player, InteractionHand.MAIN_HAND));
        steps.add(() -> { });
        steps.add(() -> {
            List<String> after = needed(BookDriver.contents(minecraft));
            LiveRunsClient.report("needs after hiding: {}", after);
            check(after.size() < before.size() && before.containsAll(after), "what was hidden isn't in the book opened again");
        });
        picture("real-hidden-reopened");
        steps.add(() -> {
            int[] back = hiddenLink();
            BookDriver.body(minecraft, back[0], back[1]);
        });
        picture("real-back");
        steps.add(() -> minecraft.setScreen(null));
        steps.add(() -> minecraft.gameMode.useItem(minecraft.player, InteractionHand.MAIN_HAND));
        steps.add(() -> { });
        steps.add(() -> {
            List<String> again = needed(BookDriver.contents(minecraft));
            LiveRunsClient.report("needs after they are asked back: {}", again);
            check(java.util.Set.copyOf(again).equals(java.util.Set.copyOf(before)), "a click on Hidden brings them back, the server knows it too");
        });
    }

    /** The village page answers the mouse: a group opens and closes, a number opens its list, a name leads to a page and back. */
    private void village() {
        steps.add(() -> {
            BookDriver.noMouse(minecraft);
            BookDriver.scroll(minecraft, "cards");
        });
        steps.add(() -> {
            int[] name = BookDriver.clickable(minecraft, 23, cards() - 12, 30);
            BookDriver.body(minecraft, name[0], name[1]);
            check(BookDriver.tab(minecraft).getClass().getSimpleName().equals("PeopleTab"), "a name on a card leads to the page");
        });
        steps.add(() -> {
            BookDriver.body(minecraft, split() ? 219 + 5 : 5, 3);
            check(BookDriver.tab(minecraft).getClass().getSimpleName().equals("VillageTab"), "Back returns to the village");
        });
        steps.add(() -> {
            // The last row of the numbers: with short words there is only one, and the news end right over it.
            int[] number = BookDriver.clickable(minecraft, 0, width(), BookDriver.sheet(minecraft, "bodyHeight") - 12);
            BookDriver.body(minecraft, number[0], number[1]);
            check(!BookDriver.of(minecraft, "number").equals(""), "a number opens its list");
        });
        steps.add(() -> {
            BookDriver.body(minecraft, 5, BookDriver.clickable(minecraft, 0, cards(), 30)[1]);
            check(BookDriver.of(minecraft, "number").equals(""), "Back closes the list");
        });
    }

    private String person() throws ReflectiveOperationException {
        Object picked = BookDriver.of(minecraft, "picked");
        var key = picked.getClass().getDeclaredMethod("key");
        key.setAccessible(true);
        return (String) key.invoke(picked);
    }

    private void behaviour() {
        steps.add(() -> BookDriver.tab(minecraft, BookDriver.PEOPLE));
        steps.add(() -> {
            type("er");
            check(minecraft.screen instanceof MayorBookScreen && BookDriver.words(minecraft).equals("er"), "the inventory key writes its letter in the search field");
            escape();
            check(minecraft.screen instanceof MayorBookScreen && BookDriver.words(minecraft).isEmpty(), "Esc clears the search first");
            type("er");
            BookDriver.tab(minecraft, BookDriver.CALENDAR);
        });
        steps.add(() -> BookDriver.tab(minecraft, BookDriver.PEOPLE));
        steps.add(() -> {
            check(BookDriver.words(minecraft).isEmpty(), "another tab clears the search");
            minecraft.screen.mouseScrolled(BookDriver.sheet(minecraft, "bodyX") + 20, BookDriver.sheet(minecraft, "bodyY") + 60, 0, -3);
            check(BookDriver.scrolled(minecraft, "wideList") > 0, "the wheel scrolls the list");
        });
        steps.add(() -> BookDriver.body(minecraft, 20, 60));
        steps.add(() -> {
            check(BookDriver.of(minecraft, "picked") != null, "a click opens a colonist's page");
            // On this sheet the page is beside the list: the tab brings back the whole list.
            BookDriver.tab(minecraft, BookDriver.PEOPLE);
            check(BookDriver.of(minecraft, "picked") == null, "the tab closes it");
            check(BookDriver.scrolled(minecraft, "wideList") > 0, "the list stays where it was scrolled");
            BookDriver.person(minecraft, 0);
        });
        steps.add(() -> minecraft.screen.mouseScrolled(BookDriver.sheet(minecraft, "bodyX") + 230, BookDriver.sheet(minecraft, "bodyY") + 60, 0, -20));
        steps.add(() -> {
            // The first friend, at the left edge of the page's column.
            int[] friend = BookDriver.clickable(minecraft, 219, width(), 0);
            BookDriver.body(minecraft, friend[0], friend[1]);
            check(!person().endsWith(":0"), "a friend's name leads to their page: " + person());
        });
        steps.add(() -> {
            BookDriver.body(minecraft, 219 + 5, 3);
            check(person().endsWith(":0"), "Back returns to the first one's page");
            BookDriver.tab(minecraft, BookDriver.LETTERS);
        });
        steps.add(() -> BookDriver.body(minecraft, 20, 20));
        steps.add(() -> {
            int[] take = BookDriver.tall(minecraft, 17);
            check(take != null, "an open letter has a button to take what came with it");
            BookDriver.body(minecraft, take[0], take[1]);
        });
        steps.add(() -> {
            check(BookDriver.tall(minecraft, 17) == null, "a click takes it");
            check((int) BookDriver.of(minecraft, "open") >= 0, "the letter stays open");
            escape();
            check(minecraft.screen == null, "Esc closes the book");
        });
    }

    /** Opens a letter of the big book by its id. */
    private void letter(int id) throws ReflectiveOperationException {
        BookDriver.letter(minecraft, BookDriver.contents(minecraft).letters().stream().filter(one -> one.id() == id).findFirst().orElseThrow());
    }

    private void picture(String name) {
        steps.add(() -> LiveRunsClient.shot(minecraft, "live-book-" + name));
    }

    private void pictures(String prefix, int[] screen) {
        steps.add(() -> {
            BookDriver.screen(minecraft, screen[0], screen[1], screen[2]);
            openBig(BigBook.Scene.FULL);
        });
        steps.add(() -> LiveRunsClient.report("{}: the interface is {}x{}", prefix, minecraft.getWindow().getGuiScaledWidth(),
                minecraft.getWindow().getGuiScaledHeight()));
        steps.add(() -> BookDriver.noMouse(minecraft));
        picture(prefix + "-01-village");
        steps.add(() -> minecraft.screen.mouseScrolled(minecraft.screen.width / 2.0, minecraft.screen.height / 2.0, 0, -8));
        picture(prefix + "-02-village-scrolled");
        steps.add(() -> {
            openGroup("hungry");
            BookDriver.scroll(minecraft, "cards");
        });
        picture(prefix + "-02a-village-group-hungry");
        steps.add(() -> openGroup("grudge"));
        picture(prefix + "-02a-village-group-grudge");
        steps.add(() -> openGroup("homeless"));
        picture(prefix + "-02a-village-group");
        steps.add(() -> openGroup("neighbor_quarrel"));
        picture(prefix + "-02b-village-group-pairs");
        steps.add(() -> {
            openGroup("");
            BookDriver.scroll(minecraft, "cards");
        });
        steps.add(() -> BookDriver.hover(minecraft, 60, cardY() + 14));
        picture(prefix + "-02c-village-words");
        steps.add(() -> BookDriver.hover(minecraft, cards() - 4, cardY() + 3));
        picture(prefix + "-02d-village-hide-tip");
        // The fourth row is a group.
        steps.add(() -> BookDriver.hover(minecraft, cards() - 4, cardY() + 3 + 3 * 28));
        picture(prefix + "-02d-village-hide-all-tip");
        steps.add(() -> BookDriver.hover(minecraft, 60, split() ? 17 : 26));
        picture(prefix + "-02e-village-cohesion-tip");
        for (String number : new String[] {"lonely_count", "quarrel_count", "friend_pairs"}) {
            steps.add(() -> {
                BookDriver.noMouse(minecraft);
                BookDriver.set(BookDriver.tab(minecraft), "number", number);
            });
            picture(prefix + "-02f-village-" + number);
        }
        steps.add(() -> {
            BookDriver.set(BookDriver.tab(minecraft), "number", "");
            openBig(BigBook.Scene.HARD);
        });
        picture(prefix + "-02j-village-hidden");
        steps.add(() -> BookDriver.hover(minecraft, 60, cardY() + 14 + 28));
        picture(prefix + "-02k-village-grudge-words");
        // A neighbour speaks of a pair, and the place of one of them is known.
        steps.add(() -> BookDriver.hover(minecraft, 60, cardY() + 14 + 2 * 28));
        picture(prefix + "-02l-village-pair-place");
        steps.add(() -> {
            BookDriver.noMouse(minecraft);
            if (hiddenLink() == null) {
                minecraft.screen.mouseScrolled(BookDriver.sheet(minecraft, "bodyX") + 60, minecraft.screen.height / 2.0, 0, -8);
            }
        });
        steps.add(() -> {
            int[] back = hiddenLink();
            BookDriver.body(minecraft, back[0], back[1]);
        });
        steps.add(() -> check(hiddenLink() == null && BookDriver.tab(minecraft).getClass().getSimpleName().equals("VillageTab"),
                "nobody is hidden after a click on Hidden"));
        picture(prefix + "-02m-village-hidden-back");
        for (BigBook.Scene scene : new BigBook.Scene[] {BigBook.Scene.FEW, BigBook.Scene.CALM}) {
            String name = scene.name().toLowerCase(java.util.Locale.ROOT);
            steps.add(() -> openBig(scene));
            picture(prefix + "-02g-village-" + name);
            steps.add(() -> minecraft.screen.mouseScrolled(BookDriver.sheet(minecraft, "bodyX") + 60, minecraft.screen.height / 2.0, 0, -8));
            picture(prefix + "-02h-village-" + name + "-scrolled");
        }
        steps.add(() -> openBig(BigBook.Scene.FEW));
        steps.add(() -> BookDriver.hover(minecraft, 60, split() ? 17 : 26));
        picture(prefix + "-02i-village-few-cohesion-tip");
        steps.add(() -> {
            BookDriver.noMouse(minecraft);
            openBig(BigBook.Scene.FULL);
        });
        steps.add(() -> BookDriver.tab(minecraft, BookDriver.PEOPLE));
        picture(prefix + "-03-people");
        steps.add(() -> BookDriver.hover(minecraft, 60, 78));
        picture(prefix + "-04-people-hover");
        steps.add(() -> BookDriver.hover(minecraft, width() - 10, 3));
        picture(prefix + "-05-people-order-tip");
        steps.add(() -> {
            BookDriver.noMouse(minecraft);
            // The first of the list by last visit.
            BookDriver.body(minecraft, 20, 38 + 6 * 35 > BookDriver.sheet(minecraft, "bodyHeight") ? 38 + 35 : 38 + 6 * 35);
        });
        picture(prefix + "-06-person");
        steps.add(() -> minecraft.screen.mouseScrolled(BookDriver.sheet(minecraft, "bodyX") + width() - 20, minecraft.screen.height / 2.0, 0, -20));
        picture(prefix + "-06a-person-scrolled");
        // Ill with no healer, then the longest name.
        steps.add(() -> BookDriver.person(minecraft, 20));
        picture(prefix + "-06b-person-ill");
        steps.add(() -> BookDriver.person(minecraft, 0));
        picture(prefix + "-06c-person-long");
        steps.add(() -> openBig(BigBook.Scene.EDGES));
        steps.add(() -> BookDriver.person(minecraft, 3));
        picture(prefix + "-06d-person-stranger");
        steps.add(() -> minecraft.screen.mouseScrolled(BookDriver.sheet(minecraft, "bodyX") + width() - 20, minecraft.screen.height / 2.0, 0, -20));
        picture(prefix + "-06e-person-stranger-scrolled");
        steps.add(() -> BookDriver.tab(minecraft, BookDriver.CALENDAR));
        picture(prefix + "-09a-calendar-birthdays");
        steps.add(() -> BookDriver.day(minecraft, real.calendars().get(0).holidays().stream().filter(day -> day.what().equals("harvest")).findFirst().orElseThrow().day()));
        picture(prefix + "-09b-calendar-holiday-birthday");
        steps.add(() -> BookDriver.tab(minecraft, BookDriver.LETTERS));
        picture(prefix + "-10a-letters-none");
        steps.add(() -> openBig(BigBook.Scene.FULL));
        steps.add(() -> BookDriver.tab(minecraft, BookDriver.PEOPLE));
        steps.add(() -> type("al"));
        picture(prefix + "-07-search-found");
        steps.add(() -> letters("zzq"));
        picture(prefix + "-08-search-empty");
        steps.add(() -> BookDriver.tab(minecraft, BookDriver.CALENDAR));
        picture(prefix + "-09-calendar");
        steps.add(() -> BookDriver.holiday(minecraft, "harvest"));
        picture(prefix + "-09c-holiday");
        steps.add(() -> BookDriver.holiday(minecraft, "founding"));
        picture(prefix + "-09d-holiday-year");
        steps.add(() -> BookDriver.holiday(minecraft, "remembrance"));
        picture(prefix + "-09e-holiday-departed");
        steps.add(() -> BookDriver.tab(minecraft, BookDriver.LETTERS));
        picture(prefix + "-10-letters");
        steps.add(() -> BookDriver.body(minecraft, 20, 20));
        picture(prefix + "-11-letter");
        steps.add(() -> letter(1_000_001));
        picture(prefix + "-11a-letter-no-present");
        steps.add(() -> {
            letter(1_000_008);
            minecraft.screen.mouseScrolled(BookDriver.sheet(minecraft, "bodyX") + 60, minecraft.screen.height / 2.0, 0, -8);
        });
        picture(prefix + "-11b-letter-long-present");
        steps.add(() -> {
            int[] take = BookDriver.tall(minecraft, 17);
            BookDriver.body(minecraft, take[0], take[1]);
        });
        picture(prefix + "-11c-letter-taken");
        steps.add(() -> minecraft.setScreen(null));
    }

    /** One client tick; true when the check is over. */
    boolean tick(Minecraft minecraft) {
        // A language loading covers the screen.
        if (minecraft.getOverlay() != null || ++ticks % STEP != 0) {
            return false;
        }
        Step step = steps.poll();
        if (step != null) {
            try {
                step.run();
                return false;
            } catch (Exception e) {
                failures.add("can't drive the book: " + e);
                me.bytefox.hearthvalley.HearthValley.LOGGER.error("Live run book", e);
            }
        }
        LiveRunsClient.report(failures.isEmpty() ? "PASS, the book opens, searches, scrolls and shows its tabs on every screen" : "FAIL, " + failures);
        return true;
    }
}
