package me.bytefox.hearthvalley.dev;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;

import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import me.bytefox.hearthvalley.book.Chroniclers;
import me.bytefox.hearthvalley.book.Chroniclers.Writer;
import me.bytefox.hearthvalley.chronicle.VillageChronicle.Handed;
import me.bytefox.hearthvalley.client.MayorBookScreen;
import me.bytefox.hearthvalley.network.ChroniclerAnswer;
import me.bytefox.hearthvalley.network.ChroniclerRequest;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import org.lwjgl.glfw.GLFW;

/**
 * The choice of a chronicler in the mayor's book. {@code hand}: the real colony's, by clicks alone; {@code meanwhile}: the chronicle goes
 * to somebody else, the one picked dies, and the chronicler does, all with the choice open. The others are a hundred and fifty
 * made up on the client, on three screens. Screenshots {@code live-chronicler-page-*.png}.
 */
final class ChroniclerPageCheck {
    private static final String[] NAMES = {"Bartholomew X. Featherstonehaugh", "Ann Miller", "Maximiliana Q. Oppenheimer", "Olaf Berg", "Wilhelmina W. Wolfeschlegel"};
    private static final String[] JOBS = {"com.minecolonies.job.farmer", "", "com.minecolonies.job.netherworker", "com.minecolonies.job.builder"};
    private static final String[] CHARACTERS = {"gossip", "thinker", "quiet", "superstitious", "grumbler", "chatterbox"};
    /** Where the columns are on a sheet with room for both, from the body's left edge. */
    private static final int LIST = 201;
    private static final int UNDER_HEAD = 20;
    private static final int UNDER_SEARCH = 50;

    private final Minecraft minecraft = Minecraft.getInstance();
    private final Scenes steps = new Scenes(4, 60, () -> { });
    private final IntSupplier colonist;
    /** Whom the scene is about. */
    private Writer one;
    private Writer other;

