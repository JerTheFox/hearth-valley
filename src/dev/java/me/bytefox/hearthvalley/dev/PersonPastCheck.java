package me.bytefox.hearthvalley.dev;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntSupplier;

import me.bytefox.hearthvalley.book.ChroniclePages.Ask;
import me.bytefox.hearthvalley.book.ChroniclePages.Line;
import me.bytefox.hearthvalley.book.ChroniclePages.Page;
import me.bytefox.hearthvalley.book.ChroniclePages.Past;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.chronicle.Kind;
import me.bytefox.hearthvalley.client.MayorBookScreen;
import me.bytefox.hearthvalley.network.ChronicleAnswer;
import me.bytefox.hearthvalley.network.ChronicleRequest;
import me.bytefox.hearthvalley.network.MayorBookContents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;

/**
 * Now and the past on a colonist's page. {@code real}: the server's past of a colonist of the world's own, with names that
 * lead to others living and dead, and the way back. The others have pasts made up on the client, long, short and none, on
 * three screens. Screenshots {@code live-person-past-*.png}.
 */
final class PersonPastCheck {
    private static final int STEP = 4;
    private static final int PATIENCE = 60;
    private static final int DEAD = 900;

    private final Minecraft minecraft = Minecraft.getInstance();
    private final Scenes steps = new Scenes(STEP, PATIENCE, () -> { });
    private final IntSupplier colonist;
    private String shown;
    private int other;

