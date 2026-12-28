package me.bytefox.hearthvalley.dev;

import java.util.List;

import com.ldtteam.blockui.BOScreen;
import com.ldtteam.blockui.Pane;
import com.ldtteam.blockui.controls.Button;
import com.minecolonies.api.colony.ICitizenDataView;
import com.minecolonies.api.colony.IColonyManager;
import com.minecolonies.api.colony.IColonyView;
import com.minecolonies.api.colony.permissions.Action;
import com.minecolonies.core.client.gui.WindowInteraction;
import com.minecolonies.core.network.messages.server.colony.TownHallRenameMessage;
import me.bytefox.hearthvalley.book.MayorBookItem;
import me.bytefox.hearthvalley.bubbles.SpeechBubbles;
import me.bytefox.hearthvalley.client.ClientSettings;
import me.bytefox.hearthvalley.client.MayorBookScreen;
import me.bytefox.hearthvalley.client.TalkMenuScreen;
import me.bytefox.hearthvalley.network.TalkMenuChoice;
import me.bytefox.hearthvalley.requests.WindowEntry;
import me.bytefox.hearthvalley.requests.WindowEntry.Mark;
import me.bytefox.hearthvalley.requests.window.RequestInteraction;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * A colonist's request as the players see it: the marks over the head, MineColonies' window clicked through with the
 * mouse from the offer to the thanks, beside MineColonies' own marks and the talk menu, after a restart, and for two.
 */
final class RequestCheck {
    private static final int LONG = 3000;
    /** An answer's button is 129 wide: one line within this leaves its torn edges clear on both sides. */
    private static final int ANSWER = 100;

    private final Minecraft minecraft = Minecraft.getInstance();
    private final int colonyId;
    private final int citizenId;
    /** Who stands on the left of the one in the middle, and on the right. */
    static List<Integer> others = List.of();
    /** Whom the steps are about now. */
    private int at;
    private final Scenes steps;
    private final boolean owner = minecraft.getUser().getName().equals(PairSetup.OWNER);
    private String scene;
    private int places;
    private String seen;

    RequestCheck(int colonyId, int citizenId) {
        this.colonyId = colonyId;
        this.citizenId = citizenId;
        at = citizenId;
        steps = new Scenes(10, 40, () -> { });
        switch (LiveRuns.run()) {
            case "request" -> {
                scene("icon", this::icon);
                scene("window", this::window);
                scene("bring", this::bring);
                scene("drop", this::drop);
                scene("debug", this::debug);
                scene("beside", this::beside);
                scene("status", this::status);
                scene("talk", this::talk);
                scene("keep", this::keep);
            }
            // On its own: whoever was let down asks for nothing after it.
            case "request-reproach" -> scene("reproach", this::reproach);
            case "request-again" -> {
                scene("kept", this::kept);
                scene("failed", this::failed);
            }
            case "favours" -> {
                scene("visit", this::visit);
                scene("menu", this::menu);
                scene("reconcile", this::reconcile);
                scene("friend-asks", this::friendAsks);
                scene("morning", this::morning);
                scene("keep-try", this::keepTry);
            }
            case "favours-again" -> {
                scene("kept-try", this::keptTry);
                scene("mistakes", this::mistakes);
            }
            case "carry" -> {
                scene("one", this::one);
                scene("three", this::three);
                scene("back", this::back);
                scene("full", this::full);
                scene("fetch", this::fetch);
                scene("nether", this::nether);
                scene("keep-carrying", this::keepCarrying);
            }
            case "carry-again" -> {
                scene("still-carried", this::stillCarried);
                scene("lost", this::lost);
            }
            case "hunt" -> {
                scene("kill", this::kill);
                scene("whose", this::whose);
                scene("spoils", this::spoils);
                scene("peaceful", this::peaceful);
                scene("keep-hunting", this::keepHunting);
            }
            case "hunt-again" -> {
                scene("still-hunted", this::stillHunted);
                scene("hunt-failed", this::huntFailed);
            }
            default -> {
                scene("both", this::both);
                scene("race", this::race);
                scene("friend", this::friend);
                scene("second", this::second);
                scene("together", this::together);
                scene("visited", this::visited);
                scene("carried", this::carriedByOwner);
                scene("fetched", this::fetched);
                scene("reconciled", this::reconciled);
            }
        }
    }

    boolean tick() {
        return steps.tick();
    }

    private void scene(String name, Runnable plays) {
        steps.scene(name, () -> {
            scene = name;
            places = 0;
            to(0);
            ask("theirs off");
            ask("status none");
            if (LiveRuns.run().equals("request") || LiveRuns.run().equals("request-again")) {
                // A reward may be food, and with food in the hand a click feeds the colonist.
                ask("run item replace entity @s weapon.mainhand with minecraft:air");
            }
            look();
            plays.run();
        });
    }

    // What the player does and sees

    /** Asks the server; of two games only the owner's does. */
    private void ask(String what) {
        steps.add(() -> {
            if (owner) {
                minecraft.player.connection.sendChat(RequestSetup.ASK + what);
            }
            return true;
        });
    }

    private void look() {
        steps.add(() -> {
            minecraft.player.setYRot(0);
            minecraft.player.setXRot(-8);
            return true;
        });
    }

    /** The next steps are about the colonist in the middle (0), on the left (1) or on the right (2). */
    private void to(int which) {
        steps.add(() -> {
            at = which == 0 ? citizenId : others.get(which - 1);
            return true;
        });
    }

    private ICitizenDataView view() {
        var colony = IColonyManager.getInstance().getColonyView(colonyId, minecraft.level.dimension());
        return colony == null ? null : colony.getCitizen(at);
    }

    /** The colonist's request as this game has it; null without one. */
    private RequestInteraction request() {
        ICitizenDataView view = view();
        return view == null ? null : (RequestInteraction) view.getOrderedInteractions().stream()
                .filter(one -> one instanceof RequestInteraction).findFirst().orElse(null);
    }

    /** What this game's player sees of it; null for nothing. */
    private WindowEntry entry() {
        return request() == null ? null : request().entry();
    }

    /** What they were saying is off the picture: a bubble covers the mark. */
    private void quiet() {
        steps.add(() -> {
            BubbleCheck.bubbles().clear();
            return true;
        });
    }

