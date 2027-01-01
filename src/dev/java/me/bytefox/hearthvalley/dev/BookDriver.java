package me.bytefox.hearthvalley.dev;

import me.bytefox.hearthvalley.client.MayorBookScreen;
import net.minecraft.client.Minecraft;

/** Plays the open mayor's book in the live checks: its window has no widgets to find, so places come from its layout. */
final class BookDriver {
    static final int VILLAGE = 0;
    static final int PEOPLE = 1;
    static final int CALENDAR = 2;
    static final int LETTERS = 3;
    static final int REQUESTS = 4;
    static final int CHRONICLE = 5;

    private BookDriver() {
    }

    /** A click on a tab of the strip. */
    static void tab(Minecraft minecraft, int index) throws ReflectiveOperationException {
        click(minecraft, sheet(minecraft, "left") + 15, sheet(minecraft, "top") + 8 + index * 29 + 13);
    }

    /** A click this far from the body's top left corner. */
    static void body(Minecraft minecraft, int x, int y) throws ReflectiveOperationException {
        click(minecraft, sheet(minecraft, "bodyX") + x, sheet(minecraft, "bodyY") + y);
    }

    private static void click(Minecraft minecraft, int x, int y) {
        minecraft.screen.mouseClicked(x, y, 0);
    }

    /** A measure of the sheet: {@code left}, {@code bodyWidth} and so on. */
    static int sheet(Minecraft minecraft, String what) throws ReflectiveOperationException {
        var sheet = MayorBookScreen.class.getDeclaredMethod("sheet");
        sheet.setAccessible(true);
        Object layout = sheet.invoke(minecraft.screen);
        var measure = layout.getClass().getDeclaredMethod(what);
        measure.setAccessible(true);
        return (int) measure.invoke(layout);
    }

    /** A field of the tab open now. */
    static Object of(Minecraft minecraft, String field) throws ReflectiveOperationException {
        var tab = MayorBookScreen.class.getDeclaredField("tab");
        tab.setAccessible(true);
        Object open = tab.get(minecraft.screen);
        var found = open.getClass().getDeclaredField(field);
        found.setAccessible(true);
        return found.get(open);
    }

    /** The window's size and the interface scale, so one run shows the book on several screens. */
    static void screen(Minecraft minecraft, int width, int height, int scale) {
        minecraft.getWindow().setWindowed(width, height);
        minecraft.options.guiScale().set(scale);
        minecraft.resizeDisplay();
    }

    /** What is in the open book. */
    static me.bytefox.hearthvalley.book.MayorBook.Contents contents(Minecraft minecraft) throws ReflectiveOperationException {
        Object state = of(minecraft, "state");
        var contents = state.getClass().getDeclaredField("contents");
        contents.setAccessible(true);
        return (me.bytefox.hearthvalley.book.MayorBook.Contents) contents.get(state);
    }

    /**
     * What a click does where something was drawn: the frame's own click boxes, by which one from the top. Null for none.
     *
     * @param from how far down the body to look from, and the columns from the body's left edge
     */
    static int[] clickable(Minecraft minecraft, int left, int right, int from) throws ReflectiveOperationException {
        var canvas = MayorBookScreen.class.getDeclaredField("canvas");
        canvas.setAccessible(true);
        Object frame = canvas.get(minecraft.screen);
        var clicks = frame.getClass().getDeclaredField("clicks");
        clicks.setAccessible(true);
        int[] best = null;
        for (Object click : (java.util.List<?>) clicks.get(frame)) {
            Object box = read(click, "box");
            int x = (int) read(box, "x") + (int) read(box, "width") / 2 - sheet(minecraft, "bodyX");
            int y = (int) read(box, "y") + (int) read(box, "height") / 2 - sheet(minecraft, "bodyY");
            // The line about the requests starts left of the body, over the cards.
            if ((int) read(box, "x") >= sheet(minecraft, "bodyX") && x >= left && x < right && y >= from && (best == null || y < best[1])) {
                best = new int[] {x, y};
            }
        }
        return best;
    }

