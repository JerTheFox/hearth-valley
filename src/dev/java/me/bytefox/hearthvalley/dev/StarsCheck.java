package me.bytefox.hearthvalley.dev;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import com.mojang.blaze3d.platform.NativeImage;
import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.client.MayorBookScreen;
import me.bytefox.hearthvalley.network.MayorBookContents;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;

/**
 * What is new in the mayor's book and what is coming. {@code seen}: in the world's own colony the star of a taste just
 * told stays under the mouse in the list and goes once the page is opened, for the server too. {@code days}: not looked at,
 * it goes by itself on the third day. {@code look}: the star in the list, on a page and on the tabs, whole at the top of its
 * hop too. {@code ahead}: the
 * village page with something in the next twelve days, with nothing, and on a birthday. Screenshots {@code live-stars-*.png}.
 */
final class StarsCheck {
    private static final int STEP = 8;
    private static final int PATIENCE = 250;
    /** Steps in which the server surely counts a new day: over 200 of its ticks. */
    private static final int NEW_DAY = 80;
    /** Autumn, day 14 of 24: the day of {@link BigBook}. */
    private static final int TODAY = 61;

    /** Width, height and interface scale: the list alone in columns, beside a page, and a page alone. */
    private static final Map<String, int[]> SCREENS = new TreeMap<>(Map.of("wide", new int[] {1280, 800, 1}, "usual", new int[] {960, 540, 2},
            "small", new int[] {640, 480, 2}));

    private final Minecraft minecraft = Minecraft.getInstance();
    private final Scenes steps = new Scenes(STEP, PATIENCE, () -> { });
    private MayorBook.Contents real;

    StarsCheck() {
        steps.scene("seen", this::seen);
        steps.scene("days", this::days);
        steps.scene("look", this::look);
        steps.scene("ahead", this::ahead);
    }

    private void seen() {
        command("hvdebug learn 1");
        command("hvdebug learn 2");
        open();
        step(() -> BookDriver.tab(minecraft, BookDriver.PEOPLE));
        step(() -> check(news(1) && news(2) && star(1) && star(2) && tabStar(), "both have a star, and so does the tab"));
        for (int y = 45; y < 250; y += 35) {
            int row = y;
            step(() -> BookDriver.hover(minecraft, 60, row));
        }
        step(() -> check(star(1) && star(2) && tabStar(), "the mouse over the list changes nothing"));
        steps.shot("list");
        step(() -> BookDriver.person(minecraft, 1));
        step(() -> check(!star(1) && star(2) && tabStar(), "one page opened, the other's star is there still"));
        steps.shot("page", this::noMouse);
        step(() -> BookDriver.person(minecraft, 2));
        step(() -> check(!star(1) && !star(2) && !tabStar(), "both opened: no star in the list, none on the tab"));
        steps.shot("page-of-the-other", this::noMouse);
        step(() -> minecraft.setScreen(null));
        open();
        step(() -> check(!news(1) && !news(2), "the server knows it too"));
    }

    private void days() {
        command("hvdebug learn 3");
        for (int day = 1; day <= 3; day++) {
            int now = day;
            command("time add 24000");
            int[] waited = {0};
            steps.add(() -> ++waited[0] > NEW_DAY);
            open();
            step(() -> check(news(3) == now < 3, "day " + now + ": " + (now < 3 ? "still new" : "gone by itself")));
            step(() -> minecraft.setScreen(null));
        }
    }

    private void look() {
        open();
        SCREENS.forEach((name, screen) -> {
            step(() -> {
                BookDriver.screen(minecraft, screen[0], screen[1], screen[2]);
                show(BigBook.of(real, BigBook.Scene.FULL));
            });
            step(() -> BookDriver.tab(minecraft, BookDriver.PEOPLE));
            // Past the strangers at the top: the first with a star.
            step(() -> scroll(20, -2));
            steps.shot(name + "-list", this::noMouse);
            step(() -> BookDriver.person(minecraft, 2));
            step(() -> scroll(BookDriver.sheet(minecraft, "bodyWidth") - 20, -6));
            steps.shot(name + "-item", this::noMouse);
            // The longest name, and one with room for the star.
            step(() -> BookDriver.person(minecraft, 0));
            steps.shot(name + "-long-name", this::noMouse);
            hop(name + "-long-name-hop");
            step(() -> BookDriver.person(minecraft, 5));
            steps.shot(name + "-name", this::noMouse);
            hop(name + "-name-hop");
        });
    }

    /** The star by the name at the top of its hop, where it glints: a picture of it, and every pixel of it is there. */
    private void hop(String name) {
        int[] looked = {0};
        steps.add((Scenes.Quick) () -> {
            // At its top for 75 milliseconds of a second, and a tick is 50: one or two looks a hop.
            long t = Util.getMillis() % 1000;
            if (t < 60 || t > 160) {
                return false;
            }
            boolean whole = glints();
            if (!whole && ++looked[0] < 10) {
                return false;
            }
            LiveRunsClient.shot(minecraft, "live-stars-look-" + name);
            check(whole, name + ": the whole star is seen at the top of its hop");
            return true;
        });
    }