    private void until(Mark mark) {
        steps.add(() -> entry() != null && entry().mark() == mark);
    }

    private void nothing() {
        steps.add(() -> entry() == null);
    }

    /** The mark over the head: the end of its texture's name, or none. */
    private void mark(String expected) {
        String scene = this.scene;
        steps.add(() -> {
            ICitizenDataView view = view();
            String mark = view.hasVisibleStatus() && view.getStatusIcon() != null ? view.getStatusIcon().getPath() : "none";
            // A trouble of the colonist's own can stand in front of ours for a while: the log tells which.
            if (!mark.equals(seen)) {
                LiveRunsClient.report("{}: the mark is {}, {} is awaited", scene, mark, expected);
                seen = mark;
            }
            if (!mark.contains(expected)) {
                return false;
            }
            seen = null;
            return true;
        });
    }

    private void click(boolean shift) {
        steps.add(() -> {
            minecraft.player.input.shiftKeyDown = shift;
            minecraft.gameMode.interact(minecraft.player, minecraft.level.getEntity(view().getEntityId()), InteractionHand.MAIN_HAND);
            minecraft.player.input.shiftKeyDown = false;
            return true;
        });
    }

    /** MineColonies writes the words into its window as it opens, so each language opens one of its own; the English one stays. */
    private void window(int answers, String shot) {
        for (String language : List.of("ru_ru", "en_us")) {
            steps.add(() -> {
                minecraft.setScreen(null);
                Scenes.language(minecraft, language);
                return true;
            });
            click(false);
            opened(answers);
            fits(language);
            // Drawn at least once.
            steps.add(() -> true);
            steps.snap(shot + "-" + language.substring(0, 2));
        }
    }

    /** Our answers fit their buttons in one line, measured with the game's own font. */
    private void fits(String language) {
        steps.add(() -> {
            for (Component answer : request(open()).getPossibleResponses()) {
                int width = minecraft.font.width(answer);
                LiveRunsClient.report("answer {} {}: {} px, {} letters", language, answer.getString(), width, answer.getString().length());
                if (width > ANSWER) {
                    throw new IllegalStateException("wider than " + ANSWER + ": " + answer.getString());
                }
            }
            return true;
        });
    }

    private void close() {
        steps.add(() -> {
            minecraft.setScreen(null);
            return true;
        });
    }

    private WindowInteraction open() {
        return minecraft.screen instanceof BOScreen screen && screen.getWindow() instanceof WindowInteraction window ? window : null;
    }

    private void opened(int answers) {
        steps.add(() -> open() != null && open().findPaneByID("response_" + answers) != null && open().findPaneByID("response_" + (answers + 1)) == null);
    }

    /** A real click of the mouse in the middle of an answer. */
    private void answer(int number) {
        steps.add(() -> {
            BOScreen screen = (BOScreen) minecraft.screen;
            Button button = screen.getWindow().findPaneOfTypeByID("response_" + number, Button.class);
            press(screen, button);
            return true;
        });
    }

    /** A real click on the cross in the corner. */
    private void cross() {
        steps.add(() -> {
            BOScreen screen = (BOScreen) minecraft.screen;
            press(screen, screen.getWindow().findPaneByID("cancel"));
            return true;
        });
        steps.add(() -> open() == null);
    }

    private static void press(BOScreen screen, Pane pane) throws ReflectiveOperationException {
        double x = pane.getWidth() / 2.0;
        double y = pane.getHeight() / 2.0;
        for (Pane at = pane; at != null && at != screen.getWindow(); at = at.getParent()) {
            x += at.getX();
            y += at.getY();
        }
        double scale = screen.getRenderScale();
        screen.mouseClicked((of(screen, "x") + x * scale) / screen.getVanillaGuiScale(), (of(screen, "y") + y * scale) / screen.getVanillaGuiScale(), 0);
    }

    private static double of(BOScreen screen, String field) throws ReflectiveOperationException {
        var found = BOScreen.class.getDeclaredField(field);
        found.setAccessible(true);
        return found.getDouble(screen);
    }

    /** The colonist's words in the window: the end of the line's key. */
    private void says(String line) {
        steps.add(() -> open() != null && request(open()).getInquiry(minecraft.player).toString().contains("hearthvalley.line.request." + line + "."));
    }

    /** The one the window has: MineColonies makes another of each when the colonist's news come. */
    private static RequestInteraction request(WindowInteraction window) throws ReflectiveOperationException {
        var field = WindowInteraction.class.getDeclaredField("interactions");
        field.setAccessible(true);
        return (RequestInteraction) ((List<?>) field.get(window)).stream().filter(RequestInteraction.class::isInstance).findFirst().orElseThrow();
    }

    private void lanterns(int count) {
        steps.add(() -> minecraft.player.getInventory().countItem(Items.LANTERN) == count);
    }

    private void told(String words) {
        steps.add(() -> chat().stream().anyMatch(line -> line.contains(words)));
    }

    private List<String> chat() {
        return steps.chat();
    }

    private void clearChat() {
        steps.add(() -> {
            minecraft.gui.getChat().clearMessages(false);
            return true;
        });
    }

    // One player

    private void icon() {
        ask("new");
        until(Mark.OFFER);
        mark("queststart");
        clearChat();
        steps.shot("1-offer");
        ask("take");
        until(Mark.TAKEN);
        mark("opentask");
        clearChat();
        steps.shot("2-taken");
        ask("done");
        until(Mark.READY);
        mark("nexttask");
        clearChat();
        steps.shot("3-done");
    }

    /** Taken in the window; done elsewhere, it is handed in as the thanks are read, and the cross loses nothing. */
    private void window() {
        ask("new");
        until(Mark.OFFER);
        window(2, "1-offer");
        says("offer");
        answer(1);
        says("agreed");
        opened(1);
        steps.add(() -> true);
        steps.snap("2-agreed");
        answer(1);
        steps.add(() -> open() == null);
        close();
        until(Mark.TAKEN);
        window(2, "3-taken");
        says("remind");
        answer(1);
        steps.add(() -> open() == null);
        close();
        ask("done");
        until(Mark.READY);
        click(false);
        opened(1);
        says("thanks");
        steps.add(() -> true);
        steps.snap("4-thanks");
        cross();
        nothing();
        mark("none");
    }

