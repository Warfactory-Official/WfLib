package com.wf.wflib.platform.stage;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.wf.gemrender.direct.DirectScope;
import com.wf.wflib.platform.gfx.WorldTarget;
import com.wf.wflib.platform.internal.StagePass;
import com.wf.wflib.platform.threading.MainThreadOnly;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.lwjgl.opengl.GL11;

import java.util.Collection;
import java.util.List;

/** Picture of a {@link StageLevel}. {@link #draw} at frame start only ({@code Frames.before}). */
@MainThreadOnly
public final class StagePicture implements AutoCloseable {
    public static final int FULL_BRIGHT = 0xF000F0;

    /** Flywheel's occlusion test reads depth with the main view's planes. */
    public static final float NEAR = GameRenderer.PROJECTION_Z_NEAR;

    public static float far() {
        return Minecraft.getInstance().gameRenderer.getDepthFar();
    }

    /** A block on its way down. */
    public record Falling(BlockPos pos, float lift) {
    }

    /** Further models in stage coordinates. */
    @FunctionalInterface
    public interface Extras {
        void draw(PoseStack pose, MultiBufferSource buffers);
    }

    private final StageMesh mesh = new StageMesh();
    private TextureTarget target;

    /** GL texture, row 0 at the bottom; 0 before the first {@link #draw}. */
    public int texture() {
        return target == null ? 0 : target.getColorTextureId();
    }

    public void draw(StageLevel level, int width, int height, int rgb, Matrix4f view, Matrix4f projection, float partial,
                     List<Falling> falling, Collection<Entity> entities, Extras extras) {
        Minecraft mc = Minecraft.getInstance();
        if (target == null) {
            target = WorldTarget.create(width, height);
            target.setFilterMode(GL11.GL_LINEAR);
        } else if (target.width != width || target.height != height) {
            target.resize(width, height, Minecraft.ON_OSX);
            target.setFilterMode(GL11.GL_LINEAR);
        }
        mesh.update(level);
        target.setClearColor((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, 1);
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);

        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(projection, VertexSorting.DISTANCE_TO_ORIGIN);
        Matrix4fStack modelView = RenderSystem.getModelViewStack();
        modelView.pushMatrix();
        modelView.set(view);
        RenderSystem.applyModelViewMatrix();
        FogRenderer.setupNoFog();
        Lighting.setupLevel();
        // Fabulous sends translucent and item layers to the main view's own targets.
        mc.gameRenderer.setPanoramicMode(true);
        StagePass.target(target);
        StageVisuals visuals = level.visuals();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        try (DirectScope scope = DirectScope.open(false)) {
            visuals.begin(entities, view, projection, partial);
            mesh.draw(false, view, projection, () -> target.bindWrite(false));
            PoseStack pose = new PoseStack();
            for (Falling f : falling) {
                pose.pushPose();
                pose.translate(0, f.lift, 0);
                mesh.block(level, f.pos, level.getBlockState(f.pos), pose, buffers::getBuffer, false);
                pose.popPose();
            }
            for (BlockEntity be : level.shownBlockEntities()) {
                if (!visuals.replaces(be)) {
                    blockEntity(level, be, partial, buffers);
                }
            }
            extras.draw(pose, buffers);
            for (Entity entity : entities) {
                if (!visuals.replaces(entity)) {
                    entity(level, entity, partial, pose, buffers);
                }
            }
            buffers.endBatch();
            visuals.draw();
            target.bindWrite(true);
            scope.flush();
            mesh.draw(true, view, projection, () -> target.bindWrite(false));
        } finally {
            StagePass.target(null);
            mc.gameRenderer.setPanoramicMode(false);
            modelView.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();
            mc.getMainRenderTarget().bindWrite(true);
        }
    }

    private static <T extends BlockEntity> void blockEntity(StageLevel level, T be, float partial, MultiBufferSource buffers) {
        BlockEntityRenderer<T> renderer = Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(be);
        if (renderer == null) {
            return;
        }
        PoseStack pose = new PoseStack();
        pose.translate(be.getBlockPos().getX(), be.getBlockPos().getY(), be.getBlockPos().getZ());
        try {
            renderer.render(be, partial, pose, buffers, FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
        } catch (RuntimeException e) {
            level.drop(be, e);
        }
    }

    private static void entity(StageLevel level, Entity entity, float partial, PoseStack pose, MultiBufferSource buffers) {
        EntityRenderDispatcher entities = Minecraft.getInstance().getEntityRenderDispatcher();
        entities.setRenderShadow(false);
        pose.pushPose();
        try {
            entities.render(entity, entity.getX(), entity.getY(), entity.getZ(), entity.getYRot(), partial, pose, buffers,
                    FULL_BRIGHT);
        } catch (RuntimeException e) {
            level.report(entity.getType().toString(), e);
        } finally {
            pose.popPose();
            entities.setRenderShadow(true);
        }
    }

    @Override
    public void close() {
        mesh.close();
        if (target != null) {
            target.destroyBuffers();
            target = null;
        }
    }
}
