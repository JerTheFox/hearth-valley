package me.bytefox.hearthvalley.dev;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;

import net.minecraft.client.CameraType;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ChatComponent;

/**
 * A scenario the client plays, scene by scene. A scene prepares what it needs by itself, so any of them can be played
 * alone ({@link LiveRuns#wanted}); one that fails is written down and the next one goes on. The mechanics are played once,
 * in English; a {@link #shot} is taken in English and then of the same thing in Russian.
 */
final class Scenes {
    interface Step {
        /** Whether it is done; tried again a step later if not. */
        boolean run() throws ReflectiveOperationException;
    }

    private static final String MAIN = "en_us";
    private static final String OTHER = "ru_ru";
    /** Frames for a picture to be drawn after something changed: a busy computer draws fewer than it ticks. */
    private static final int DRAWN = 3;
    /** Client ticks for the last pictures to be written before the script closes the game. */
    private static final int WRITTEN = 20;

    private final Minecraft minecraft = Minecraft.getInstance();
    private final String prefix = "live-" + LiveRuns.run() + "-";
    /** Client ticks between steps at the game's own pace, and how many steps may wait for one thing. */
    private final int step;
    private final int patience;
    private final Runnable before;
    private final Map<String, Queue<Step>> scenes = new LinkedHashMap<>();
    private final Map<String, List<String>> failures = new LinkedHashMap<>();
    private final List<String> passed = new ArrayList<>();
    private Queue<Step> steps = new ArrayDeque<>();
    private String playing;
    private int pace;
    private int ticks;
    private int waited;
    private int over = -1;

    /** @param before adds the steps every scene begins with */
    Scenes(int step, int patience, Runnable before) {
        this.step = step;
        this.patience = patience;
        this.before = before;
        pace = LiveRuns.speed();
    }

    /** A scene by this name, of the steps {@code play} adds; left out if only others are wanted. */
    void scene(String name, Runnable play) {
        LiveRuns.known(name);
        if (!LiveRuns.wanted(name)) {
            return;
        }
        steps = new ArrayDeque<>();
        add(() -> {
            minecraft.setScreen(null);
            minecraft.options.setCameraType(CameraType.FIRST_PERSON);
            minecraft.gui.getChat().clearMessages(false);
            BookDriver.screen(minecraft, 960, 540, 2);
            BookDriver.noMouse(minecraft);
            language(minecraft, MAIN);
            return true;
        });
        hurry();
        before.run();
        play.run();
        scenes.put(name, steps);
        steps = new ArrayDeque<>();
    }

    void add(Step one) {
        steps.add(one);
    }

    void fail(String what) {
        failures.computeIfAbsent(playing, name -> new ArrayList<>()).add(what);
    }

    /** From here on the server goes as in the game: for what moves by itself on the screen. */
    void calm() {
        pace(1);
    }

    /** From here on the server hurries, and the steps with it: a step stays as many server ticks. */
    void hurry() {
        pace(LiveRuns.speed());
    }

    private void pace(int times) {
        add(() -> {
            pace = times;
            minecraft.player.connection.sendChat(LiveRuns.PACE + times);
            return true;
        });
    }

    /** What stands on the screen, in both languages. */
    void shot(String name) {
        shot(name, () -> true);
    }

    /** @param aim puts the mouse where it belongs: longer words in the other language move what is under it */
    void shot(String name, Step aim) {
        add(new Shot(name, aim));
    }

    /** Looked at every tick, not once a step: most of a run is pictures. */
    interface Quick extends Step {
    }

    private final class Shot implements Quick {
        private final String name;
        private final Step aim;
        private int since = -1;
        private int frame;
        private boolean other;

        Shot(String name, Step aim) {
            this.name = name;
            this.aim = aim;
        }