    /** The "?" turns as the lanterns come and go, and they change hands in the window. */
    private void bring() {
        ask("new");
        until(Mark.OFFER);
        ask("take");
        until(Mark.TAKEN);
        ask("lanterns 5");
        until(Mark.READY);
        ask("lanterns 1");
        until(Mark.TAKEN);
        ask("lanterns 5");
        until(Mark.READY);
        window(2, "1-ready");
        says("ready");
        answer(1);
        says("thanks");
        opened(1);
        steps.add(() -> true);
        steps.snap("2-thanks");
        lanterns(3);
        answer(1);
        steps.add(() -> open() == null);
        close();
        nothing();
        ask("lanterns 0");
    }

    private void drop() {
        ask("new");
        until(Mark.OFFER);
        ask("take");
        until(Mark.TAKEN);
        window(2, "1-taken");
        answer(2);
        says("drop.ask");
        opened(2);
        steps.add(() -> true);
        steps.snap("2-sure");
        answer(2);
        steps.add(() -> open() == null);
        close();
        until(Mark.TAKEN);
        click(false);
        opened(2);
        answer(2);
        says("drop.ask");
        opened(2);
        answer(1);
        says("drop.done");
        opened(1);
        close();
        nothing();
        ask("new");
        until(Mark.OFFER);
        click(false);
        opened(2);
        answer(2);
        says("declined");
        close();
        nothing();
    }

    /** The commands say where a request is. */
    private void debug() {
        ask("new");
        told("easy practice, free");
        ask("take");
        told("taken, " + minecraft.getUser().getName() + ", 3 days left");
        ask("done");
        told("easy practice, done");
        ask("handin");
        told("easy practice, handed_in");
        ask("new");
        ask("take");
        ask("giveup");
        told("closed (given_up)");
        ask("take");
        told("asks for nothing");
        steps.shot("1-chat");
        nothing();
    }

    /** MineColonies' own trouble goes first, ours after it in the same window; as chitchat ours would be left out. */
    private void beside() {
        ask("new");
        until(Mark.OFFER);
        ask("theirs on");
        steps.add(() -> view().getOrderedInteractions().size() > 1 && view().hasBlockingInteractions());
        mark("blocking");
        clearChat();
        steps.shot("1-marks");
        window(4, "2-theirs-first");
        answer(1);
        opened(2);
        steps.add(() -> true);
        steps.snap("3-then-ours");
        close();
        ask("theirs off");
    }

    private void status() {
        ask("new");
        until(Mark.OFFER);
        mark("queststart");
        ask("status eat");
        mark("hungry");
        clearChat();
        steps.shot("1-hungry");
        ask("status rain");
        mark("bad_weather");
        steps.shot("2-rain");
        ask("status rest");
        mark("house_big");
        steps.shot("3-rest");
        // A line over the head goes above both.
        steps.add(() -> {
            SpeechBubbles.say(view().getEntityId(), Component.literal("A quiet day. I could do with a hand, though."));
            return true;
        });
        steps.shot("4-rest-bubble");
        look();
        click(false);
        opened(2);
        close();
        ask("status none");
        mark("queststart");
        steps.add(() -> {
            SpeechBubbles.clear();
            return true;
        });
        steps.shot("5-once");
        steps.add(() -> {
            SpeechBubbles.say(view().getEntityId(), Component.literal("A quiet day. I could do with a hand, though."));
            return true;
        });
        steps.shot("6-once-bubble");
    }

    private void talk() {
        ask("new");
        until(Mark.OFFER);
        steps.add(() -> {
            ClientSettings.SWAP_TALK_CLICK.set(false);
            return true;
        });
        click(true);
        steps.add(() -> minecraft.screen instanceof TalkMenuScreen);
        steps.shot("1-menu");
        close();
        click(false);
        opened(2);
        close();
        steps.add(() -> {
            ClientSettings.SWAP_TALK_CLICK.set(true);
            return true;
        });
        click(false);
        steps.add(() -> minecraft.screen instanceof TalkMenuScreen);
        close();
        click(true);
        opened(2);
        close();
        steps.add(() -> {
            ClientSettings.SWAP_TALK_CLICK.set(false);
            return true;
        });
    }

    private void keep() {
        ask("new");
        until(Mark.OFFER);
        ask("take");
        until(Mark.TAKEN);
        window(2, "1-taken");
        close();
    }

    private void kept() {
        until(Mark.TAKEN);
        steps.add(() -> entry().to().equals(List.of(minecraft.player.getUUID())));
        mark("opentask");
        clearChat();
        steps.shot("1-mark");
        window(2, "2-window");
        says("remind");
        answer(1);
        close();
    }

    /** The reproach for a failed request beside a trouble of MineColonies' own: it comes right after theirs, and alone it has no mark. */
    private void reproach() {
        ask("theirs on");
        mark("blocking");
        quiet();
        steps.snap("0-their-mark-before");
        ask("theirs off");
        mark("none");
        ask("new");
        until(Mark.OFFER);
        ask("take");
        until(Mark.TAKEN);
        ask("fail");
        until(Mark.NONE);
        mark("none");
        quiet();
        clearChat();
        steps.snap("1-no-mark");
        ask("theirs on");
        steps.add(() -> view().getOrderedInteractions().size() > 1 && view().hasBlockingInteractions());
        mark("blocking");
        quiet();
        clearChat();
        steps.snap("2-the-same-mark");
        window(4, "2-theirs-first");
        answer(1);
        opened(1);
        says("failed");
        steps.add(() -> true);
        steps.snap("3-reproach");
        answer(1);
        steps.add(() -> open() == null);
        ask("theirs off");
        close();
    }

    /** Last of all: the colonist asks this player for nothing after it. */
    private void failed() {
        ask("new");
        until(Mark.OFFER);
        ask("take");
        until(Mark.TAKEN);
        ask("fail");
        until(Mark.NONE);
        mark("none");
        click(false);
        opened(1);
        says("failed");
        steps.add(() -> true);
        steps.snap("1-failed");
        answer(1);
        steps.add(() -> open() == null);
        close();
        nothing();
        ask("give");
        told("easy practice, free");
        // The next is for the others.
        for (int i = 0; i < 6; i++) {
            steps.add(() -> true);
        }
        steps.add(() -> request() != null && entry() == null);
    }