    /** @param colonist the one kept in front of the player, by number */
    PersonPastCheck(IntSupplier colonist) {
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

    private void command(String words) {
        then(() -> minecraft.player.connection.sendCommand("hvdebug chronicle add " + words.replace("ID", Integer.toString(colonist.getAsInt()))
                .replace("OTHER", Integer.toString(other))));
    }

    private void side(boolean past) {
        then(() -> BookDriver.call(minecraft, "turn", boolean.class, past));
        steps.add(() -> true);
    }

    private int number(int citizen) throws ReflectiveOperationException {
        return BookDriver.contents(minecraft).album().stream().filter(known -> known.citizenId() == citizen).findFirst().orElseThrow().past();
    }

    private void real() {
        openBook();
        then(() -> other = BookDriver.contents(minecraft).friends().stream().mapToInt(MayorBook.Friend::citizenId)
                .filter(one -> one != colonist.getAsInt()).findFirst().orElseThrow());
        command("best_friend ID");
        command("tournament ID");
        command("quarrel ID OTHER");
        openBook();
        then(() -> BookDriver.person(minecraft, colonist.getAsInt()));
        steps.add(() -> true);
        steps.shot("now");
        // The switch is the first thing to click on the page beside the list.
        then(() -> {
            int[] at = BookDriver.clickable(minecraft, 160, 1000, 0);
            BookDriver.body(minecraft, at[0], at[1]);
        });
        steps.add(() -> true);
        check("a click on the other side shows the past", () -> BookDriver.past(minecraft));
        then(() -> shown = BookDriver.shown(minecraft));
        steps.shot("past");
        then(() -> {
            int[] at = BookDriver.clickable(minecraft, 160, 1000, 60);
            BookDriver.body(minecraft, at[0], at[1]);
        });
        steps.add(() -> true);
        check("a name in it opens that one's past", () -> BookDriver.past(minecraft) && BookDriver.shown(minecraft).endsWith(":" + other));
        steps.shot("past-of-the-other");
        then(() -> {
            int[] at = BookDriver.clickable(minecraft, 160, 1000, 0);
            BookDriver.body(minecraft, at[0], at[1]);
        });
        steps.add(() -> true);
        check("Back leads to the past left", () -> BookDriver.past(minecraft) && BookDriver.shown(minecraft).equals(shown));
        check("everyone in the book has a number", () -> BookDriver.contents(minecraft).album().stream().allMatch(known -> known.past() > 0));
        check("it is theirs alone", () -> number(other) != number(colonist.getAsInt()));
    }

    private boolean fresh(int citizen) throws ReflectiveOperationException {
        Object state = BookDriver.of(minecraft, "state");
        for (Object person : (List<?>) BookDriver.of(minecraft, "people")) {
            var key = person.getClass().getDeclaredMethod("key");
            key.setAccessible(true);
            if (((String) key.invoke(person)).endsWith(":" + citizen)) {
                var fresh = state.getClass().getDeclaredMethod("fresh", person.getClass());
                fresh.setAccessible(true);
                return (boolean) fresh.invoke(state, person);
            }
        }
        throw new IllegalStateException("no colonist " + citizen);
    }

    // Made up

    private static Component name(String name, int number) {
        return Component.literal(name).withStyle(style -> style.withInsertion(Integer.toString(number)));
    }

    private static Line line(int day, int season, int year, Kind kind, String past, List<Component> words, Object... args) {
        return new Line(new MayorBook.Date(season, day, year), kind, kind.personal(), Component.translatable("hearthvalley.chronicle.past." + past, args), words);
    }

    /** The first has a long past, the second none, the third is new; whoever died has a page of their own. */
    private static Page past(int number) {
        Component long1 = name("Bartholomew X. Featherstonehaugh", 2);
        Component dead = name("Wilhelmina W. Wolfeschlegel", DEAD);
        List<Line> lines = new ArrayList<>();
        if (number == 1 || number == DEAD) {
            for (int year = 1; year <= 3; year++) {
                lines.add(line(1, 0, year, Kind.ARRIVED, "arrived", List.of()));
                lines.add(line(7, 1, year, Kind.QUARREL, "quarrel", List.of(), long1));
                lines.add(line(9, 1, year, Kind.RECONCILED, "reconciled", List.of(Component.translatable("hearthvalley.line.chronicle.reconciled.worrier.1", dead, long1)), dead));
                lines.add(line(20, 2, year, Kind.HARD_REQUEST, "hard_request", List.of()));
                lines.add(line(28, 3, year, Kind.HANDED, "took_over", List.of(Component.translatable("hearthvalley.line.chronicle.handed.worrier.1", dead, long1)), dead));
            }
        } else if (number == 3) {
            lines.add(line(14, 2, 2, Kind.ARRIVED, "arrived", List.of()));
        }
        return new Past(number, number == DEAD ? "Wilhelmina W. Wolfeschlegel" : "Colonist " + number, number == DEAD, "", null,
                number == DEAD ? new MayorBook.Date(3, 28, 3) : null, lines);
    }

    /** The open book is given pasts of colonists who aren't there. */
    private void shelf() throws ReflectiveOperationException {
        Class<?> type = Class.forName("me.bytefox.hearthvalley.client.ChronicleShelf");
        var make = type.getDeclaredConstructor(MayorBook.Chronicle.class, Consumer.class);
        make.setAccessible(true);
        var arrived = type.getDeclaredMethod("arrived", ChronicleAnswer.class);
        arrived.setAccessible(true);
        Object[] made = new Object[1];
        made[0] = make.newInstance(new MayorBook.Chronicle(1, -1), (Consumer<ChronicleRequest>) asked -> {
            try {
                if (asked.what() == Ask.PAST) {
                    arrived.invoke(made[0], new ChronicleAnswer(asked, past(asked.number())));
                }
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
        BookDriver.set(BookDriver.of(minecraft, "state"), "chronicle", made[0]);
    }

    private void pictures(int width, int height, int scale) {
        openBook();
        then(() -> {
            BookDriver.screen(minecraft, width, height, scale);
            BookDriver.noMouse(minecraft);
            BookDriver.tab(minecraft, BookDriver.PEOPLE);
            try {
                MayorBookScreen.apply(new MayorBookContents(BigBook.of(BookDriver.contents(minecraft), BigBook.Scene.FULL)));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            BookDriver.tab(minecraft, BookDriver.PEOPLE);
        });
        steps.add(() -> true);
        then(this::shelf);
        // The one with the number 3 has a new taste, which is to be seen on the other side.
        then(() -> BookDriver.person(minecraft, 1));
        side(true);
        then(() -> BookDriver.call(minecraft, "past", int.class, 3));
        check("what is new isn't seen in the past", () -> fresh(2));
        side(false);
        check("it is on the page of now", () -> !fresh(2));
        for (int citizen = 0; citizen < 3; citizen++) {
            int who = citizen;
            then(() -> BookDriver.person(minecraft, who));
            if (who == 0) {
                steps.shot("now");
            }
            side(true);
            steps.shot(who == 0 ? "long" : who == 1 ? "nothing" : "new");
        }
        then(() -> BookDriver.person(minecraft, 0));
        side(true);
        then(() -> minecraft.screen.mouseScrolled(BookDriver.sheet(minecraft, "bodyX") + BookDriver.sheet(minecraft, "bodyWidth") - 20, minecraft.screen.height * 0.6, 0, -5));
        steps.shot("long-scrolled");
        then(() -> BookDriver.call(minecraft, "past", int.class, DEAD));
        check("one who died has the past alone", () -> BookDriver.shown(minecraft).isEmpty() && BookDriver.past(minecraft));
        steps.shot("dead");
        then(() -> BookDriver.call(minecraft, "past", int.class, 2));
        steps.shot("from-the-dead");
    }
}