    /** Whether the whole star in its glint stands at the top of the page. */
    private boolean glints() throws ReflectiveOperationException {
        int scale = (int) minecraft.getWindow().getGuiScale();
        int left = BookDriver.sheet(minecraft, "bodyX");
        int top = BookDriver.sheet(minecraft, "top");
        try (var file = minecraft.getResourceManager().open(ResourceLocation.fromNamespaceAndPath(HearthValley.MODID, "textures/gui/new_star_glint.png"));
                NativeImage star = NativeImage.read(file); NativeImage screen = Screenshot.takeScreenshot(minecraft.getMainRenderTarget())) {
            for (int y = top; y < top + 30; y++) {
                for (int x = left; x + star.getWidth() < screen.getWidth() / scale; x++) {
                    if (stands(star, screen, x, y, scale)) {
                        return true;
                    }
                }
            }
            return false;
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static boolean stands(NativeImage star, NativeImage screen, int left, int top, int scale) {
        for (int y = 0; y < star.getHeight(); y++) {
            for (int x = 0; x < star.getWidth(); x++) {
                int pixel = star.getPixelRGBA(x, y);
                if (pixel >>> 24 != 0 && (pixel & 0xFFFFFF) != (screen.getPixelRGBA((left + x) * scale, (top + y) * scale) & 0xFFFFFF)) {
                    return false;
                }
            }
        }
        return true;
    }

    private void scroll(int x, int notches) throws ReflectiveOperationException {
        minecraft.screen.mouseScrolled(BookDriver.sheet(minecraft, "bodyX") + x, minecraft.screen.height / 2.0, 0, notches);
    }

    private void ahead() {
        open();
        List<MayorBook.Day> holidays = List.of(new MayorBook.Day(TODAY + 5, "remembrance"), new MayorBook.Day(TODAY + 30, "gift_exchange"));
        List<MayorBook.Birthday> soon = List.of(new MayorBook.Birthday(TODAY + 3, 1), new MayorBook.Birthday(TODAY + 9, 3),
                new MayorBook.Birthday(TODAY + 12, 4), new MayorBook.Birthday(TODAY + 13, 0));
        List<MayorBook.Birthday> today = Stream.concat(Stream.of(new MayorBook.Birthday(TODAY, 2)), soon.stream()).toList();
        for (BigBook.Scene scene : new BigBook.Scene[] {BigBook.Scene.CALM, BigBook.Scene.FEW}) {
            String name = scene.name().toLowerCase(java.util.Locale.ROOT);
            village(name + "-events", scene, holidays, soon);
            village(name + "-none", scene, holidays.subList(1, 2), List.of(new MayorBook.Birthday(TODAY + 13, 0), new MayorBook.Birthday(TODAY, 77_777)));
            village(name + "-birthday", scene, holidays, today);
        }
    }

    private void village(String name, BigBook.Scene scene, List<MayorBook.Day> holidays, List<MayorBook.Birthday> birthdays) {
        step(() -> {
            MayorBook.Contents big = BigBook.of(real, scene);
            MayorBook.Calendar one = big.calendars().getFirst();
            show(new MayorBook.Contents(big.friends(), big.album(), big.albumPercent(), big.villages(),
                    List.of(new MayorBook.Calendar(one.colony(), one.colonyId(), one.date(), one.today(), "", 24, holidays, birthdays, one.year(), one.last(),
                            one.departed(), null, one.past(), one.titles())), big.letters(), big.requests(), big.chronicle()));
        });
        steps.shot(name, this::noMouse);
        step(() -> minecraft.screen.mouseScrolled(BookDriver.sheet(minecraft, "bodyX") + 60, minecraft.screen.height / 2.0, 0, -20));
        steps.shot(name + "-end");
    }

    private interface Act {
        void run() throws ReflectiveOperationException, IOException;
    }

    private void step(Act act) {
        steps.add(() -> {
            try {
                act.run();
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            return true;
        });
    }

    private void command(String command) {
        step(() -> minecraft.player.connection.sendCommand(command));
    }

    private void open() {
        // What the commands before it did is on the server by then.
        int[] waited = {0};
        steps.add(() -> ++waited[0] > 10);
        step(() -> minecraft.gameMode.useItem(minecraft.player, InteractionHand.MAIN_HAND));
        steps.add(() -> minecraft.screen instanceof MayorBookScreen);
        step(() -> real = BookDriver.contents(minecraft));
    }

    private static void show(MayorBook.Contents contents) {
        MayorBookScreen.apply(new MayorBookContents(contents));
    }

    private boolean noMouse() throws ReflectiveOperationException {
        BookDriver.noMouse(minecraft);
        return true;
    }

    private void check(boolean good, String what) {
        LiveRunsClient.report("{}: {}", good ? "ok" : "WRONG", what);
        if (!good) {
            steps.fail(what);
        }
    }

    /** Whether the server sent something new about them. */
    private boolean news(int citizen) {
        return real.album().stream().anyMatch(known -> known.citizenId() == citizen && !known.newTastes().isEmpty());
    }

    private boolean star(int citizen) throws ReflectiveOperationException {
        for (Object person : (List<?>) BookDriver.of(minecraft, "people")) {
            var friend = person.getClass().getDeclaredMethod("friend");
            friend.setAccessible(true);
            if (((MayorBook.Friend) friend.invoke(person)).citizenId() == citizen) {
                Object state = BookDriver.of(minecraft, "state");
                var fresh = state.getClass().getDeclaredMethod("fresh", person.getClass());
                fresh.setAccessible(true);
                return (boolean) fresh.invoke(state, person);
            }
        }
        throw new IllegalStateException("nobody in the list has the number " + citizen);
    }

    private boolean tabStar() throws ReflectiveOperationException {
        Object tab = BookDriver.tab(minecraft);
        var fresh = tab.getClass().getDeclaredMethod("fresh");
        fresh.setAccessible(true);
        return (boolean) fresh.invoke(tab);
    }

    boolean tick() {
        return steps.tick();
    }
}
