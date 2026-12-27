package me.bytefox.hearthvalley.dev;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.IntSupplier;

import me.bytefox.hearthvalley.HearthValley;
import me.bytefox.hearthvalley.advancements.Achievement;
import me.bytefox.hearthvalley.client.TalkMenuScreen;
import me.bytefox.hearthvalley.network.TalkMenuChoice;
import me.bytefox.hearthvalley.network.TalkMenuClose;
import me.bytefox.hearthvalley.network.TalkMenuOpen;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.AdvancementToast;
import net.minecraft.client.gui.screens.advancements.AdvancementTab;
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen;
import net.minecraft.client.multiplayer.ClientAdvancements;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ToastAddEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * HV-90, client side. {@code achievements}: advancements earned by a real talk, friendship and requests, the cards of the
 * three frames, the tab from end to end with every name under the mouse. {@code achievements-again}, after a restart: what
 * was counted is still there, and what the world shows was done is given back in silence, with one line.
 */
@EventBusSubscriber(modid = HearthValley.MODID, value = Dist.CLIENT)
final class AchievementCheck {
    private static final int STEP = 4;
    private static final int PATIENCE = 90;
    /** The window's inside, in the interface's pixels. */
    private static final int WIDTH = 234;
    private static final int HEIGHT = 113;
    /** What the chat and the corner have shown since the login. */
    private static final List<String> LINES = new ArrayList<>();
    private static final List<String> CARDS = new ArrayList<>();

    private final Minecraft minecraft = Minecraft.getInstance();
    private final Scenes steps = new Scenes(STEP, PATIENCE, () -> { });
    private final int colony;
    private final IntSupplier colonist;
    /** What the advancements' window was opened in. */
    private String language;

    AchievementCheck(int colony, IntSupplier colonist, boolean again) {
        this.colony = colony;
        this.colonist = colonist;
        if (again) {
            steps.scene("after", this::after);
        } else {
            steps.scene("earned", this::earned);
            steps.scene("tab", this::tab);
            steps.scene("leave", this::leave);
        }
    }

    boolean tick() {
        return steps.tick();
    }

    @SubscribeEvent
    public static void chat(ClientChatReceivedEvent event) {
        LINES.add(event.getMessage().getString());
    }

    @SubscribeEvent
    public static void toast(ToastAddEvent event) throws ReflectiveOperationException {
        if (event.getToast() instanceof AdvancementToast toast) {
            var field = AdvancementToast.class.getDeclaredField("advancement");
            field.setAccessible(true);
            CARDS.add(((AdvancementHolder) field.get(toast)).id().getPath());
        }
    }