    // The real ones: to check on somebody, to help two make up

    /** Asked in the window, seen by the one it is about in theirs, thanked for by the author. */
    private void visit() {
        tomorrow();
        ask("favour check_on");
        until(Mark.OFFER);
        window(2, "1-offer");
        says("offer.check_on");
        steps.add(() -> request(open()).getInquiry(minecraft.player).getString().contains(name(1)));
        answer(1);
        says("agreed.check_on");
        close();
        to(1);
        until(Mark.TAKEN);
        mark("opentask");
        clearChat();
        steps.shot("2-marks");
        // Seen once it is done: one language, as nothing is left to open again.
        click(false);
        opened(1);
        says("met.check_on");
        steps.add(() -> true);
        steps.snap("3-met");
        answer(1);
        steps.add(() -> open() == null);
        close();
        nothing();
        to(0);
        until(Mark.READY);
        click(false);
        opened(1);
        says("thanks.check_on");
        steps.add(() -> true);
        steps.snap("4-thanks");
        cross();
        nothing();
    }

    /** The mod's own menu does as well. */
    private void menu() {
        tomorrow();
        ask("favour check_on");
        until(Mark.OFFER);
        ask("take");
        to(1);
        until(Mark.TAKEN);
        click(true);
        steps.add(() -> minecraft.screen instanceof TalkMenuScreen);
        steps.add(() -> {
            PacketDistributor.sendToServer(new TalkMenuChoice(colonyId, at, "how"));
            return true;
        });
        nothing();
        close();
        to(0);
        until(Mark.READY);
    }

    /** One wrong word, a day's wait, the right one; the author is the last, and thanks at once. */
    private void reconcile() {
        ask("favour reconcile");
        until(Mark.OFFER);
        window(2, "1-offer");
        says("offer.reconcile");
        answer(1);
        says("agreed.reconcile");
        close();
        to(1);
        until(Mark.TAKEN);
        mark("opentask");
        window(3, "2-start");
        says("reconcile.start");
        answer(3);
        says("reconcile.wrong.plain");
        opened(1);
        fits("en_us");
        steps.add(() -> true);
        steps.snap("3-wrong");
        answer(1);
        steps.add(() -> open() == null);
        close();
        nothing();
        clearChat();
        ask("list");
        told("tomorrow, 1 mistakes of 3");
        tomorrow();
        until(Mark.TAKEN);
        window(2, "4-again");
        says("reconcile.again");
        answer(1);
        says("reconcile.right");
        opened(1);
        steps.add(() -> true);
        steps.snap("5-right");
        answer(1);
        close();
        nothing();
        to(0);
        until(Mark.TAKEN);
        window(4, "6-author");
        says("reconcile.start");
        answer(2);
        says("thanks.reconcile");
        opened(1);
        steps.add(() -> true);
        steps.snap("7-thanks");
        answer(1);
        steps.add(() -> open() == null);
        close();
        nothing();
        clearChat();
        ask("bond");
        told(": -20");
    }

    /** Last of all: the colonist asks this player for nothing after it. */
    private void mistakes() {
        ask("favour reconcile");
        until(Mark.OFFER);
        ask("take");
        until(Mark.TAKEN);
        click(false);
        opened(4);
        answer(1);
        says("reconcile.wrong.calm");
        close();
        to(1);
        until(Mark.TAKEN);
        click(false);
        opened(3);
        answer(2);
        says("reconcile.wrong.joke");
        close();
        tomorrow();
        until(Mark.TAKEN);
        steps.add(() -> {
            Scenes.language(minecraft, "ru_ru");
            return true;
        });
        click(false);
        opened(2);
        answer(2);
        says("reconcile.last");
        opened(1);
        steps.add(() -> true);
        steps.snap("1-third-ru");
        steps.add(() -> {
            Scenes.language(minecraft, "en_us");
            return true;
        });
        close();
        nothing();
        to(0);
        until(Mark.NONE);
        click(false);
        opened(1);
        says("failed");
        close();
        nothing();
    }

    /** Somebody else's quarrel: two names in the window, two marks to see. */
    private void friendAsks() {
        ask("favour friend");
        until(Mark.OFFER);
        window(2, "1-offer");
        says("offer.reconcile.friend");
        close();
        ask("take");
        until(Mark.TAKEN);
        window(2, "2-taken");
        close();
        clearChat();
        steps.shot("3-marks");
        to(1);
        until(Mark.TAKEN);
        click(false);
        opened(3);
        answer(1);
        says("reconcile.right");
        close();
        to(2);
        until(Mark.TAKEN);
        click(false);
        opened(3);
        answer(3);
        says("reconcile.right");
        close();
        to(0);
        until(Mark.READY);
        click(false);
        says("thanks.reconcile");
        close();
    }

    /** Nobody gives a command: a minute in the colony, a new day, and somebody asks. */
    private void morning() {
        ask("clear");
        int[] since = {0};
        steps.add(() -> {
            since[0] = minecraft.player.tickCount;
            return true;
        });
        for (int day = 0; day < 3; day++) {
            minute();
            ask("tomorrow");
        }
        minute();
        steps.add(() -> {
            var offers = IColonyManager.getInstance().getColonyView(colonyId, minecraft.level.dimension()).getCitizens().values().stream()
                    .flatMap(citizen -> citizen.getOrderedInteractions().stream().filter(RequestInteraction.class::isInstance)
                            .map(one -> ((RequestInteraction) one).entry()).filter(entry -> entry != null && entry.mark() == Mark.OFFER)
                            .map(entry -> citizen.getName() + ": " + entry.words().getString() + " " + entry.need().map(need -> need.words().getString()).orElse("")))
                    .toList();
            LiveRunsClient.report("asked by themselves: {}", offers);
            return !offers.isEmpty();
        });
        clearChat();
        ask("list");
        steps.add(() -> !chat().isEmpty());
        steps.shot("1-list");
    }

    /** More of the server's time than a player needs in the colony for the day to count. */
    private void minute() {
        long[] from = {-1};
        steps.add(() -> {
            from[0] = from[0] < 0 ? minecraft.level.getGameTime() : from[0];
            return true;
        });
        for (int i = 0; i < 4; i++) {
            int part = i + 1;
            steps.add(() -> minecraft.level.getGameTime() - from[0] >= part * 330L);
        }
    }