    ChroniclerPageCheck(IntSupplier colonist) {
        this.colonist = colonist;
        steps.scene("hand", this::hand);
        steps.scene("meanwhile", this::meanwhile);
        steps.scene("keyboard", this::keyboard);
        steps.scene("small", () -> pictures(640, 480, 2, true));
        steps.scene("usual", () -> pictures(960, 540, 2, false));
        steps.scene("large", () -> pictures(1280, 800, 1, false));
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

    private void check(String what, Scenes.Step good) {
        then(() -> {
            boolean right = good.run();
            LiveRunsClient.report("{}: {}", right ? "ok" : "WRONG", what);
            if (!right) {
                steps.fail(what);
            }
        });
    }

    // The open choice

    private static Object read(Object of, String field) throws ReflectiveOperationException {
        var found = of.getClass().getDeclaredField(field);
        found.setAccessible(true);
        return found.get(of);
    }

    private static Object call(Object of, String method) throws ReflectiveOperationException {
        var found = of.getClass().getDeclaredMethod(method);
        found.setAccessible(true);
        return found.invoke(of);
    }

    private Object view() throws ReflectiveOperationException {
        return BookDriver.of(minecraft, "chroniclers");
    }

    private Object choice() throws ReflectiveOperationException {
        return read(view(), "choice");
    }

    private Chroniclers.Page page() throws ReflectiveOperationException {
        return (Chroniclers.Page) call(choice(), "page");
    }

    private Writer picked() throws ReflectiveOperationException {
        return (Writer) call(choice(), "picked");
    }

    private String end() throws ReflectiveOperationException {
        return call(choice(), "end").toString();
    }

    private boolean choosing() throws ReflectiveOperationException {
        return (boolean) BookDriver.of(minecraft, "choosing");
    }

    /** The number of who writes, by the head of the page. */
    private int writes() throws ReflectiveOperationException {
        var year = BookDriver.of(minecraft, "shelf").getClass().getDeclaredMethod("year", int.class);
        year.setAccessible(true);
        var now = (me.bytefox.hearthvalley.book.ChroniclePages.Year) year.invoke(BookDriver.of(minecraft, "shelf"), 0);
        return now == null || now.chronicler() == null ? 0 : now.chronicler().number();
    }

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

    private void openChronicle() {
        then(() -> minecraft.setScreen(null));
        steps.add(() -> colonist.getAsInt() >= 0);
        then(() -> minecraft.gameMode.useItem(minecraft.player, InteractionHand.MAIN_HAND));
        steps.add(() -> minecraft.screen instanceof MayorBookScreen);
        then(() -> BookDriver.tab(minecraft, BookDriver.CHRONICLE));
        steps.add(() -> (int) BookDriver.of(minecraft, "season") >= 0);
        steps.add(() -> true);
    }

    private void openChoice() {
        // The name is the only thing to click on the right of the first line.
        click(180, 1000, 0);
        steps.add(() -> choosing() && page() != null);
        steps.add(() -> true);
    }

    private void type(Scenes.Step words) {
        click(0, LIST, UNDER_HEAD);
        steps.add(words);
        steps.add(() -> true);
    }

    private boolean write(String words) {
        for (char letter : words.toCharArray()) {
            minecraft.screen.charTyped(letter, 0);
        }
        return true;
    }

    private void escape() {
        then(() -> minecraft.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
        steps.add(() -> true);
    }

    /** By their name in the search, and a click on the only one it leaves. */
    private void pick(java.util.function.Supplier<Writer> who) {
        type(() -> write(who.get().name()));
        click(0, LIST, UNDER_SEARCH);
        check("the one looked for is picked", () -> picked().number() == who.get().number());
    }

    private void press() {
        click(LIST + 18, 1000, UNDER_HEAD);
    }

    private AbstractEntityCitizen body(Writer writer) {
        return StreamSupport.stream(minecraft.level.entitiesForRendering().spliterator(), false).filter(AbstractEntityCitizen.class::isInstance)
                .map(AbstractEntityCitizen.class::cast).filter(body -> body.isAlive() && body.getName().getString().equals(writer.name())).findFirst().orElse(null);
    }

    private void kill(java.util.function.Supplier<Writer> who) {
        then(() -> minecraft.player.connection.sendChat(FestivalCheck.DIES + body(who.get()).getCivilianID()));
        steps.add(() -> body(who.get()) == null);
        for (int i = 0; i < 5; i++) {
            steps.add(() -> true);
        }
    }

    private void command(Scenes.Step command) {
        steps.add(command);
        for (int i = 0; i < 3; i++) {
            steps.add(() -> true);
        }
    }

    // The real colony

    private void hand() {
        openChronicle();
        steps.shot("name", () -> {
            int[] at = BookDriver.clickable(minecraft, 180, 1000, 0);
            BookDriver.hover(minecraft, at[0], at[1]);
            return true;
        });
        then(() -> BookDriver.noMouse(minecraft));
        openChoice();
        check("it opens on who writes now", () -> picked().number() == page().chronicler() && end().equals("NOW") && page().may());
        then(() -> {
            LiveRunsClient.report("offered: {}", page().writers().stream().map(writer -> writer.number() + " " + writer.name() + " " + writer.character() + " " + writer.year()).toList());
            int now = page().chronicler();
            one = page().writers().stream().filter(writer -> writer.number() != now).reduce((first, last) -> last).orElseThrow();
        });
        steps.shot("opened");
        pick(() -> one);
        check("they can be handed it", () -> end().equals("HAND"));
        steps.shot("picked");
        escape();
        check("Esc clears the search first", () -> choosing() && page() != null);
        press();
        steps.add(() -> !choosing());
        steps.add(() -> writes() == one.number());
        steps.shot("handed");
        openChoice();
        check("they write now", () -> picked().number() == one.number() && end().equals("NOW"));
        escape();
        check("Esc goes back to the chronicle, not out of the book", () -> minecraft.screen instanceof MayorBookScreen && !choosing());
    }

    /** Esc in the search leaves the keyboard to the book, whether anything was typed or not. */
    private void keyboard() {
        openChronicle();
        then(() -> LiveRunsClient.report("E in the open book: {}", inventoryKey() ? "closes it" : "does nothing"));
        openChronicle();
        openChoice();
        type(() -> minecraft.screen.getFocused() != null);
        escape();
        check("Esc in an empty search goes back and lets the keyboard go", () -> !choosing() && minecraft.screen.getFocused() == null);
        openChoice();
        type(() -> write("a"));
        escape();
        check("Esc clears the search and lets the keyboard go", () -> choosing() && minecraft.screen.getFocused() == null);
        escape();
        check("the next one goes back", () -> minecraft.screen instanceof MayorBookScreen && !choosing());
    }

    /** The key itself, as the game gets it; whether that closed the book. */
    private boolean inventoryKey() {
        minecraft.screen.keyPressed(GLFW.GLFW_KEY_E, 0, 0);
        return minecraft.screen == null;
    }

    private void meanwhile() {
        openChronicle();
        openChoice();
        then(() -> {
            int now = page().chronicler();
            List<Writer> near = page().writers().stream().filter(writer -> writer.number() != now && body(writer) != null).toList();
            LiveRunsClient.report("near: {}", near.stream().map(Writer::name).toList());
            one = near.get(0);
            other = near.get(1);
        });
        pick(() -> one);
        command(() -> {
            minecraft.player.connection.sendCommand("hvdebug chronicle chronicler " + body(one).getCivilianID());
            return true;
        });
        press();
        steps.add(() -> end().equals("NOW"));
        check("handed to them by somebody else meanwhile", () -> choosing() && picked().number() == one.number() && writes() == one.number());
        steps.shot("already");
        escape();
        pick(() -> other);
        kill(() -> other);
        press();
        steps.add(() -> end().equals("GONE"));
        check("they died meanwhile", () -> choosing() && picked().number() == other.number()
                && page().writers().stream().noneMatch(writer -> writer.number() == other.number()) && writes() == one.number());
        steps.shot("gone");
        // The one who writes dies too, and somebody takes it up by themselves; the choice still goes on.
        kill(() -> one);
        escape();
        then(() -> other = page().writers().stream().filter(writer -> writer.number() != one.number()).reduce((first, last) -> last).orElseThrow());
        pick(() -> other);
        press();
        steps.add(() -> !choosing());
        steps.add(() -> writes() == other.number());
        steps.shot("after-the-chronicler");
    }

    // Made up

    private static Chroniclers.Page village(int people, int chronicler, boolean may) {
        return new Chroniclers.Page(chronicler, may, IntStream.rangeClosed(1, people).mapToObj(i -> {
            String character = CHARACTERS[i % CHARACTERS.length];
            return new Writer(i, NAMES[i % NAMES.length], JOBS[i % JOBS.length], character, i < 4 ? 0 : 1 + i / 9,
                    Component.translatable("hearthvalley.line.chronicle.sample." + character + ".1"));
        }).toList());
    }

    /** The open choice is of people who aren't there; handing it to somebody has this answer. */
    private void people(Chroniclers.Page before, Handed handed, Chroniclers.Page after) {
        then(() -> {
            if (choosing()) {
                BookDriver.call(minecraft, "turnTo", boolean.class, false);
            }
            BookDriver.noMouse(minecraft);
            Class<?> type = Class.forName("me.bytefox.hearthvalley.client.ChroniclerChoice");
            var make = type.getDeclaredConstructor(int.class, Consumer.class, IntConsumer.class);
            make.setAccessible(true);
            var arrived = type.getDeclaredMethod("arrived", ChroniclerAnswer.class);
            arrived.setAccessible(true);
            List<Object> made = new ArrayList<>();
            made.add(make.newInstance(1, (Consumer<ChroniclerRequest>) asked -> {
                try {
                    boolean only = asked.number() == 0;
                    arrived.invoke(made.getFirst(), new ChroniclerAnswer(1, asked.number(), only ? null : handed, only ? before : after));
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
            }, (IntConsumer) number -> { }));
            BookDriver.set(view(), "choice", made.getFirst());
            var choose = BookDriver.tab(minecraft).getClass().getDeclaredMethod("choose");
            choose.setAccessible(true);
            choose.invoke(BookDriver.tab(minecraft));
        });
        steps.add(() -> true);
    }

    private void pick(int number, boolean narrow) {
        then(() -> {
            var pick = choice().getClass().getDeclaredMethod("pick", Writer.class);
            pick.setAccessible(true);
            pick.invoke(choice(), page().writers().stream().filter(writer -> writer.number() == number).findFirst().orElseThrow());
            BookDriver.set(view(), "reading", narrow);
        });
        steps.add(() -> true);
    }

    private void handOver() {
        then(() -> call(choice(), "hand"));
        steps.add(() -> true);
    }

    private void pictures(int width, int height, int scale, boolean narrow) {
        openChronicle();
        then(() -> BookDriver.screen(minecraft, width, height, scale));
        steps.shot("chronicle");
        Chroniclers.Page all = village(150, 100, true);
        people(all, Handed.NOT_HERE, new Chroniclers.Page(100, true, all.writers().stream().filter(writer -> writer.number() != 7).toList()));
        steps.shot("opened");
        then(() -> frame("the choice among 150"));
        pick(5, narrow);
        steps.shot("longest-words");
        pick(7, narrow);
        steps.shot("hand");
        handOver();
        steps.shot("gone");
        pick(100, narrow);
        steps.shot("now");
        then(() -> BookDriver.set(view(), "reading", false));
        type(() -> write("berg"));
        steps.shot("found");
        then(() -> frame("the choice with a search"));
        type(() -> write("zzz"));
        steps.shot("not-found");
        escape();
        check("Esc clears the search", () -> choosing());
        people(all, Handed.CHILD, all);
        pick(7, narrow);
        handOver();
        steps.shot("child");
        people(village(3, 1, false), null, null);
        pick(2, narrow);
        steps.shot("may-not");
        people(new Chroniclers.Page(0, true, List.of()), null, null);
        steps.shot("nobody");
        people(null, null, null);
        steps.shot("unavailable");
    }

    private void frame(String what) {
        double[] micros = new double[300];
        for (int i = 0; i < 2 * micros.length; i++) {
            var graphics = new GuiGraphics(minecraft, minecraft.renderBuffers().bufferSource());
            long start = System.nanoTime();
            minecraft.screen.render(graphics, 0, 0, 0);
            graphics.flush();
            // The first half warms the code up.
            micros[i % micros.length] = (System.nanoTime() - start) / 1e3;
        }
        Arrays.sort(micros);
        LiveRunsClient.report("a frame of {}: {} us", what, Math.round(micros[150]));
    }
}
