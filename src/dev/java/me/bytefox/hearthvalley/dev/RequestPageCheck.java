package me.bytefox.hearthvalley.dev;

import java.io.IOException;
import java.util.List;
import java.util.function.IntSupplier;

import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.book.MayorBook.Asked;
import me.bytefox.hearthvalley.book.MayorBook.Standing;
import me.bytefox.hearthvalley.client.MayorBookScreen;
import me.bytefox.hearthvalley.network.MayorBookContents;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;

/**
 * The requests in the mayor's book: the page and the row on the home page with a made-up colony of a hundred
 * ({@link BigBook}), empty, full and with a term nearly up, on three screens; and in {@code real} what the server sends of
 * requests asked, taken and done in the world's own colony. Screenshots {@code live-request-page-*.png}.
 */
final class RequestPageCheck {
    private static final int STEP = 4;
    private static final int PATIENCE = 60;

    private final Minecraft minecraft = Minecraft.getInstance();
    private final Scenes steps = new Scenes(STEP, PATIENCE, () -> { });
    private final IntSupplier colonist;

    /** @param colonist the one kept in front of the player, by number */
    RequestPageCheck(IntSupplier colonist) {
        this.colonist = colonist;
        steps.scene("real", this::real);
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
        then(() -> minecraft.player.connection.sendCommand("hvdebug request " + words.replace("ID", Integer.toString(colonist.getAsInt()))));
    }

    private void openBook() {
        then(() -> minecraft.setScreen(null));
        steps.add(() -> colonist.getAsInt() >= 0);
        then(() -> minecraft.gameMode.useItem(minecraft.player, InteractionHand.MAIN_HAND));
        steps.add(() -> minecraft.screen instanceof MayorBookScreen);
        // One frame: the clicks go by what was drawn.
        steps.add(() -> true);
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

    private List<Asked> asked() throws ReflectiveOperationException {
        return BookDriver.contents(minecraft).requests().all();
    }

    private Asked own() throws ReflectiveOperationException {
        return asked().stream().filter(one -> one.author() == colonist.getAsInt()).findFirst().orElse(null);
    }

    private void real() {
        steps.add(() -> colonist.getAsInt() >= 0);
        command("give ID practice hard");
        then(() -> {
            // The kinds by themselves, of others in the colony.
            for (int id = 1; id <= 4; id++) {
                if (id != colonist.getAsInt()) {
                    minecraft.player.connection.sendCommand("hvdebug request give " + id + (id % 2 == 0 ? " check_on" : " practice"));
                }
            }
        });
        openBook();
        check("the book has what is free", () -> own() != null && own().standing() == Standing.FREE && own().count() == 6 && own().whose() != null && asked().size() >= 3);
        steps.shot("home");
        then(() -> BookDriver.tab(minecraft, BookDriver.REQUESTS));
        steps.shot("free");
        command("take ID");
        openBook();
        check("then it is the player's own", () -> own().standing() == Standing.MINE && own().due() == 10);
        then(() -> BookDriver.tab(minecraft, BookDriver.REQUESTS));
        steps.shot("mine");
        command("done ID");
        openBook();
        check("then done", () -> own().standing() == Standing.DONE);
        steps.shot("home-done");
        then(() -> {
            int[] row = BookDriver.wide(minecraft, 14);
            BookDriver.body(minecraft, row[0], row[1]);
        });
        check("the row on the home page opens the requests", () -> BookDriver.tab(minecraft).getClass().getSimpleName().equals("RequestsTab"));
        steps.shot("done");
        command("handin ID");
        openBook();
        check("a request that was rewarded is gone", () -> own() == null);
    }

    private void open(BigBook.Scene scene) {
        then(() -> {
            try {
                BookDriver.noMouse(minecraft);
                MayorBookScreen.apply(new MayorBookContents(BigBook.of(real, scene)));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private MayorBook.Contents real;

    private void pictures(int width, int height, int scale) {
        openBook();
        then(() -> {
            real = BookDriver.contents(minecraft);
            BookDriver.screen(minecraft, width, height, scale);
        });
        for (BigBook.Scene scene : BigBook.Scene.values()) {
            String name = scene.name().toLowerCase(java.util.Locale.ROOT);
            open(scene);
            steps.shot(name + "-home");
            then(() -> BookDriver.tab(minecraft, BookDriver.REQUESTS));
            steps.shot(name);
        }
        open(BigBook.Scene.FULL);
        then(() -> BookDriver.tab(minecraft, BookDriver.REQUESTS));
        steps.shot("full-tip", () -> {
            int body = BookDriver.sheet(minecraft, "bodyWidth");
            // The present beside the pay of the first leaf.
            BookDriver.hover(minecraft, (body < 380 ? body : (body - 18) / 2) - 5, 32);
            return true;
        });
        for (int turn = 1; turn <= 3; turn++) {
            then(() -> {
                BookDriver.noMouse(minecraft);
                minecraft.screen.mouseScrolled(BookDriver.sheet(minecraft, "bodyX") + BookDriver.sheet(minecraft, "bodyWidth") - 20, minecraft.screen.height / 2.0, 0, -5);
            });
            steps.shot("full-scrolled-" + turn);
        }
        // What they are like, under how well the player knows them: the longest words, and a colonist the player never spoke to.
        then(() -> BookDriver.person(minecraft, 0));
        steps.shot("person");
        then(() -> BookDriver.person(minecraft, 18));
        steps.shot("person-stranger");
        then(() -> {
            BookDriver.tab(minecraft, BookDriver.REQUESTS);
        });
        steps.add(() -> true);
        then(() -> {
            int[] name = BookDriver.clickable(minecraft, 22, 120, 10);
            BookDriver.body(minecraft, name[0], name[1]);
            if (!BookDriver.tab(minecraft).getClass().getSimpleName().equals("PeopleTab")) {
                steps.fail("a name on the requests page doesn't lead to the colonist");
            }
        });
    }
}
