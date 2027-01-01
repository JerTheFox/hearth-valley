package me.bytefox.hearthvalley.dev;

import java.util.List;

import com.mojang.blaze3d.platform.InputConstants;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.client.ClientSettings;
import me.bytefox.hearthvalley.client.MayorBookScreen;
import me.bytefox.hearthvalley.network.MayorBookContents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;

/**
 * The help of the mayor's book: the question mark's glow, the way in and back, every section to its end and the mark over
 * every tab, on a wide screen, on the usual one and on the narrowest. {@code book-help-again} is played after a restart of the game: the
 * glow is gone for good. Screenshots {@code live-book-help-*.png}.
 */
final class BookHelpCheck {
    private static final int STEP = 8;
    private static final int PATIENCE = 60;
    private static final int[] WIDE = {1280, 800, 1};
    private static final int[] USUAL = {960, 540, 2};
    private static final int[] NARROW = {640, 480, 2};
    private static final List<String> SECTIONS = List.of("start", "village", "people", "calendar", "letters", "requests");

    private final Minecraft minecraft = Minecraft.getInstance();
    private final Scenes steps = new Scenes(STEP, PATIENCE, () -> { });
    private MayorBook.Contents real;

    BookHelpCheck(boolean again) {
        if (again) {
            steps.scene("remembered", this::remembered);
            return;
        }
        steps.scene("way", this::way);
        steps.scene("wide", () -> pictures(WIDE, 1));
        steps.scene("usual", () -> pictures(USUAL, 3));
        steps.scene("narrow", () -> pictures(NARROW, 4));
    }

    /** The first opening, and back to the same place in every way there is. */
    private void way() {
        open(new int[] {960, 540, 2});
        check("the mark glows before the help was opened", () -> !ClientSettings.HELP_SEEN.get() && (boolean) help("glows"));
        steps.shot("glow", () -> point());
        steps.add(() -> {
            BookDriver.noMouse(minecraft);
            BookDriver.tab(minecraft, BookDriver.PEOPLE);
            return true;
        });
        steps.add(this::scrollPeople);
        steps.add(() -> true);
        steps.add(this::press);
        check("the first time it opens at the start", () -> section().equals("start") && ClientSettings.HELP_SEEN.get());
        steps.shot("first");
        steps.add(this::press);
        back("the mark");
        steps.add(this::press);
        check("then at the tab's own section", () -> section().equals("people") && !(boolean) help("glows"));
        steps.add(this::escape);
        back("Escape");
        steps.add(this::press);
        steps.add(() -> {
            BookDriver.tab(minecraft, BookDriver.PEOPLE);
            return true;
        });
        back("the tab");
        steps.shot("seen", () -> point());
        steps.add(this::press);
        steps.add(() -> {
            BookDriver.tab(minecraft, BookDriver.LETTERS);
            return true;
        });
        check("another tab opens from the help", () -> !(boolean) help("open") && BookDriver.tab(minecraft).getClass().getSimpleName().equals("LettersTab"));
        steps.add(this::escape);
        check("Escape with no help closes the book", () -> minecraft.screen == null);
    }

    private void remembered() {
        open(new int[] {960, 540, 2});
        check("the mark doesn't glow after a restart", () -> ClientSettings.HELP_SEEN.get() && !(boolean) help("glows"));
        steps.shot("mark");
        steps.add(this::press);
        check("the help opens at the tab's own section", () -> section().equals("village"));
    }

    private void pictures(int[] screen, int pages) {
        open(screen);
        for (int tab = 0; tab < 5; tab++) {
            int index = tab;
            steps.add(() -> {
                BookDriver.tab(minecraft, index);
                return true;
            });
            steps.shot("tab-" + SECTIONS.get(tab + 1));
        }
        steps.add(() -> {
            BookDriver.tab(minecraft, BookDriver.VILLAGE);
            return press();
        });
        for (int i = 0; i < SECTIONS.size(); i++) {
            int index = i;
            for (int page = 0; page < pages; page++) {
                int from = page;
                steps.shot(SECTIONS.get(i) + "-" + (page + 1), () -> {
                    turn(index, from);
                    return true;
                });
            }
            steps.inBothLanguages(() -> {
                int end = (int) field(help("scroll"), "end");
                if (end > (pages - 1) * view()) {
                    steps.fail(SECTIONS.get(index) + " is longer than its pictures: " + end);
                }
                return true;
            });
        }
    }