    /** The middle of a link that starts right at the body's left edge, from so far down; null for none. */
    static int[] edgeLink(Minecraft minecraft, int from) throws ReflectiveOperationException {
        var canvas = MayorBookScreen.class.getDeclaredField("canvas");
        canvas.setAccessible(true);
        Object frame = canvas.get(minecraft.screen);
        var clicks = frame.getClass().getDeclaredField("clicks");
        clicks.setAccessible(true);
        for (Object click : (java.util.List<?>) clicks.get(frame)) {
            Object box = read(click, "box");
            int y = (int) read(box, "y") + (int) read(box, "height") / 2 - sheet(minecraft, "bodyY");
            if ((int) read(box, "x") == sheet(minecraft, "bodyX") && y >= from) {
                return new int[] {(int) read(box, "width") / 2, y};
            }
        }
        return null;
    }

    /** The middle of the first thing to click of this height, from the body's top left corner; null for none. */
    static int[] tall(Minecraft minecraft, int height) throws ReflectiveOperationException {
        var canvas = MayorBookScreen.class.getDeclaredField("canvas");
        canvas.setAccessible(true);
        Object frame = canvas.get(minecraft.screen);
        var clicks = frame.getClass().getDeclaredField("clicks");
        clicks.setAccessible(true);
        for (Object click : (java.util.List<?>) clicks.get(frame)) {
            Object box = read(click, "box");
            if ((int) read(box, "height") == height) {
                return new int[] {(int) read(box, "x") + (int) read(box, "width") / 2 - sheet(minecraft, "bodyX"),
                        (int) read(box, "y") + height / 2 - sheet(minecraft, "bodyY")};
            }
        }
        return null;
    }

    /** The middle of the widest thing to click of this height, from the body's top left corner; null for none. */
    static int[] wide(Minecraft minecraft, int height) throws ReflectiveOperationException {
        var canvas = MayorBookScreen.class.getDeclaredField("canvas");
        canvas.setAccessible(true);
        Object frame = canvas.get(minecraft.screen);
        var clicks = frame.getClass().getDeclaredField("clicks");
        clicks.setAccessible(true);
        int[] best = null;
        int widest = 0;
        for (Object click : (java.util.List<?>) clicks.get(frame)) {
            Object box = read(click, "box");
            if ((int) read(box, "height") <= height && (int) read(box, "height") >= height - 3 && (int) read(box, "width") > widest) {
                widest = (int) read(box, "width");
                best = new int[] {(int) read(box, "x") + widest / 2 - sheet(minecraft, "bodyX"), (int) read(box, "y") + height / 2 - sheet(minecraft, "bodyY")};
            }
        }
        return best;
    }

    /** Someone's page on the colonists' tab, as a click in the list opens it. */
    static void person(Minecraft minecraft, int citizen) throws ReflectiveOperationException {
        tab(minecraft, PEOPLE);
        for (Object person : (java.util.List<?>) of(minecraft, "people")) {
            if (((String) read(person, "key")).endsWith(":" + citizen)) {
                var pick = tab(minecraft).getClass().getDeclaredMethod("pick", person.getClass(), boolean.class);
                pick.setAccessible(true);
                pick.invoke(tab(minecraft), person, true);
            }
        }
    }

    /** The colonist whose page is open on the colonists' tab, by {@code colony:citizen}; "" for one who died, null for no page. */
    static String shown(Minecraft minecraft) throws ReflectiveOperationException {
        Object page = page(minecraft);
        Object person = page == null ? null : read(page, "person");
        return page == null ? null : person == null ? "" : (String) read(person, "key");
    }

    /** Whether it shows the past. */
    static boolean past(Minecraft minecraft) throws ReflectiveOperationException {
        return (boolean) read(page(minecraft), "past");
    }

    private static Object page(Minecraft minecraft) throws ReflectiveOperationException {
        Object trail = of(minecraft, "trail");
        var page = trail.getClass().getDeclaredMethod("page");
        page.setAccessible(true);
        return page.invoke(trail);
    }

    /** A holiday's page on the calendar. */
    static void holiday(Minecraft minecraft, String id) throws ReflectiveOperationException {
        call(minecraft, "openHoliday", String.class, id);
    }