        @Override
        public boolean run() throws ReflectiveOperationException {
            aim.run();
            if (since < 0) {
                since = ticks;
                frame = LiveRunsClient.frames;
            }
            // What the server answers to the last step comes first, then it is drawn.
            if (ticks - since < (other ? 1 : Math.max(2, step / pace)) || LiveRunsClient.frames - frame < DRAWN) {
                return false;
            }
            LiveRunsClient.shot(minecraft, prefix + playing + "-" + name + (other ? "-ru" : "-en"));
            language(minecraft, other ? MAIN : OTHER);
            since = -1;
            other = !other;
            return !other;
        }
    }

    /** The picture now, in English: for what moves. */
    void snap(String name) {
        add(() -> {
            LiveRunsClient.shot(minecraft, prefix + playing + "-" + name);
            return true;
        });
    }

    /** A picture every tick, so many of them, once {@code now} is so: for what is over in a moment. */
    void film(String name, int pictures, int within, Step now) {
        int[] at = {0, 0};
        Quick film = () -> {
            if (at[0] == 0 && !now.run()) {
                if (++at[1] > within) {
                    fail(name + " never came");
                    return true;
                }
                return false;
            }
            LiveRunsClient.shot(minecraft, prefix + playing + "-" + name + "-" + ++at[0]);
            return at[0] >= pictures;
        };
        add(film);
    }

    /** The same look at words in both languages. */
    void inBothLanguages(Step check) {
        add(() -> {
            check.run();
            language(minecraft, OTHER);
            try {
                return check.run();
            } finally {
                language(minecraft, MAIN);
            }
        });
    }

    /** The words change at once, without the seconds a full reload of the resources takes; an open screen is laid out again. */
    static void language(Minecraft minecraft, String code) {
        minecraft.options.languageCode = code;
        minecraft.getLanguageManager().setSelected(code);
        minecraft.getLanguageManager().onResourceManagerReload(minecraft.getResourceManager());
        minecraft.gui.getChat().rescaleChat();
        if (minecraft.screen != null) {
            minecraft.screen.resize(minecraft, minecraft.getWindow().getGuiScaledWidth(), minecraft.getWindow().getGuiScaledHeight());
        }
    }

    @SuppressWarnings("unchecked")
    List<String> chat() {
        try {
            var field = ChatComponent.class.getDeclaredField("allMessages");
            field.setAccessible(true);
            return ((List<GuiMessage>) field.get(minecraft.gui.getChat())).stream().map(message -> message.content().getString()).toList();
        } catch (ReflectiveOperationException e) {
            return List.of();
        }
    }

    /** One client tick; true when every scene is over. */
    boolean tick() {
        ticks++;
        if (minecraft.getOverlay() != null || !(steps.peek() instanceof Quick) && ticks % Math.max(1, step / pace) != 0) {
            return false;
        }
        if (playing == null) {
            if (scenes.isEmpty()) {
                if (over < 0) {
                    over = ticks;
                }
                if (ticks - over < WRITTEN) {
                    return false;
                }
                LiveRuns.result(passed, failures);
                return true;
            }
            playing = scenes.keySet().iterator().next();
            steps = scenes.remove(playing);
            LiveRunsClient.report("scene {}", playing);
        }
        Step now = steps.peek();
        String stopped = null;
        if (now != null) {
            try {
                if (now.run()) {
                    steps.poll();
                    waited = 0;
                    return false;
                }
                // A shot is looked at every tick and never waits for the server.
                if (now instanceof Quick || ++waited < patience) {
                    return false;
                }
                stopped = "waited in vain with " + steps.size() + " steps left, screen " + minecraft.screen + ", chat " + chat();
            } catch (ReflectiveOperationException | RuntimeException e) {
                stopped = "step failed with " + steps.size() + " left: " + e;
            }
            fail(stopped);
            LiveRunsClient.shot(minecraft, prefix + playing + "-failed");
        }
        if (failures.containsKey(playing)) {
            LiveRunsClient.report("scene {} failed: {}", playing, failures.get(playing));
        } else {
            passed.add(playing);
        }
        playing = null;
        steps = new ArrayDeque<>();
        waited = 0;
        return false;
    }
}