    private void open(int[] screen) {
        steps.add(() -> {
            BookDriver.screen(minecraft, screen[0], screen[1], screen[2]);
            minecraft.gameMode.useItem(minecraft.player, InteractionHand.MAIN_HAND);
            return true;
        });
        steps.add(() -> minecraft.screen instanceof MayorBookScreen);
        steps.add(() -> {
            minecraft.getToasts().clear();
            real = BookDriver.contents(minecraft);
            try {
                MayorBookScreen.apply(new MayorBookContents(BigBook.of(real, BigBook.Scene.FULL)));
            } catch (java.io.IOException e) {
                throw new IllegalStateException(e);
            }
            return true;
        });
        steps.add(() -> true);
    }

    private void check(String what, Scenes.Step holds) {
        steps.add(() -> {
            boolean good = holds.run();
            LiveRunsClient.report("{}: {}", good ? "ok" : "WRONG", what);
            if (!good) {
                steps.fail(what);
            }
            return true;
        });
    }

    /** Tried again until it is so: the list scrolls only once it has been drawn. */
    private boolean scrollPeople() throws ReflectiveOperationException {
        minecraft.screen.mouseScrolled(BookDriver.sheet(minecraft, "bodyX") + 60, BookDriver.sheet(minecraft, "bodyY") + 100, 0, -4);
        return scrolledPeople();
    }

    private void back(String way) {
        check(way + " leads back to the same place", () -> minecraft.screen instanceof MayorBookScreen && !(boolean) help("open")
                && BookDriver.tab(minecraft).getClass().getSimpleName().equals("PeopleTab") && scrolledPeople());
    }

    private boolean scrolledPeople() throws ReflectiveOperationException {
        return BookDriver.scrolled(minecraft, "wideList") == 4 * 30;
    }

    private int markX() throws ReflectiveOperationException {
        return BookDriver.sheet(minecraft, "left") + BookDriver.sheet(minecraft, "width") - 8;
    }

    private int markY() throws ReflectiveOperationException {
        return BookDriver.sheet(minecraft, "top") + 8;
    }

    private boolean point() throws ReflectiveOperationException {
        BookDriver.point(minecraft, markX(), markY());
        return true;
    }

    private boolean press() throws ReflectiveOperationException {
        BookDriver.noMouse(minecraft);
        return minecraft.screen.mouseClicked(markX(), markY(), 0);
    }

    private boolean escape() {
        minecraft.screen.keyPressed(InputConstants.KEY_ESCAPE, 0, 0);
        return true;
    }

    private Object help(String method) throws ReflectiveOperationException {
        return call(field(minecraft.screen, "help"), method);
    }

    private String section() throws ReflectiveOperationException {
        return (String) call(help("section"), "id");
    }

    /** The height of the help's scrolled part, or a little less. */
    private int view() throws ReflectiveOperationException {
        return BookDriver.sheet(minecraft, "bodyHeight") - 40;
    }

    /** A section by its place in the list, scrolled so many views down. */
    private void turn(int index, int pages) throws ReflectiveOperationException {
        Object help = field(minecraft.screen, "help");
        var all = Class.forName("me.bytefox.hearthvalley.client.HelpSections").getDeclaredField("ALL");
        all.setAccessible(true);
        Object to = ((List<?>) all.get(null)).get(index);
        if (help("section") != to) {
            var turn = help.getClass().getDeclaredMethod("turnTo", to.getClass());
            turn.setAccessible(true);
            turn.invoke(help, to);
        }
        Object scroll = help("scroll");
        call(scroll, "toTop");
        var by = scroll.getClass().getDeclaredMethod("by", int.class);
        by.setAccessible(true);
        by.invoke(scroll, pages * view());
    }

    private static Object field(Object of, String name) throws ReflectiveOperationException {
        var field = of.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(of);
    }

    private static Object call(Object of, String name) throws ReflectiveOperationException {
        var method = of.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        return method.invoke(of);
    }

    boolean tick() {
        return steps.tick();
    }
}