    private void keepTry() {
        ask("favour reconcile");
        until(Mark.OFFER);
        ask("take");
        to(1);
        until(Mark.TAKEN);
        click(false);
        opened(3);
        answer(2);
        says("reconcile.wrong.joke");
        close();
        nothing();
    }

    /** What went wrong before the restart is closed after it, and only the next day brings another try. */
    private void keptTry() {
        until(Mark.TAKEN);
        clearChat();
        ask("list");
        told("tomorrow, 1 mistakes of 3");
        to(1);
        nothing();
        tomorrow();
        until(Mark.TAKEN);
        window(2, "1-again");
        says("reconcile.again");
        answer(1);
        says("reconcile.right");
        close();
    }

    // Take this to them, bring me that

    private int carried() {
        ItemStack icon = request().entry().need().orElseThrow().icon();
        return minecraft.player.getInventory().countItem(icon.getItem());
    }

    /** One thing for the one on the left, from hand to hand. */
    private void one() {
        ask("errand deliver easy");
        until(Mark.OFFER);
        window(2, "1-offer");
        says("offer.deliver");
        steps.add(() -> entry().need().orElseThrow().words().getString().contains(name(1)) && carried() == 0);
        answer(1);
        says("agreed.deliver");
        close();
        until(Mark.TAKEN);
        steps.add(() -> carried() == entry().need().orElseThrow().icon().getCount());
        to(1);
        until(Mark.TAKEN);
        mark("opentask");
        clearChat();
        steps.shot("2-marks");
        window(1, "3-guess");
        says("deliver.guess");
        answer(1);
        says("deliver.received");
        opened(1);
        steps.add(() -> true);
        steps.snap("4-received");
        answer(1);
        steps.add(() -> open() == null);
        close();
        nothing();
        steps.add(() -> minecraft.player.getInventory().items.stream().allMatch(ItemStack::isEmpty));
        to(0);
        until(Mark.READY);
        book("5-done-in-the-book");
        click(false);
        opened(1);
        says("thanks.deliver");
        steps.add(() -> true);
        steps.snap("6-thanks");
        cross();
        nothing();
    }

    /** Three names and a thing in the window, and fewer names once somebody has theirs. */
    private void three() {
        ask("errand deliver medium");
        until(Mark.OFFER);
        window(2, "1-offer");
        answer(1);
        says("agreed.deliver");
        close();
        for (int which = 1; which <= 2; which++) {
            to(which);
            until(Mark.TAKEN);
            click(false);
            opened(1);
            answer(1);
            says("deliver.received");
            close();
            nothing();
            if (which == 1) {
                to(0);
                window(2, "2-two-left");
                says("remind.deliver");
                close();
            }
        }
        ask("third");
        to(0);
        until(Mark.READY);
    }

    private void back() {
        ask("errand deliver easy");
        until(Mark.OFFER);
        ask("take");
        until(Mark.TAKEN);
        click(false);
        opened(2);
        answer(2);
        says("drop.return");
        opened(2);
        steps.add(() -> true);
        steps.snap("1-return");
        answer(1);
        says("drop.done");
        close();
        nothing();
        steps.add(() -> minecraft.player.getInventory().items.stream().allMatch(ItemStack::isEmpty));
    }

    private void full() {
        ask("errand deliver medium");
        until(Mark.OFFER);
        ask("full");
        steps.add(() -> minecraft.player.getInventory().countItem(Items.DIRT) == 2304);
        click(false);
        opened(2);
        answer(1);
        says("no_room");
        steps.add(() -> true);
        steps.snap("1-no-room");
        close();
        until(Mark.OFFER);
        steps.add(() -> carried() == 0);
        ask("things 0");
    }

    /** Whatever is asked for: not enough of it, then all, and it changes hands. */
    private void fetch() {
        ask("errand bring medium");
        until(Mark.OFFER);
        window(2, "1-offer");
        says("offer.bring");
        answer(1);
        says("agreed.bring");
        close();
        until(Mark.TAKEN);
        clearChat();
        ask("list");
        told("0 of ");
        ask("things all");
        until(Mark.READY);
        window(2, "2-ready");
        says("ready.bring");
        ItemStack[] asked = {ItemStack.EMPTY};
        steps.add(() -> {
            asked[0] = entry().need().orElseThrow().icon();
            return true;
        });
        answer(1);
        says("thanks.bring");
        steps.add(() -> true);
        steps.snap("3-thanks");
        close();
        nothing();
        // The reward has come, but not of the same thing.
        steps.add(() -> minecraft.player.getInventory().countItem(asked[0].getItem()) == 0);
    }

    /** The game's own advancement tells who has been there. */
    private void nether() {
        clearChat();
        ask("nether");
        told("nether false true false");
    }

    private void keepCarrying() {
        ask("errand deliver medium");
        until(Mark.OFFER);
        ask("take");
        to(1);
        until(Mark.TAKEN);
        click(false);
        opened(1);
        answer(1);
        says("deliver.received");
        close();
        nothing();
    }

    private void stillCarried() {
        until(Mark.TAKEN);
        to(1);
        nothing();
        to(2);
        until(Mark.TAKEN);
        click(false);
        opened(1);
        answer(1);
        says("deliver.received");
        close();
        ask("third");
        to(0);
        until(Mark.READY);
        click(false);
        says("thanks.deliver");
        close();
        nothing();
    }

    /** Last of all: the colonist asks this player for nothing after it. */
    private void lost() {
        ask("errand deliver easy");
        until(Mark.OFFER);
        ask("take");
        until(Mark.TAKEN);
        to(1);
        until(Mark.TAKEN);
        ask("things 0");
        nothing();
        to(0);
        window(2, "1-lost");
        answer(2);
        says("drop.ask");
        opened(2);
        answer(1);
        says("drop.lost");
        opened(1);
        steps.add(() -> true);
        steps.snap("2-failed");
        close();
        nothing();
    }

    // The hunt

