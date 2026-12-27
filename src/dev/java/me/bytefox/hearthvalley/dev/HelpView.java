package me.bytefox.hearthvalley.dev;

import me.bytefox.hearthvalley.client.TalkMenuScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.network.chat.Component;

/**
 * HV-13 check, client side: does what {@link HelpCheck} says, one thing at a time: the language, a talk, a picture
 * ({@code live-help-*.png}, of the scenes of {@code help} in both languages) with what stands over the hotbar, and says when it is done.
 */
final class HelpView {
    static final String TELL = "hv-live-help|";
    static final String DONE = "[live run] help done";
    private static final int PATIENCE = 400;
    /** Frames for a picture to be drawn after something changed. */
    private static final int DRAWN = 3;

    private String told;
    private int ticks;
    private int frame;
    private boolean other;

    void tell(String what) {
        told = what;
        ticks = 0;
        frame = LiveRunsClient.frames;
    }

    void tick(Minecraft minecraft) {
        if (told == null || minecraft.getOverlay() != null) {
            return;
        }
        String[] what = told.split(":", 2);
        int time = ticks++;
        String wrong = "";
        try {
            boolean done = switch (what[0]) {
                case "lang" -> {
                    if (time == 0) {
                        minecraft.options.languageCode = what[1];
                        minecraft.getLanguageManager().setSelected(what[1]);
                        minecraft.reloadResourcePacks();
                    }
                    yield time > 10;
                }
                case "talk" -> {
                    if (time == 0) {
                        minecraft.gui.getChat().clearMessages(false);
                        minecraft.player.connection.sendCommand("hvdebug menu " + what[1]);
                    } else if (time > 10 && minecraft.screen instanceof TalkMenuScreen) {
                        LiveRunsClient.report("menu: {}", field(TalkMenuScreen.class, minecraft.screen, "options"));
                        var choose = TalkMenuScreen.class.getDeclaredMethod("choose", String.class);
                        choose.setAccessible(true);
                        choose.invoke(minecraft.screen, "how");
                        yield true;
                    }
                    yield false;
                }
                case "close" -> {
                    minecraft.setScreen(null);
                    yield true;
                }
                case "shot" -> {
                    // What came this tick isn't drawn yet.
                    if (LiveRunsClient.frames - frame < DRAWN) {
                        yield false;
                    }
                    picture(minecraft, what[1]);
                    if (LiveRuns.run().equals("care")) {
                        yield true;
                    }
                    other = !other;
                    Scenes.language(minecraft, other ? "ru_ru" : "en_us");
                    frame = LiveRunsClient.frames;
                    yield !other;
                }
                default -> throw new IllegalArgumentException(told);
            };
            if (!done && time < PATIENCE) {
                return;
            }
            if (!done) {
                wrong = "the client waited in vain for " + told;
            }
        } catch (ReflectiveOperationException e) {
            wrong = told + ": " + e;
        }
        told = null;
        minecraft.player.connection.sendChat(DONE + wrong);
    }

    private void picture(Minecraft minecraft, String name) throws ReflectiveOperationException {
        String file = LiveRuns.run().equals("care") ? name : name + (other ? "-ru" : "-en");
        LiveRunsClient.report("{}: over the hotbar '{}'", file, over(minecraft));
        LiveRunsClient.shot(minecraft, "live-help-" + file);
    }

    private static String over(Minecraft minecraft) throws ReflectiveOperationException {
        Object line = (int) field(Gui.class, minecraft.gui, "overlayMessageTime") > 0 ? field(Gui.class, minecraft.gui, "overlayMessageString") : null;
        return line instanceof Component words ? words.getString() : "";
    }

    private static Object field(Class<?> type, Object target, String name) throws ReflectiveOperationException {
        var field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }
}
