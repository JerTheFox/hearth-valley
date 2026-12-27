package me.bytefox.hearthvalley.dev;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;

/**
 * The game's mouse in a live run: it is captured and let go as in any game, but only inside the game. The game's own capture
 * shuts the system's cursor in the game's window and moves it, from a hidden desktop too, and somebody works at the computer.
 */
final class InnerMouse extends MouseHandler {
    private final Minecraft minecraft;
    private boolean grabbed;

    private InnerMouse(Minecraft minecraft) {
        super(minecraft);
        this.minecraft = minecraft;
    }

    /** Takes the place of the game's own; the real mouse isn't listened to any more. */
    static void install(Minecraft minecraft) {
        if (minecraft.mouseHandler instanceof InnerMouse) {
            return;
        }
        try {
            var field = Minecraft.class.getDeclaredField("mouseHandler");
            field.setAccessible(true);
            field.set(minecraft, new InnerMouse(minecraft));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("the run would take the cursor away", e);
        }
        InputConstants.setupMouseCallbacks(minecraft.getWindow().getWindow(), (window, x, y) -> { }, (window, button, action, mods) -> { },
                (window, x, y) -> { }, (window, count, names) -> { });
    }

    @Override
    public boolean isMouseGrabbed() {
        return grabbed;
    }

    @Override
    public void grabMouse() {
        if (minecraft.isWindowActive() && !grabbed) {
            grabbed = true;
            middle();
            minecraft.setScreen(null);
        }
    }

    @Override
    public void releaseMouse() {
        if (grabbed) {
            grabbed = false;
            middle();
        }
    }

    private void middle() {
        try {
            BookDriver.set(minecraft, "xpos", minecraft.getWindow().getScreenWidth() / 2);
            BookDriver.set(minecraft, "ypos", minecraft.getWindow().getScreenHeight() / 2);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