    /** Another day on the calendar. */
    static void day(Minecraft minecraft, int day) throws ReflectiveOperationException {
        call(minecraft, "pick", int.class, day);
    }

    /** Opens a letter, as a click on it does. */
    static void letter(Minecraft minecraft, me.bytefox.hearthvalley.book.MayorBook.Letter letter) throws ReflectiveOperationException {
        call(minecraft, "toggle", me.bytefox.hearthvalley.book.MayorBook.Letter.class, letter);
    }

    /** Calls what a click in the open tab calls. */
    static void call(Minecraft minecraft, String method, Class<?> type, Object argument) throws ReflectiveOperationException {
        var found = tab(minecraft).getClass().getDeclaredMethod(method, type);
        found.setAccessible(true);
        found.invoke(tab(minecraft), argument);
    }

    private static Object read(Object record, String part) throws ReflectiveOperationException {
        var measure = record.getClass().getDeclaredMethod(part);
        measure.setAccessible(true);
        return measure.invoke(record);
    }

    static void set(Object of, String field, Object value) throws ReflectiveOperationException {
        var found = of.getClass().getDeclaredField(field);
        found.setAccessible(true);
        found.set(of, value);
    }

    /** The tab open now. */
    static Object tab(Minecraft minecraft) throws ReflectiveOperationException {
        var tab = MayorBookScreen.class.getDeclaredField("tab");
        tab.setAccessible(true);
        return tab.get(minecraft.screen);
    }

    /** A click on the search field, where it was last drawn. */
    static void search(Minecraft minecraft) throws ReflectiveOperationException {
        Object search = of(minecraft, "search");
        var box = search.getClass().getDeclaredField("box");
        box.setAccessible(true);
        var field = (net.minecraft.client.gui.components.EditBox) box.get(search);
        click(minecraft, field.getX() + 5, field.getY() + 4);
    }

    /** The words in the search field of the colonists' tab. */
    static String words(Minecraft minecraft) throws ReflectiveOperationException {
        Object search = of(minecraft, "search");
        var words = search.getClass().getDeclaredMethod("words");
        words.setAccessible(true);
        return (String) words.invoke(search);
    }

    /** A scrolled part of the open tab goes back to its top. */
    static void scroll(Minecraft minecraft, String field) throws ReflectiveOperationException {
        Object scroll = of(minecraft, field);
        var top = scroll.getClass().getDeclaredMethod("toTop");
        top.setAccessible(true);
        top.invoke(scroll);
    }

    /** How far a scrolled part of the open tab is. */
    static int scrolled(Minecraft minecraft, String field) throws ReflectiveOperationException {
        Object scroll = of(minecraft, field);
        var offset = scroll.getClass().getDeclaredMethod("offset");
        offset.setAccessible(true);
        return (int) offset.invoke(scroll);
    }

    /** Puts the mouse this far from the body's top left corner, in the interface's pixels, without moving the real one. */
    static void hover(Minecraft minecraft, int x, int y) throws ReflectiveOperationException {
        double scale = minecraft.getWindow().getGuiScale();
        set(minecraft, "xpos", (sheet(minecraft, "bodyX") + x) * scale);
        set(minecraft, "ypos", (sheet(minecraft, "bodyY") + y) * scale);
    }

    /** The mouse over a point of the open screen, in the interface's pixels. */
    static void point(Minecraft minecraft, int x, int y) throws ReflectiveOperationException {
        double scale = minecraft.getWindow().getGuiScale();
        set(minecraft, "xpos", x * scale);
        set(minecraft, "ypos", y * scale);
    }

    static void noMouse(Minecraft minecraft) throws ReflectiveOperationException {
        set(minecraft, "xpos", 0);
        set(minecraft, "ypos", 0);
    }

    static void set(Minecraft minecraft, String field, double value) throws ReflectiveOperationException {
        var found = net.minecraft.client.MouseHandler.class.getDeclaredField(field);
        found.setAccessible(true);
        found.setDouble(minecraft.mouseHandler, value);
    }
}
