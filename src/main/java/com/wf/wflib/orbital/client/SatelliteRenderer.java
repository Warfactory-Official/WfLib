package com.wf.wflib.orbital.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.wf.wflib.orbital.api.SatelliteEntity;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** Box body + two flat panels. TODO: final model pending. */
final class SatelliteRenderer extends EntityRenderer<SatelliteEntity> {

    private static final ResourceLocation BODY = Ids.of("minecraft", "textures/block/iron_block.png");
    private static final ResourceLocation PANEL = Ids.of("minecraft", "textures/block/lapis_block.png");
    private static final float[][] NORMALS = {{0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
    private static final float[][] UV = {{0, 0}, {0, 1}, {1, 1}, {1, 0}};

    SatelliteRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(SatelliteEntity sat, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light) {
        pose.pushPose();
        pose.translate(0.0, sat.getBbHeight() / 2.0, 0.0);
        pose.mulPose(Axis.YP.rotationDegrees(-yaw));
        VertexConsumer body = buffers.getBuffer(RenderType.entityCutoutNoCull(BODY));
        box(pose.last(), body, 0.0f, 0.75f, 0.75f, 1.0f, light);
        VertexConsumer panel = buffers.getBuffer(RenderType.entityCutoutNoCull(PANEL));
        box(pose.last(), panel, 2.25f, 1.5f, 0.05f, 0.6f, light);
        box(pose.last(), panel, -2.25f, 1.5f, 0.05f, 0.6f, light);
        pose.popPose();
        super.render(sat, yaw, partialTick, pose, buffers, light);
    }

    /** Box at (cx, 0, 0) with half extents (hx, hy, hz). */
    private static void box(PoseStack.Pose pose, VertexConsumer out, float cx, float hx, float hy, float hz, int light) {
        for (float[] n : NORMALS) {
            int axis = n[0] != 0 ? 0 : n[1] != 0 ? 1 : 2;
            float[] half = {hx, hy, hz};
            for (float[] uv : UV) {
                float[] p = new float[3];
                p[axis] = n[axis] * half[axis];
                p[(axis + 1) % 3] = (uv[0] * 2 - 1) * half[(axis + 1) % 3];
                p[(axis + 2) % 3] = (uv[1] * 2 - 1) * half[(axis + 2) % 3];
                out.addVertex(pose, cx + p[0], p[1], p[2]).setColor(255, 255, 255, 255).setUv(uv[0], uv[1])
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, n[0], n[1], n[2]);
            }
        }
    }

    @Override
    public ResourceLocation getTextureLocation(SatelliteEntity sat) {
        return BODY;
    }
}
