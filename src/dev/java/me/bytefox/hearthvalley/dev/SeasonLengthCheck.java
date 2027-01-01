package me.bytefox.hearthvalley.dev;

import java.util.List;
import java.util.function.IntSupplier;

import me.bytefox.hearthvalley.book.ChroniclePages.Season;
import me.bytefox.hearthvalley.book.ChroniclePages.State;
import me.bytefox.hearthvalley.book.ChroniclePages.Year;
import me.bytefox.hearthvalley.book.MayorBook;
import me.bytefox.hearthvalley.client.MayorBookScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;

/**
 * The Chronicle tab after an administrator gave the seasons another length in the server's own {@code calendar.json} and read
 * it again with {@code /hearthvalley reload} (HV-154). {@code lengths}: seasons of 12 days become 24 days long and then 12 again;
 * {@code after-restart}: the book says the same and has no star. Both need a world whose calendar is in its first year.
 */
final class SeasonLengthCheck {
    private final Minecraft minecraft = Minecraft.getInstance();
    private final Scenes steps = new Scenes(4, 60, () -> { });
    private final IntSupplier colonist;

    SeasonLengthCheck(IntSupplier colonist, boolean again) {
        this.colonist = colonist;
        if (again) {
            steps.scene("after-restart", this::afterRestart);
        } else {
            steps.scene("lengths", this::lengths);
        }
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
        then(() -> minecraft.player.connection.sendCommand(words.replace("ID", Integer.toString(colonist.getAsInt()))));
        steps.add(() -> true);
    }

