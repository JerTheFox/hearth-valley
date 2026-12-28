package me.bytefox.hearthvalley.bubbles;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.Util;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/**
 * Speech bubbles over any entity: paper pixel comic bubbles in MineColonies' colors with the last few lines stacked
 * above the head, wrapped to a narrow width, fading out after a while, and three bouncing dots while someone types.
 * Drawn flat over the speaker's head as the camera sees it, sized by the distance, after the world and before the
 * player's hand: blocks never cut a bubble (in the world a beam or a door frame near the camera did), the held item
 * covers it. Behind a wall a near
 * bubble stays faint, a far one goes. Ported from Living Colonists; this package knows
 * nothing else of the mod, so it can become a mod of its own. Client thread only.
 */
public final class SpeechBubbles {
    /** Lines kept over one head, newest at the bottom. */
    private static final int MAX_LINES = 3;
    /** Wrap width, in font pixels. */
    private static final int WIDTH = 150;
    /** Bubbles farther than this from the camera aren't drawn, in blocks. */
    private static final double DRAW_RANGE = 48;
    private static final long FADE_MILLIS = 1200;
    /** Inside margin of a bubble, the gap between stacked bubbles and the tail's height, in font pixels. */
    private static final int PAD = 4;
    private static final int GAP = 3;
    private static final int TAIL = 3;
    private static final int DOT_SPACING = 6;
    /** Paper, ink and border of the mod's windows, in tune with MineColonies. */
    private static final int PAPER = 0xF3E9D2;
    private static final int INK = 0x3B2A1A;
    private static final int EDGE = 0x543A20;
    /** Typing dots go away by themselves after this long, if the stop never arrives. */
    private static final long TYPING_MILLIS = 30_000;
    private static final float SCALE = 0.025f;
    /** How far over the entity a bubble hangs, in blocks: above the name tag. */
    private static final double ABOVE = 0.75;
    /** How often to look whether a wall is between the camera and the speaker. */
    private static final long SIGHT_MILLIS = 100;
    /** Behind a wall a bubble stays, faint, like a name tag; but only this near. */
    private static final float HIDDEN = 0.35f;
    private static final double HIDDEN_RANGE = 16;
    /** How long the change between in sight and behind a wall takes. */
    private static final float EASE_MILLIS = 300;

    private record Line(Component text, long shown, long until) {
    }

    private static final class Bubble {
        final Deque<Line> lines = new ArrayDeque<>();
        long typingSince = -1;
        /** Whether the camera sees the speaker's head, as of the last check, and when that was. */
        boolean inSight = true;
        long checked;
        /** How bright the bubble is drawn, easing toward 1 in sight and {@link #HIDDEN} behind a wall. */
        float shown = 1;
        long eased;
    }

    /** A bubble to draw on the screen this frame: where the head is, in GUI pixels, and how big. */
    private record Placed(Bubble bubble, float x, float y, float scale, boolean sneaking) {
    }

    private static final Map<Integer, Bubble> BUBBLES = new HashMap<>();
    private static final List<Placed> PLACED = new ArrayList<>();
    /** On the screen a bubble right in front of the camera would cover it. */
    private static final float MAX_SCREEN_SCALE = 1.5f;
    /** How tall an entity is drawn next to its own height, for mods that scale the model alone. */
    private static ToDoubleFunction<Entity> drawnScale = entity -> 1;
    /** How far up the screen a bubble moves for something else over the head, in blocks. */
    private static ToDoubleFunction<Entity> room = entity -> 0;
    private static boolean irisLooked;
    private static Object iris;
    private static java.lang.reflect.Method irisShaders;

    private SpeechBubbles() {
    }

    /** A line over the entity with this network id; it ends the typing dots. */
    public static void say(int entity, Component text) {
        long now = Util.getMillis();
        Bubble bubble = BUBBLES.computeIfAbsent(entity, id -> new Bubble());
        bubble.typingSince = -1;
        bubble.lines.addLast(new Line(text, now, now + shownMillis(text.getString().length())));
        while (bubble.lines.size() > MAX_LINES) {
            bubble.lines.removeFirst();
        }
    }

    /** Typing dots over the entity start, or stop. */
    public static void typing(int entity, boolean on) {
        if (on) {
            BUBBLES.computeIfAbsent(entity, id -> new Bubble()).typingSince = Util.getMillis();
        } else if (BUBBLES.containsKey(entity)) {
            BUBBLES.get(entity).typingSince = -1;
        }
    }