    /** From the offer to the thanks, the monsters struck by the player's own hand. */
    private void kill() {
        ask("hunt zombie");
        until(Mark.OFFER);
        window(2, "1-offer");
        says("offer.hunt");
        steps.add(() -> entry().need().orElseThrow().count() == 10);
        answer(1);
        says("agreed.hunt");
        opened(1);
        steps.add(() -> true);
        steps.snap("2-agreed");
        close();
        until(Mark.TAKEN);
        mark("opentask");
        ask("run hvdebug request kill " + citizenId + " 7");
        killed(7);
        for (int number = 8; number <= 9; number++) {
            strike();
            killed(number);
        }
        window(2, "3-taken");
        says("remind.hunt");
        close();
        book("4-book");
        strike();
        until(Mark.READY);
        mark("nexttask");
        clearChat();
        steps.shot("5-done");
        click(false);
        opened(1);
        says("thanks.hunt");
        steps.add(() -> true);
        steps.snap("6-thanks");
        cross();
        nothing();
    }

    private void strike() {
        ask("prey hand");
        strikes();
    }

    private void strikes() {
        Husk[] prey = {null};
        steps.add(() -> {
            prey[0] = husks().stream().findFirst().orElse(null);
            return prey[0] != null;
        });
        steps.add(() -> {
            minecraft.gameMode.attack(minecraft.player, prey[0]);
            return true;
        });
        gone();
    }

    private List<Husk> husks() {
        return minecraft.level.getEntitiesOfClass(Husk.class, minecraft.player.getBoundingBox().inflate(6), Husk::isAlive);
    }

    private void gone() {
        steps.add(() -> husks().isEmpty());
    }

    private void killed(int count) {
        clearChat();
        ask("list");
        told(count + " of 10 killed");
    }

    /** What of the real game's deaths counts: an arrow and a fire after a blow do, a trap, a fire alone and lava don't. */
    private void whose() {
        ask("hunt zombie");
        until(Mark.OFFER);
        ask("take");
        until(Mark.TAKEN);
        int count = 0;
        for (String how : List.of("trap", "fire", "lava", "arrow", "burn")) {
            ask("prey " + how);
            // It comes with the server's next word.
            for (int i = 0; i < 6; i++) {
                steps.add(() -> true);
            }
            gone();
            count += how.equals("arrow") || how.equals("burn") ? 1 : 0;
            killed(count);
        }
        steps.shot("1-chat");
    }

    private void spoils() {
        ask("hunt bone");
        until(Mark.OFFER);
        window(2, "1-offer");
        says("offer.hunt");
        answer(1);
        close();
        until(Mark.TAKEN);
        ask("things all");
        until(Mark.READY);
        window(2, "2-ready");
        says("ready.hunt");
        answer(1);
        says("thanks.hunt");
        steps.add(() -> true);
        steps.snap("3-thanks");
        close();
        nothing();
        steps.add(() -> minecraft.player.getInventory().countItem(Items.BONE) == 0);
    }

    /** No monsters: one taken is off without a word of blame, and nobody asks; then they are back, and the request isn't. */
    private void peaceful() {
        for (String[] off : new String[][] {{"difficulty peaceful", "difficulty easy"}, {"gamerule doMobSpawning false", "gamerule doMobSpawning true"}}) {
            ask("hunt zombie");
            until(Mark.OFFER);
            ask("take");
            until(Mark.TAKEN);
            ask("run " + off[0]);
            nothing();
            mark("none");
            clearChat();
            ask("run hvdebug request give " + citizenId + " hunt medium");
            told("can't ask for that now");
            if (off[0].startsWith("difficulty")) {
                book("1-book");
            }
            ask("run " + off[1]);
            for (int i = 0; i < 12; i++) {
                steps.add(() -> entry() == null);
            }
        }
    }

    private void keepHunting() {
        ask("hunt zombie");
        until(Mark.OFFER);
        ask("take");
        until(Mark.TAKEN);
        ask("run hvdebug request kill " + citizenId + " 3");
        strike();
        killed(4);
    }

    private void stillHunted() {
        until(Mark.TAKEN);
        mark("opentask");
        killed(4);
        strike();
        killed(5);
        window(2, "1-taken");
        says("remind.hunt");
        close();
        ask("run hvdebug request kill " + citizenId + " 5");
        until(Mark.READY);
        click(false);
        says("thanks.hunt");
        close();
        nothing();
    }

    /** Last of all: the colonist asks this player for nothing after it, and nobody asks for that monster. */
    private void huntFailed() {
        ask("hunt zombie");
        until(Mark.OFFER);
        ask("take");
        until(Mark.TAKEN);
        ask("fail");
        until(Mark.NONE);
        click(false);
        opened(1);
        says("failed");
        steps.add(() -> true);
        steps.snap("1-failed");
        close();
        nothing();
    }

    /** The page with the requests in the mayor's book, in both languages. */
    private void book(String shot) {
        close();
        ask("run item replace entity @s weapon.mainhand with hearthvalley:mayor_book");
        steps.add(() -> minecraft.player.getMainHandItem().is(MayorBookItem.BOOK.get()));
        steps.add(() -> {
            minecraft.gameMode.useItem(minecraft.player, InteractionHand.MAIN_HAND);
            return true;
        });
        steps.add(() -> minecraft.screen instanceof MayorBookScreen);
        steps.add(() -> true);
        steps.add(() -> {
            BookDriver.tab(minecraft, BookDriver.REQUESTS);
            return true;
        });
        steps.shot(shot);
        close();
        ask("run clear @s");
        steps.add(() -> minecraft.player.getMainHandItem().isEmpty());
    }

    private void tomorrow() {
        ask("tomorrow");
        // The mod looks for a new day every few seconds.
        long[] from = {-1};
        steps.add(() -> {
            from[0] = from[0] < 0 ? minecraft.level.getGameTime() : from[0];
            return minecraft.level.getGameTime() - from[0] >= 250;
        });
    }

    private String name(int which) {
        return IColonyManager.getInstance().getColonyView(colonyId, minecraft.level.dimension()).getCitizen(others.get(which - 1)).getName().replace(' ', '\u00a0');
    }

    // Two players

    private String who(String name) {
        return minecraft.getUser().getName().toLowerCase(java.util.Locale.ROOT) + "-" + name;
    }

