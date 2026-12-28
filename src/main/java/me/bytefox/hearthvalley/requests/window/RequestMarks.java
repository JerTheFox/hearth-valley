package me.bytefox.hearthvalley.requests.window;

import com.minecolonies.api.colony.ICitizenDataView;
import com.minecolonies.api.colony.interactionhandling.IInteractionResponseHandler;
import com.minecolonies.api.entity.citizen.AbstractEntityCitizen;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityAttachment;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/**
 * The mark of a colonist's request while MineColonies shows another picture over their head: it has room for one, and
 * their own state (a day off, hunger, rain) or a trouble goes first. Drawn right above theirs, the way they draw it, and
 * only when they don't show the same mark themselves. Client thread only.
 */
public final class RequestMarks {
    /** How far up the screen a speech bubble is to go to leave room for the mark, in blocks: in MineColonies' place, and above it. */
    private static final double ROOM = 0.3;
    private static final double ROOM_ABOVE = 0.55;
    /** MineColonies' measures: how far over the name tag's place its picture hangs down from, the size of a pixel, half its width. */
    private static final double ABOVE = 0.9;
    private static final float PIXEL = 0.025f;
    private static final float HALF = 5;
    /** The gap between the two pictures, in the same pixels. */
    private static final float GAP = 1;
    /** As far as the game draws names, in blocks; of those who sneak half as far. */
    private static final double RANGE = 64;

    private RequestMarks() {
    }

    /** The mark of the colonist's request, whoever draws it; null if there is none for whoever looks. */
    private static ResourceLocation mark(ICitizenDataView view, Level level) {
        for (IInteractionResponseHandler one : view.getOrderedInteractions()) {
            if (one instanceof RequestInteraction request && request.marked() && request.isVisible(level)) {
                return request.getInteractionIcon();
            }
        }
        return null;
    }

    /** The mark that MineColonies has no room for; null if there is none for whoever looks, or it shows it itself. */
    static ResourceLocation left(ICitizenDataView view, Level level) {
        ResourceLocation mark = mark(view, level);
        return mark == null || mark.equals(view.getStatusIcon()) ? null : mark;
    }

    static double room(ICitizenDataView view, Level level) {
        return left(view, level) != null ? ROOM_ABOVE : mark(view, level) != null ? ROOM : 0;
    }

    /** What the client knows of the colonist; null where the game shows no name either, as MineColonies' picture goes with it. */
    private static ICitizenDataView named(Entity entity) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!(entity instanceof AbstractEntityCitizen citizen) || citizen.getCitizenDataView() == null || minecraft.player == null
                || !Minecraft.renderNames() || citizen.isInvisibleTo(minecraft.player) || citizen.isVehicle()
                || !citizen.shouldShowName() && citizen != minecraft.getEntityRenderDispatcher().crosshairPickEntity) {
            return null;
        }
        double range = citizen.isDiscrete() ? RANGE / 2 : RANGE;
        return minecraft.getEntityRenderDispatcher().distanceToSqr(citizen) < range * range ? citizen.getCitizenDataView() : null;
    }

    /** The room a speech bubble over the entity has to leave under it. */
    public static double room(Entity entity) {
        ICitizenDataView view = named(entity);
        return view == null ? 0 : room(view, entity.level());
    }

    public static void render(RenderLevelStageEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || minecraft.level == null) {
            return;
        }
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            ICitizenDataView view = named(entity);
            ResourceLocation mark = view == null ? null : left(view, entity.level());
            if (mark != null) {
                draw((AbstractEntityCitizen) entity, mark, event, buffers);
            }
        }
    }

    private static void draw(AbstractEntityCitizen citizen, ResourceLocation mark, RenderLevelStageEvent event, MultiBufferSource.BufferSource buffers) {
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 name = citizen.getAttachments().getNullable(EntityAttachment.NAME_TAG, 0, citizen.getViewYRot(partial));
        if (name == null) {
            return;
        }
        Camera camera = event.getCamera();
        Vec3 at = citizen.getPosition(partial).subtract(camera.getPosition());
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        // MineColonies draws colonists at different heights, and its picture with them.
        pose.translate(at.x + name.x, at.y + (name.y + ABOVE) * citizen.getCitizenDataView().getHeightModifier(), at.z + name.z);
        pose.mulPose(camera.rotation());
        pose.scale(PIXEL, -PIXEL, PIXEL);
        // Theirs hangs down from this point and ours stands on it, so from no side does one cover the other.
        quad(pose, buffers, RenderType.textSeeThrough(mark));
        // Once more where nothing hides it, this time with its depth: clouds and rain are drawn later and would cover it.
        quad(pose, buffers, RenderType.text(mark));
        pose.popPose();
    }

    private static void quad(PoseStack pose, MultiBufferSource.BufferSource buffers, RenderType type) {
        VertexConsumer quad = buffers.getBuffer(type);
        float bottom = -GAP;
        float top = bottom - 2 * HALF;
        corner(quad, pose, -HALF, top, 0, 0);
        corner(quad, pose, -HALF, bottom, 0, 1);
        corner(quad, pose, HALF, bottom, 1, 1);
        corner(quad, pose, HALF, top, 1, 0);
        buffers.endBatch(type);
    }

    private static void corner(VertexConsumer quad, PoseStack pose, float x, float y, float u, float v) {
        quad.addVertex(pose.last().pose(), x, y, 0).setColor(-1).setUv(u, v).setLight(LightTexture.FULL_BRIGHT);
    }
}