    /** Tells how tall entities are drawn: 1 is the entity's own height. */
    public static void drawnScale(ToDoubleFunction<Entity> scale) {
        drawnScale = scale;
    }

    /** Tells how much room, in blocks, a bubble leaves for what else is drawn over the entity's head. */
    public static void room(ToDoubleFunction<Entity> blocks) {
        room = blocks;
    }

    /** How high over the feet a bubble hangs; the name tag is scaled with the body, so the bubble follows it. */
    static double anchorHeight(double height, double scale) {
        return (height + ABOVE) * scale;
    }

    /** How long a line stays: a second and a half more than a quick reader needs, 4.5 to 21 seconds. */
    static long shownMillis(int characters) {
        return Math.min(21_000, 4_500 + 105L * characters);
    }

    public static void clear() {
        BUBBLES.clear();
    }

    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            overWorld();
            return;
        }
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || BUBBLES.isEmpty()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            BUBBLES.clear();
            return;
        }
        long now = Util.getMillis();
        Camera camera = event.getCamera();
        Vec3 eye = camera.getPosition();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        PoseStack pose = event.getPoseStack();
        PLACED.clear();
        Matrix4f toClip = new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix()).mul(pose.last().pose());
        float guiWidth = minecraft.getWindow().getGuiScaledWidth();
        float guiHeight = minecraft.getWindow().getGuiScaledHeight();
        for (Iterator<Map.Entry<Integer, Bubble>> it = BUBBLES.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<Integer, Bubble> entry = it.next();
            Bubble bubble = entry.getValue();
            bubble.lines.removeIf(line -> line.until() < now);
            if (bubble.typingSince >= 0 && now - bubble.typingSince > TYPING_MILLIS) {
                bubble.typingSince = -1;
            }
            if (bubble.lines.isEmpty() && bubble.typingSince < 0) {
                it.remove();
                continue;
            }
            Entity entity = minecraft.level.getEntity(entry.getKey());
            if (entity == null || entity.isRemoved() || entity.isInvisible()
                    || entity == camera.getEntity() && !camera.isDetached()
                    || entity.distanceToSqr(eye) > DRAW_RANGE * DRAW_RANGE) {
                continue;
            }
            Vec3 at = entity.getPosition(partial);
            double scale = drawnScale.applyAsDouble(entity);
            double hang = anchorHeight(entity.getBbHeight(), scale);
            // The whole bubble eases between bright (in sight) and faint behind walls, never half and half.
            // In sight if the camera sees the head or the place over it where the bubble hangs: a chair back or a fence in
            // front of the face doesn't hide someone standing in the open.
            if (now - bubble.checked >= SIGHT_MILLIS) {
                bubble.checked = now;
                Vec3 head = at.add(0, entity.getEyeHeight() * scale, 0);
                Vec3 over = at.add(0, hang, 0);
                bubble.inSight = sees(minecraft, camera, eye, head) || sees(minecraft, camera, eye, over);
            }
            float target = bubble.inSight ? 1 : entity.distanceToSqr(eye) <= HIDDEN_RANGE * HIDDEN_RANGE ? HIDDEN : 0;
            float step = bubble.eased == 0 ? 1 : Math.min(1, (now - bubble.eased) / EASE_MILLIS);
            bubble.eased = now;
            bubble.shown += (target - bubble.shown) * step;
            if (bubble.shown < 0.03f) {
                continue;
            }
            // Above the name tag, which MineColonies draws over every colonist.
            Vec3 anchor = new Vec3(at.x - eye.x, at.y + hang - eye.y, at.z - eye.z);
            place(bubble, anchor, toClip, event.getProjectionMatrix().m11(), guiWidth, guiHeight, (float) room.applyAsDouble(entity), entity.isDiscrete());
        }
        // Farther bubbles first, so nearer ones cover them.
        PLACED.sort(Comparator.comparingDouble(Placed::scale));
    }

    /** Where the bubble's anchor lands on the screen, if it does, for {@link #renderOnScreen}. */
    private static void place(Bubble bubble, Vec3 anchor, Matrix4f toClip, float yScale, float guiWidth, float guiHeight,
                              float room, boolean sneaking) {
        Vector4f clip = toClip.transform(new Vector4f((float) anchor.x, (float) anchor.y, (float) anchor.z, 1));
        if (clip.w < 0.1f) {
            return;
        }
        float x = clip.x / clip.w;
        float y = clip.y / clip.w;
        if (Math.abs(x) > 1.2f || Math.abs(y) > 1.2f) {
            return;
        }
        // One font pixel of the world bubble, in GUI pixels at this distance.
        float inWorld = SCALE * yScale / clip.w * guiHeight / 2;
        float scale = Math.min(MAX_SCREEN_SCALE, inWorld);
        PLACED.add(new Placed(bubble, (x + 1) / 2 * guiWidth, (1 - y) / 2 * guiHeight - room / SCALE * inWorld, scale, sneaking));
    }

    /**
     * The bubbles placed this frame, drawn flat over the finished world and under the player's hand, which is drawn
     * after it with a depth buffer of its own: blocks don't cut them, the held item covers them. A shader pack
     * (Iris) would treat them as part of the world and tint them, so with one in use they wait for the GUI pass.
     */
    private static void overWorld() {
        if (PLACED.isEmpty() || shadersInUse()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (!minecraft.options.hideGui) {
            var window = minecraft.getWindow();
            Matrix4f projection = RenderSystem.getProjectionMatrix();
            com.mojang.blaze3d.vertex.VertexSorting sorting = RenderSystem.getVertexSorting();
            RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, (float) (window.getWidth() / window.getGuiScale()),
                    (float) (window.getHeight() / window.getGuiScale()), 0, 1000, 21000), com.mojang.blaze3d.vertex.VertexSorting.ORTHOGRAPHIC_Z);
            org.joml.Matrix4fStack view = RenderSystem.getModelViewStack();
            view.pushMatrix();
            view.identity();
            view.translate(0, 0, -11000);
            RenderSystem.applyModelViewMatrix();
            GuiGraphics graphics = new GuiGraphics(minecraft, minecraft.renderBuffers().bufferSource());
            drawPlaced(minecraft, graphics);
            view.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection, sorting);
        }
        PLACED.clear();
    }

    /** With a shader pack, the bubbles placed this frame go on in the GUI pass, which shaders leave alone. */
    public static void renderOnScreen(RenderGuiEvent.Pre event) {
        if (PLACED.isEmpty()) {
            return;
        }
        if (!Minecraft.getInstance().options.hideGui) {
            drawPlaced(Minecraft.getInstance(), event.getGuiGraphics());
        }
        PLACED.clear();
    }

    private static void drawPlaced(Minecraft minecraft, GuiGraphics graphics) {
        PoseStack pose = graphics.pose();
        long now = Util.getMillis();
        for (Placed placed : PLACED) {
            pose.pushPose();
            pose.translate(placed.x(), placed.y(), 0);
            pose.scale(placed.scale(), placed.scale(), 1);
            // In order, with the bubble as plain GUI rectangles: Iris leaves the GUI's own render types alone.
            draw(minecraft.font, pose.last().pose(), graphics.bufferSource(), placed.bubble(), now, placed.sneaking());
            pose.popPose();
        }
        graphics.flush();
    }

    /** Whether Iris is drawing with a shader pack, through its public API; false without Iris. */
    private static boolean shadersInUse() {
        if (!irisLooked) {
            irisLooked = true;
            try {
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                iris = api.getMethod("getInstance").invoke(null);
                irisShaders = api.getMethod("isShaderPackInUse");
            } catch (ReflectiveOperationException | LinkageError e) {
                irisShaders = null;
            }
        }
        if (irisShaders == null) {
            return false;
        }
        try {
            return (boolean) irisShaders.invoke(iris);
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    private static boolean sees(Minecraft minecraft, Camera camera, Vec3 eye, Vec3 point) {
        return minecraft.level.clip(new ClipContext(eye, point, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, camera.getEntity()))
                .getType() == HitResult.Type.MISS;
    }

    /**
     * Draws bottom up: the typing dots lowest, then the newest line, the older ones above it. Each is
     * its own paper comic bubble with a pixel border; only the lowest has the tail toward the head.
     */
    private static void draw(Font font, Matrix4f matrix, MultiBufferSource.BufferSource buffers, Bubble bubble, long now,
                             boolean sneaking) {
        float dim = (sneaking ? 0.5f : 1) * bubble.shown;
        float bottom = 0;
        boolean tail = true;
        if (bubble.typingSince >= 0) {
            int width = DOT_SPACING * 3 + PAD * 2 - 2;
            int height = font.lineHeight + PAD * 2 - 2;
            frame(matrix, buffers, -width / 2f, bottom - height, width, height, dim, tail);
            drawDots(font, matrix, buffers, bottom - height + PAD, now, dim);
            bottom -= height + GAP;
            tail = false;
        }
        List<Line> newestFirst = new ArrayList<>(bubble.lines);
        java.util.Collections.reverse(newestFirst);
        for (Line line : newestFirst) {
            float alpha = dim * Math.min(1, (line.until() - now) / (float) FADE_MILLIS)
                    * Math.min(1, (now - line.shown()) / 150f);
            if (alpha < 0.05f) {
                continue;
            }
            List<FormattedCharSequence> rows = font.split(line.text(), WIDTH);
            int textWidth = 0;
            for (FormattedCharSequence row : rows) {
                textWidth = Math.max(textWidth, font.width(row));
            }
            int width = textWidth + PAD * 2;
            int height = rows.size() * (font.lineHeight + 1) - 1 + PAD * 2;
            float top = bottom - height;
            frame(matrix, buffers, -width / 2f, top, width, height, alpha, tail);
            int ink = ((int) (alpha * 255) << 24) | INK;
            for (int i = 0; i < rows.size(); i++) {
                FormattedCharSequence row = rows.get(i);
                font.drawInBatch(row, -font.width(row) / 2f, top + PAD + i * (font.lineHeight + 1), ink, false, matrix, buffers,
                        Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT);
            }
            bottom = top - GAP;
            tail = false;
        }
    }

    /**
     * A comic bubble, all in whole pixels: a paper body, a dark one-pixel border stepping around
     * rounded corners, and, if asked, a stepped tail pointing down at the speaker.
     */
    private static void frame(Matrix4f matrix, MultiBufferSource.BufferSource buffers, float x, float y, int width, int height,
                              float alpha, boolean tail) {
        VertexConsumer quads = buffers.getBuffer(RenderType.gui());
        int paper = ((int) (alpha * 255) << 24) | PAPER;
        int edge = ((int) (alpha * 255) << 24) | EDGE;
        float right = x + width;
        float lower = y + height;
        // The body as two crossed rectangles, then a border that steps around rounded pixel corners.
        rect(quads, matrix, x + 1, y + 2, right - 1, lower - 2, paper);
        rect(quads, matrix, x + 2, y + 1, right - 2, lower - 1, paper);
        rect(quads, matrix, x + 2, y, right - 2, y + 1, edge);
        rect(quads, matrix, x + 2, lower - 1, right - 2, lower, edge);
        rect(quads, matrix, x, y + 2, x + 1, lower - 2, edge);
        rect(quads, matrix, right - 1, y + 2, right, lower - 2, edge);
        rect(quads, matrix, x + 1, y + 1, x + 2, y + 2, edge);
        rect(quads, matrix, right - 2, y + 1, right - 1, y + 2, edge);
        rect(quads, matrix, x + 1, lower - 2, x + 2, lower - 1, edge);
        rect(quads, matrix, right - 2, lower - 2, right - 1, lower - 1, edge);
        if (tail) {
            float center = x + width / 2f;
            for (int step = 0; step < TAIL; step++) {
                float half = TAIL - step;
                float row = lower - 1 + step;
                rect(quads, matrix, center - half + 1, row, center + half - 1, row + 1, paper);
                rect(quads, matrix, center - half, row, center - half + 1, row + 1, edge);
                rect(quads, matrix, center + half - 1, row, center + half, row + 1, edge);
            }
            rect(quads, matrix, center - 1, lower - 1 + TAIL, center + 1, lower + TAIL, edge);
        }
        // Nothing on the screen is depth-tested: the bubble is drawn now, its text after it.
        buffers.endBatch(RenderType.gui());
    }

    private static void rect(VertexConsumer quads, Matrix4f matrix, float x0, float y0, float x1, float y1, int color) {
        quads.addVertex(matrix, x0, y0, 0).setColor(color);
        quads.addVertex(matrix, x0, y1, 0).setColor(color);
        quads.addVertex(matrix, x1, y1, 0).setColor(color);
        quads.addVertex(matrix, x1, y0, 0).setColor(color);
    }

    /** Three dots bouncing one after another, like a chat app's "typing…". */
    private static void drawDots(Font font, Matrix4f matrix, MultiBufferSource buffers, float y, long now, float alpha) {
        int ink = ((int) (alpha * 255) << 24) | INK;
        float start = -DOT_SPACING * 1.5f + 1;
        for (int i = 0; i < 3; i++) {
            float bounce = Math.round(Math.max(0, Math.sin((now / 160.0) - i * 0.9)) * 2);
            font.drawInBatch("•", start + i * DOT_SPACING, y - bounce, ink, false, matrix, buffers,
                    Font.DisplayMode.SEE_THROUGH, 0, LightTexture.FULL_BRIGHT);
        }
    }
}