    private void meet(String does) {
        String place = "request-" + scene + "-" + ++places;
        steps.add(() -> {
            minecraft.player.connection.sendChat(PairSetup.HERE + place + "|" + (owner ? does : "") + "|");
            return true;
        });
        int[] waited = {0};
        Scenes.Quick wait = () -> {
            if (++waited[0] > LONG) {
                throw new IllegalStateException("the other one never came to " + place);
            }
            return PairCheck.gone(place);
        };
        steps.add(wait);
    }

    /** Free, both see the "!"; the officer takes it, and the owner sees neither the mark nor the request in the window. */
    private void both() {
        meet("stand");
        look();
        meet("officer");
        meet("request new");
        until(Mark.OFFER);
        mark("queststart");
        clearChat();
        steps.shot(who("1-free"));
        meet("");
        if (!owner) {
            click(false);
            opened(2);
            answer(1);
        }
        if (!owner) {
            says("agreed");
            close();
            until(Mark.TAKEN);
        } else {
            nothing();
        }
        mark(owner ? "none" : "opentask");
        clearChat();
        steps.shot(who("2-taken"));
        click(false);
        steps.add(() -> minecraft.screen instanceof BOScreen);
        if (owner) {
            steps.add(() -> open() == null);
        } else {
            opened(2);
        }
        steps.shot(who("3-window"));
        close();
        meet("");
    }

    /** Both have the window open and answer in one moment: one has it, the other hears so. */
    private void race() {
        meet("stand");
        look();
        meet("officer");
        meet("request new");
        until(Mark.OFFER);
        click(false);
        opened(2);
        meet("");
        answer(1);
        opened(1);
        boolean[] mine = {false};
        steps.add(() -> {
            String words = request(open()).getInquiry(minecraft.player).toString();
            mine[0] = words.contains("request.agreed.");
            LiveRunsClient.report("race: {} hears {}", minecraft.getUser().getName(), words);
            return mine[0] || words.contains("request.taken.");
        });
        steps.snap(who("1-answered"));
        close();
        meet("");
        steps.add(() -> mine[0] ? entry() != null && entry().mark() == Mark.TAKEN : entry() == null);
        meet("");
    }

    /** Whom the officer is to see shows a mark to the officer alone. */
    private void second() {
        meet("stand");
        look();
        meet("officer");
        meet("request favour reconcile");
        until(Mark.OFFER);
        meet("");
        if (!owner) {
            click(false);
            opened(2);
            answer(1);
            says("agreed.reconcile");
            close();
        }
        to(1);
        if (owner) {
            meet("");
            nothing();
            mark("none");
        } else {
            until(Mark.TAKEN);
            mark("opentask");
            meet("");
        }
        clearChat();
        steps.shot(who("1-marks"));
        if (!owner) {
            click(false);
            opened(3);
            answer(1);
            says("reconcile.right");
            close();
        }
        meet("");
        to(0);
        meet("request favour check_on");
    }

    /** The officer looks in on somebody: the owner sees no mark, and their own visit is no visit for the request. */
    private void visited() {
        starts(false, "favour check_on", "check_on");
        to(1);
        idles(false);
        if (owner) {
            // Theirs is MineColonies' own window; the officer's request waits on.
            click(false);
            steps.add(() -> minecraft.screen instanceof BOScreen);
            steps.add(() -> open() == null);
            close();
        }
        meet("");
        if (!owner) {
            until(Mark.TAKEN);
            click(false);
            opened(1);
            says("met.check_on");
            close();
            nothing();
        }
        ends(false, "check_on");
    }

    /** The owner carries a thing: only they have been given it, and only from them is it taken. */
    private void carriedByOwner() {
        starts(true, "errand deliver easy", "deliver");
        if (owner) {
            steps.add(() -> carried() == entry().need().orElseThrow().icon().getCount());
        }
        empty(false);
        to(1);
        idles(true);
        meet("");
        if (owner) {
            click(false);
            opened(1);
            says("deliver.guess");
            answer(1);
            says("deliver.received");
            close();
            nothing();
            empty(true);
        }
        ends(true, "deliver");
    }

    /** The owner brings what was asked for; the same things on the other one change nothing. */
    private void fetched() {
        starts(true, "errand bring medium", "bring");
        meet("request others things");
        steps.add(() -> owner == bare());
        // Long enough for the marks to come, if they would.
        waits(100);
        idles(true);
        meet("request things all");
        ItemStack[] asked = {ItemStack.EMPTY};
        if (owner) {
            until(Mark.READY);
            steps.add(() -> {
                asked[0] = entry().need().orElseThrow().icon();
                return true;
            });
            click(false);
            opened(2);
            says("ready.bring");
            answer(1);
            says("thanks.bring");
            steps.add(() -> true);
            steps.snap(who("3-thanks"));
            close();
            nothing();
            steps.add(() -> minecraft.player.getInventory().countItem(asked[0].getItem()) == 0 && !bare());
        }
        meet("request others clear");
        empty(false);
        meet("");
    }

    /** The officer talks both round and is thanked; the two get on better, and the owner has had no part in it. */
    private void reconciled() {
        starts(false, "favour reconcile", "reconcile");
        to(1);
        idles(false);
        meet("");
        if (!owner) {
            click(false);
            opened(3);
            answer(1);
            says("reconcile.right");
            close();
            nothing();
        }
        to(0);
        if (!owner) {
            until(Mark.TAKEN);
            click(false);
            opened(4);
            answer(2);
            says("thanks.reconcile");
            opened(1);
            steps.add(() -> true);
            steps.snap(who("3-thanks"));
            answer(1);
            steps.add(() -> open() == null);
            close();
            nothing();
            steps.add(() -> !bare());
        }
        meet("");
        empty(true);
        clearChat();
        ask("bond");
        if (owner) {
            told(": -20");
        }
        meet("");
    }

    /** Both see it free, one takes it in the window with their own hand, and for the other there is nothing any more. */
    private void starts(boolean owners, String request, String kind) {
        meet("stand");
        look();
        meet("officer");
        tomorrow();
        meet("request others clear");
        meet("request " + request);
        until(Mark.OFFER);
        mark("queststart");
        meet("");
        if (owner == owners) {
            click(false);
            opened(2);
            says("offer." + kind);
            answer(1);
            says("agreed." + kind);
            steps.add(() -> true);
            steps.snap(who("1-agreed"));
            close();
        }
        meet("");
        // Who was asked to reconcile is one of the two themselves.
        if (owner == owners) {
            until(Mark.TAKEN);
        } else {
            nothing();
        }
        meet("");
    }