    private void length(int days) {
        then(() -> minecraft.player.connection.sendChat(LiveRuns.SEASON_DAYS + days));
        steps.add(() -> true);
        command("hearthvalley reload");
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

    private void openChronicle() {
        then(() -> minecraft.setScreen(null));
        steps.add(() -> colonist.getAsInt() >= 0);
        then(() -> minecraft.gameMode.useItem(minecraft.player, InteractionHand.MAIN_HAND));
        steps.add(() -> minecraft.screen instanceof MayorBookScreen);
        steps.add(() -> true);
    }

    private void open() {
        then(() -> BookDriver.tab(minecraft, BookDriver.CHRONICLE));
        steps.add(() -> (int) BookDriver.of(minecraft, "season") >= 0);
        steps.add(() -> true);
    }

    private void turnTo(int year, int season) {
        then(() -> BookDriver.call(minecraft, "turnTo", int.class, year));
        steps.add(() -> year(year) != null);
        then(() -> BookDriver.call(minecraft, "pick", int.class, season));
        steps.add(() -> true);
    }

    /** The page the server sent; 0 for the year it is. */
    private Year year(int year) throws ReflectiveOperationException {
        Object shelf = BookDriver.of(minecraft, "shelf");
        var method = shelf.getClass().getDeclaredMethod("year", int.class);
        method.setAccessible(true);
        return (Year) method.invoke(shelf, year);
    }

    private Season season(int year, int season) throws ReflectiveOperationException {
        return year(year).seasons().get(season);
    }

    private int unread() throws ReflectiveOperationException {
        return BookDriver.contents(minecraft).chronicle().unread();
    }

    private void today(int day, int season, int year) {
        check("today is day " + day + " of season " + season + ", year " + year, () -> {
            MayorBook.Date today = year(0).today();
            LiveRunsClient.report("today {}", today);
            return today.equals(new MayorBook.Date(season, day, year));
        });
    }

    private void lengths() {
        length(12);
        command("hearthvalley calendar set spring 1");
        command("hvdebug chronicle add tournament ID");
        command("hearthvalley calendar set summer 1");
        command("hvdebug chronicle add died ID");
        command("hvdebug chronicle add fair ID");
        command("hearthvalley calendar set autumn 1");
        command("hearthvalley calendar set autumn 7");
        openChronicle();
        check("summer's end is new", () -> unread() == 1);
        open();
        today(7, 2, 1);
        turnTo(1, 1);
        check("summer has one end", () -> season(1, 1).state() == State.OVER && season(1, 1).end().size() == 1);
        steps.shot("before");

        // The 31st day is the 7th of summer now.
        length(24);
        openChronicle();
        check("nothing is new by the change alone", () -> unread() < 0);
        open();
        today(7, 1, 1);
        turnTo(1, 1);
        check("summer kept its end while it goes on again", () -> season(1, 1).state() == State.NOW && season(1, 1).end().size() == 1
                && season(1, 1).lines().size() == 2);
        steps.shot("longer-going-on-again");
        command("hearthvalley calendar set summer 8");
        openChronicle();
        check("the autumn that broke off has an end, and it is new", () -> unread() == 2);
        open();
        steps.shot("longer-star");
        turnTo(1, 2);
        check("autumn is over", () -> season(1, 2).state() == State.OVER && season(1, 2).end().size() == 1);
        steps.shot("longer-broken-off");
        command("hvdebug chronicle add tournament ID");
        command("hearthvalley calendar set autumn 1");
        openChronicle();
        check("summer's second end is new", () -> unread() == 1);
        open();
        turnTo(1, 1);
        check("summer has both ends", () -> season(1, 1).state() == State.OVER && season(1, 1).end().size() == 2
                && season(1, 1).lines().size() == 3);
        for (int[] screen : new int[][] {{960, 540}, {640, 480}}) {
            then(() -> BookDriver.screen(minecraft, screen[0], screen[1], 2));
            steps.shot(screen[0] == 960 ? "both-ends" : "both-ends-narrow");
            then(() -> BookDriver.scroll(minecraft, "page"));
            steps.shot(screen[0] == 960 ? "both-ends-scrolled" : "both-ends-narrow-scrolled");
        }
        then(() -> BookDriver.screen(minecraft, 960, 540, 2));

        // The 49th day is the 1st of the second spring now; the first year's winter never was.
        length(12);
        command("hearthvalley calendar set spring 2");
        openChronicle();
        check("the autumn that broke off again is new", () -> unread() == 2);
        open();
        today(2, 0, 2);
        command("hvdebug chronicle add fair ID");
        turnTo(1, 3);
        check("nobody lived through winter", () -> season(1, 3).state() == State.AHEAD && season(1, 3).end().isEmpty());
        turnTo(1, 2);
        steps.shot("shorter-no-winter");

        // And the 50th is the 2nd of the first autumn: the second year has a page already.
        length(24);
        openChronicle();
        open();
        today(2, 2, 1);
        check("there is a year after this one", () -> year(0).last() == 2);
        steps.shot("year-after");
        turnTo(2, 0);
        check("what was written in it is there", () -> !season(2, 0).lines().isEmpty());
        steps.shot("year-after-open");
        command("hearthvalley calendar set autumn 3");
        openChronicle();
        check("the second spring that broke off is new", () -> unread() == 4);
        open();
        steps.shot("star-after");
        turnTo(2, 0);
        openChronicle();
        check("read, it has no star", () -> unread() < 0);
        command("hvdebug chronicle 1 2");
        command("hearthvalley chronicle 1");
        steps.add(() -> true);
        then(() -> steps.chat().forEach(line -> LiveRunsClient.report("chat: {}", line.replace('\n', '|'))));
    }

    private void afterRestart() {
        openChronicle();
        check("nothing is new after a restart", () -> unread() < 0);
        open();
        today(3, 2, 1);
        check("every end is where it was", () -> List.of(1, 2, 2, 0).equals(year(1).seasons().stream().map(one -> one.end().size()).toList()));
        turnTo(1, 1);
        steps.shot("both-ends");
        turnTo(2, 0);
        check("so is the second year", () -> season(2, 0).state() == State.OVER && season(2, 0).end().size() == 1);
    }
}