    // Steps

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
    }

    /** So many steps go by. */
    private void rest(int count) {
        for (int i = 0; i < count; i++) {
            steps.add(() -> true);
        }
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

    // What the client knows

    @SuppressWarnings("unchecked")
    private AdvancementProgress progress(Achievement achievement) throws ReflectiveOperationException {
        ClientAdvancements known = minecraft.getConnection().getAdvancements();
        var field = ClientAdvancements.class.getDeclaredField("progress");
        field.setAccessible(true);
        AdvancementHolder holder = known.get(achievement.location());
        return holder == null ? null : ((Map<AdvancementHolder, AdvancementProgress>) field.get(known)).get(holder);
    }

    private boolean has(Achievement achievement) throws ReflectiveOperationException {
        AdvancementProgress progress = progress(achievement);
        return progress != null && progress.isDone();
    }

    private List<String> all() throws ReflectiveOperationException {
        List<String> all = new ArrayList<>();
        for (Achievement one : Achievement.values()) {
            if (has(one)) {
                all.add(one.id());
            }
        }
        return all;
    }

    private void none() {
        command("hvdebug advancements take all");
        steps.add(() -> all().isEmpty());
        then(() -> {
            minecraft.getToasts().clear();
            minecraft.gui.getChat().clearMessages(false);
            CARDS.clear();
            LINES.clear();
        });
    }

    // Scenes

    private void earned() {
        steps.add(() -> colonist.getAsInt() >= 0);
        then(() -> LiveRunsClient.report("on login: cards {}, lines {}", CARDS, LINES));
        none();
        // The run set the clock back, and the mod looks at it every five seconds: once it has, a day on, for the first talk of the day.
        rest(40);
        command("time add 24000");
        rest(40);
        then(() -> PacketDistributor.sendToServer(new TalkMenuOpen(colony, colonist.getAsInt())));
        steps.add(() -> minecraft.screen instanceof TalkMenuScreen);
        rest(20);
        then(() -> PacketDistributor.sendToServer(new TalkMenuChoice(colony, colonist.getAsInt(), "how")));
        steps.add(() -> has(Achievement.FIRST_TALK));
        rest(6);
        then(() -> {
            PacketDistributor.sendToServer(new TalkMenuClose(colony, colonist.getAsInt()));
            minecraft.setScreen(null);
        });
        check("a talk is one card, the first", () -> CARDS.equals(List.of("first_talk")) && all().equals(List.of("first_talk")));
        steps.shot("task");
        then(() -> minecraft.getToasts().clear());
        command("hvdebug friendship ID 0");
        command("hvdebug friendship ID 85");
        steps.add(() -> has(Achievement.BEST_FRIEND));
        check("friend and best friend", () -> CARDS.equals(List.of("first_talk", "first_friend", "best_friend"))
                || CARDS.equals(List.of("first_talk", "best_friend", "first_friend")));
        command("hvdebug request give ID check_on easy");
        command("hvdebug request take ID");
        steps.add(() -> has(Achievement.TAKE_REQUEST));
        // The three frames, one under the other; a long name takes the place of "Goal Reached!" after a second and a half.
        steps.calm();
        rest(4);
        steps.shot("frames");
        rest(8);
        steps.shot("frames-long");
        steps.hurry();
        command("hvdebug request done ID");
        steps.add(() -> has(Achievement.BE_THERE));
        command("hvdebug request handin ID");
        steps.add(() -> progress(Achievement.ALL_REQUESTS) != null && progress(Achievement.ALL_REQUESTS).getCriterion("check_on").isDone());
        check("one of five kinds is no card", () -> !CARDS.contains("all_requests") && !has(Achievement.ALL_REQUESTS));
        then(() -> LiveRunsClient.report("chat: {}", LINES));
        check("the chat tells of each once", () -> LINES.stream().filter(line -> line.contains("A Friendly Hello")).count() == 1);
    }

    private void tab() {
        command("hvdebug advancements give all");
        steps.add(() -> all().size() == Achievement.values().length);
        command("hvdebug advancements take all_requests hunt");
        steps.add(() -> !has(Achievement.ALL_REQUESTS));
        then(() -> {
            minecraft.getToasts().clear();
            minecraft.gui.getChat().clearMessages(false);
        });
        steps.shot("top", () -> look(Achievement.ROOT, false, 1));
        steps.shot("bottom", () -> look(Achievement.ROOT, false, -1));
        for (Achievement one : Achievement.values()) {
            steps.shot(one.id(), () -> look(one, true, 0));
        }
        steps.inBothLanguages(() -> {
            for (Achievement one : Achievement.values()) {
                var title = minecraft.getConnection().getAdvancements().get(one.location()).value().display().orElseThrow().getTitle();
                int width = minecraft.font.width(title);
                LiveRunsClient.report("{} is {} wide: {}", one.id(), width, title.getString());
                if (width > 163) {
                    steps.fail(one.id() + " is cut");
                }
            }
            return true;
        });
    }

    /** Our tab, dragged so that the advancement is in the middle, or to its top or bottom end; the mouse over it if asked. */
    private boolean look(Achievement achievement, boolean hover, int end) throws ReflectiveOperationException {
        var connection = minecraft.getConnection().getAdvancements();
        // The window keeps the words it was opened with.
        String now = minecraft.options.languageCode;
        if (!(minecraft.screen instanceof AdvancementsScreen) || !now.equals(language)) {
            language = now;
            minecraft.setScreen(new AdvancementsScreen(connection));
        }
        connection.setSelectedTab(connection.get(Achievement.ROOT.location()), false);
        var selected = AdvancementsScreen.class.getDeclaredField("selectedTab");
        selected.setAccessible(true);
        AdvancementTab tab = (AdvancementTab) selected.get(minecraft.screen);
        var display = connection.get(achievement.location()).value().display().orElseThrow();
        int x = Mth.floor(display.getX() * 28);
        int y = Mth.floor(display.getY() * 27);
        int left = (minecraft.screen.width - 252) / 2 + 9;
        int top = (minecraft.screen.height - 140) / 2 + 18;
        // The tab puts itself in the middle when first drawn.
        if (!(boolean) read(tab, "centered")) {
            return true;
        }
        tab.scroll(0, end * 1000);
        if (end == 0) {
            tab.scroll(WIDTH / 2.0 - 14 - x - (double) read(tab, "scrollX"), HEIGHT / 2.0 - 13 - y - (double) read(tab, "scrollY"));
        }
        if (hover) {
            BookDriver.point(minecraft, left + Mth.floor((double) read(tab, "scrollX")) + x + 15, top + Mth.floor((double) read(tab, "scrollY")) + y + 13);
        } else {
            BookDriver.noMouse(minecraft);
        }
        return true;
    }

    private static Object read(AdvancementTab tab, String name) throws ReflectiveOperationException {
        var field = AdvancementTab.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(tab);
    }

    /**
     * Nothing but two parts of one that counts, and the one it grows from: the game tells the client only of those near
     * one the player has. The rest is to be found in the world on the next login.
     */
    private void leave() {
        steps.add(() -> colonist.getAsInt() >= 0);
        command("hvdebug friendship ID 85");
        none();
        command("hvdebug advancements give take_request");
        command("hvdebug advancements give all_requests check_on");
        command("hvdebug advancements give all_requests hunt");
        steps.add(() -> progress(Achievement.ALL_REQUESTS) != null && progress(Achievement.ALL_REQUESTS).getCriterion("hunt").isDone());
        check("two parts and nothing whole", () -> all().equals(List.of("take_request")) && CARDS.equals(List.of("take_request")));
    }

    private void after() {
        then(() -> LiveRunsClient.report("on login: has {}, cards {}, lines {}", all(), CARDS, LINES));
        check("what was counted before the restart is still there", () -> {
            AdvancementProgress counted = progress(Achievement.ALL_REQUESTS);
            return counted.getCriterion("check_on").isDone() && counted.getCriterion("hunt").isDone() && !counted.getCriterion("bring").isDone();
        });
        check("what the world shows was done is given", () -> has(Achievement.FIRST_TALK) && has(Achievement.FIRST_FRIEND) && has(Achievement.BEST_FRIEND));
        check("without a card", CARDS::isEmpty);
        check("in one line that counts them", () -> {
            // All but the one the player had; in whichever language the game began.
            String number = ": " + (all().size() - 1) + ".";
            return LINES.stream().filter(one -> one.contains("Hearth Valley") && one.contains(number)).count() == 1;
        });
        check("and nothing for all to hear", () -> LINES.stream().noneMatch(line -> line.contains("[") && !line.startsWith("[live run]")));
        // The chat was cleared as the scene began.
        then(() -> minecraft.gui.getChat().addMessage(net.minecraft.network.chat.Component.translatable("hearthvalley.advancements.past", all().size() - 1)));
        steps.shot("line");
        for (String kind : List.of("bring", "deliver", "reconcile")) {
            command("hvdebug advancements give all_requests " + kind);
        }
        steps.add(() -> has(Achievement.ALL_REQUESTS));
        rest(10);
        check("the last part brings the card", () -> CARDS.equals(List.of("all_requests")));
        steps.shot("whole");
    }
}