    /** The one who took it sees the mark, the other sees none. */
    private void idles(boolean owners) {
        if (owner == owners) {
            until(Mark.TAKEN);
            mark("opentask");
        } else {
            nothing();
            mark("none");
        }
        clearChat();
        steps.shot(who("2-marks"));
    }

    /** Thanks and pay are for the one who did it alone. */
    private void ends(boolean owners, String kind) {
        to(0);
        if (owner == owners) {
            until(Mark.READY);
            click(false);
            opened(1);
            says("thanks." + kind);
            steps.add(() -> true);
            steps.snap(who("3-thanks"));
            cross();
            nothing();
            steps.add(() -> !bare());
        }
        meet("");
        nothing();
        empty(!owners);
        meet("");
    }

    /** Nothing on the player but the mayor's book: whoever is new here is handed one by a colonist. */
    private boolean bare() {
        return minecraft.player.getInventory().items.stream().allMatch(stack -> stack.isEmpty() || stack.is(MayorBookItem.BOOK.get()));
    }

    /** The owner, or the other one, has nothing on them. */
    private void empty(boolean owners) {
        if (owner == owners) {
            steps.add(() -> bare());
        }
    }

    /** So many of the server's ticks. */
    private void waits(int ticks) {
        long[] from = {-1};
        steps.add(() -> {
            from[0] = from[0] < 0 ? minecraft.level.getGameTime() : from[0];
            return minecraft.level.getGameTime() - from[0] >= ticks;
        });
    }

    /** The owner hunts, the other helps: what they kill counts while they are near, and not from farther than 32 blocks. */
    private void together() {
        meet("stand");
        look();
        meet("officer");
        meet("request hunt zombie");
        until(Mark.OFFER);
        // Both have seen it free.
        meet("");
        if (owner) {
            click(false);
            opened(2);
            answer(1);
            says("agreed.hunt");
            close();
            until(Mark.TAKEN);
        }
        meet("");
        helps("", 1, "1-near");
        helps("far", 1, "2-far");
        helps("stand", 2, "3-back");
        meet("request run hvdebug request kill " + citizenId + " 7");
        if (owner) {
            killed(9);
        }
        meet("");
        helps("", 10, null);
        if (owner) {
            until(Mark.READY);
            click(false);
            opened(1);
            says("thanks.hunt");
            close();
            nothing();
        }
        meet("");
    }

    /** They go where they are told, the other one strikes, and the owner asks how many there are now. */
    private void helps(String where, int count, String shot) {
        if (!where.isEmpty()) {
            meet(where);
        }
        meet("prey");
        if (!owner) {
            strikes();
        }
        meet("");
        if (count < 10) {
            if (owner) {
                killed(count);
            }
            meet("");
            steps.shot(who(shot));
        }
    }

    /**
     * A friend of the colony takes a request and hands it in, and their chat stays clean however they close the window, while
     * MineColonies still tells them what they may not do.
     */
    private void friend() {
        meet("stand");
        look();
        meet("friend");
        meet("request new");
        until(Mark.OFFER);
        mark("queststart");
        if (!owner) {
            steps.add(() -> !view().getColony().getPermissions().hasPermission(minecraft.player, Action.MANAGE_HUTS));
            closed(this::cross, 0, "1-cross");
            closed(this::close, 0, "2-escape");
            talkOver("agreed", "3-taken");
            until(Mark.TAKEN);
            mark("opentask");
            closed(this::cross, 0, "4-reminded");
            // Forbidden at once after our window: one line of the two is left.
            closed(() -> {
                cross();
                forbidden();
            }, 1, "5-forbidden-after");
            closed(() -> {
                close();
                forbidden();
                forbidden();
            }, 2, "6-forbidden-twice");
            refused(this::forbidden, 1, "7-forbidden");
        }
        meet("request done");
        if (!owner) {
            until(Mark.READY);
            talkOver("thanks", "8-done");
            nothing();
        }
        meet("request theirs on");
        if (!owner) {
            steps.add(() -> view().hasBlockingInteractions());
            // Closed on MineColonies' own question, which is none of ours: without our hiding the line is there, so the run would see it.
            closed(this::cross, 1, "9-their-window");
        }
        meet("request theirs off");
        meet("officer");
    }

    /** The friend answers with the first button, reads the words and closes them with the cross; thanks are there at once. */
    private void talkOver(String words, String shot) {
        click(false);
        steps.add(() -> open() != null && open().findPaneByID("response_1") != null);
        if (words.equals("agreed")) {
            answer(1);
        }
        says(words);
        opened(1);
        refused(this::cross, 0, shot);
    }

    private void closed(Runnable how, int left, String shot) {
        click(false);
        steps.add(() -> open() != null && open().findPaneByID("response_1") != null);
        refused(how, left, shot);
    }

    /** After this so many of MineColonies' refusals are left, with nothing else in the chat but what colonists say. */
    private void refused(Runnable does, int left, String shot) {
        clearChat();
        does.run();
        // Long enough for all to come.
        for (int i = 0; i < 6; i++) {
            steps.add(() -> true);
        }
        steps.add(() -> {
            String refusal = Component.translatable("com.minecolonies.coremod.item.permissionscepter.permission.deny").getString();
            LiveRunsClient.report("friend {}: chat {}", shot, chat());
            if (told().size() != left || !told().stream().allMatch(refusal::equals)) {
                throw new IllegalStateException(shot + ": chat " + chat());
            }
            return true;
        });
        // MineColonies opens its page of the colonist after its window, over the chat.
        close();
        steps.shot(who(shot));
    }

    /** The chat without what colonists around say, {@code <Name> words}. */
    private List<String> told() {
        return chat().stream().filter(line -> !line.startsWith("<")).toList();
    }

    /** What a friend really may not do: give the colony another name. */
    private void forbidden() {
        steps.add(() -> {
            IColonyView colony = IColonyManager.getInstance().getColonyView(colonyId, minecraft.level.dimension());
            new TownHallRenameMessage(colony, colony.getName()).sendToServer();
            return true;
        });
    }
}
