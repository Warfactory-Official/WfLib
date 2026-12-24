package com.wf.wflib.mist.spray.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.mist.api.spray.SprayLook;
import com.wf.wflib.mist.spray.SprayBatch;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;
import com.wf.wflib.platform.ids.Ids;

/** Camera-facing billboard per parcel ({@link SprayLook}), ash / NTM chemical speckle; alpha-blended, glow unlit. */
@EventBusSubscriber(modid = WFLib.MODID, value = Dist.CLIENT)
public final class SprayRenderer {

    private static final ResourceLocation TEXTURE =
            Ids.of(WFLib.MODID, "textures/particle/particle_base.png");
    private static final RenderType LIT = RenderType.entityTranslucent(TEXTURE);
    private static final RenderType GLOW = RenderType.entityTranslucentEmissive(TEXTURE);

    /** Max spin, rad/tick (seed 1). */
    private static final float SPIN_RATE = 0.35F;

    private SprayRenderer() {
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        SprayBatch b = ClientSprays.BATCH;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || b.size == 0) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        float pt = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vector3f up = camera.getUpVector();
        Vector3f left = camera.getLeftVector();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        PoseStack.Pose pose = event.getPoseStack().last();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        if (SprayShader.MATERIAL.ready()) {
            VertexConsumer shaded = null;
            for (int i = 0; i < b.size; i++) {
                SprayLook look = b.look[i];
                if (look == null || look.material() == SprayLook.Material.NONE) {
                    continue;
                }
                float p = Mth.clamp((b.age[i] + pt) / b.jet[i].maxAge(), 0F, 1F);
                float alpha = Mth.lerp(p, look.alpha0(), look.alpha1());
                if (alpha <= 0.004F) {
                    continue;
                }
                if (shaded == null) {
                    shaded = buffers.getBuffer(SprayShader.MATERIAL.type());
                }
                float size = Mth.lerp(p, look.size0(), look.size1());
                double x = b.x[i] + b.vx[i] * pt, y = b.y[i] + b.vy[i] * pt, z = b.z[i] + b.vz[i] * pt;
                int light = look.glow() ? LightTexture.FULL_BRIGHT : LevelRenderer.getLightColor(mc.level, at.set(x, y, z));
                float seed = b.spin[i];
                float angle = seed * Mth.TWO_PI + seed * SPIN_RATE * (b.age[i] + pt);
                // material + seed ride in uv.x (see spray_material.fsh); 16 seeds are plenty of variation
                float cell = look.material().ordinal() + 4F * (int) (seed * 15.99F);
                materialQuad(shaded, pose, (float) (x - cam.x), (float) (y - cam.y), (float) (z - cam.z), up, left,
                        Mth.cos(angle), Mth.sin(angle), size, lerpRgb(look.rgb0(), look.rgb1(), p), alpha, light, cell * 2F);
            }
            if (shaded != null) {
                buffers.endBatch(SprayShader.MATERIAL.type());
            }
        }
        java.util.Set<ResourceLocation> textures = new java.util.LinkedHashSet<>();
        textures.add(TEXTURE);
        for (int i = 0; i < b.size; i++) {
            if (b.look[i] != null && b.look[i].texture() != null) {
                textures.add(b.look[i].texture());
            }
        }
        for (ResourceLocation texture : textures) for (int pass = 0; pass < 2; pass++) {
            boolean glow = pass == 1;
            RenderType type = texture == TEXTURE ? (glow ? GLOW : LIT)
                    : glow ? RenderType.entityTranslucentEmissive(texture) : RenderType.entityTranslucent(texture);
            VertexConsumer out = null;
            for (int i = 0; i < b.size; i++) {
                SprayLook look = b.look[i];
                if (look == null || look.glow() != glow || !(look.texture() == null ? TEXTURE : look.texture()).equals(texture)
                        || SprayShader.MATERIAL.ready() && look.material() != SprayLook.Material.NONE) {
                    continue;
                }
                if (out == null) {
                    out = buffers.getBuffer(type);
                }
                float p = Mth.clamp((b.age[i] + pt) / b.jet[i].maxAge(), 0F, 1F);
                float alpha = Mth.lerp(p, look.alpha0(), look.alpha1());
                if (alpha <= 0.004F) {
                    continue;
                }
                float size = Mth.lerp(p, look.size0(), look.size1());
                int rgb = lerpRgb(look.rgb0(), look.rgb1(), p);
                double x = b.x[i] + b.vx[i] * pt, y = b.y[i] + b.vy[i] * pt, z = b.z[i] + b.vz[i] * pt;
                int light = glow ? LightTexture.FULL_BRIGHT
                        : LevelRenderer.getLightColor(mc.level, at.set(x, y, z));
                float seed = b.spin[i];
                float angle = seed * Mth.TWO_PI + seed * SPIN_RATE * (b.age[i] + pt);
                quad(out, pose, (float) (x - cam.x), (float) (y - cam.y), (float) (z - cam.z), up, left,
                        Mth.cos(angle), Mth.sin(angle), size, rgb, alpha, light);
            }
            if (out != null) {
                buffers.endBatch(type);
            }
        }
    }

    private static int lerpRgb(int a, int b, float p) {
        int r = (int) Mth.lerp(p, a >> 16 & 255, b >> 16 & 255);
        int g = (int) Mth.lerp(p, a >> 8 & 255, b >> 8 & 255);
        int bl = (int) Mth.lerp(p, a & 255, b & 255);
        return r << 16 | g << 8 | bl;
    }

    /** Billboard turned by (cos, sin) about the view axis. */
    private static void quad(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, Vector3f up,
                             Vector3f left, float cos, float sin, float s, int rgb, float alpha, int light) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, bl = rgb & 255, a = (int) (alpha * 255);
        float ux = (up.x() * cos + left.x() * sin) * s, uy = (up.y() * cos + left.y() * sin) * s,
                uz = (up.z() * cos + left.z() * sin) * s;
        float lx = (left.x() * cos - up.x() * sin) * s, ly = (left.y() * cos - up.y() * sin) * s,
                lz = (left.z() * cos - up.z() * sin) * s;
        vertex(out, pose, x + lx + ux, y + ly + uy, z + lz + uz, r, g, bl, a, 0, 0, light);
        vertex(out, pose, x + lx - ux, y + ly - uy, z + lz - uz, r, g, bl, a, 0, 1, light);
        vertex(out, pose, x - lx - ux, y - ly - uy, z - lz - uz, r, g, bl, a, 1, 1, light);
        vertex(out, pose, x - lx + ux, y - ly + uy, z - lz + uz, r, g, bl, a, 1, 0, light);
    }

    /** The same billboard in the particle format: uv.x carries {@code uBase} (material, seed) plus the local u. */
    private static void materialQuad(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, Vector3f up,
                                     Vector3f left, float cos, float sin, float s, int rgb, float alpha, int light,
                                     float uBase) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, bl = rgb & 255, a = (int) (alpha * 255);
        float ux = (up.x() * cos + left.x() * sin) * s, uy = (up.y() * cos + left.y() * sin) * s,
                uz = (up.z() * cos + left.z() * sin) * s;
        float lx = (left.x() * cos - up.x() * sin) * s, ly = (left.y() * cos - up.y() * sin) * s,
                lz = (left.z() * cos - up.z() * sin) * s;
        out.addVertex(pose, x + lx + ux, y + ly + uy, z + lz + uz).setUv(uBase, 0).setColor(r, g, bl, a).setLight(light);
        out.addVertex(pose, x + lx - ux, y + ly - uy, z + lz - uz).setUv(uBase, 1).setColor(r, g, bl, a).setLight(light);
        out.addVertex(pose, x - lx - ux, y - ly - uy, z - lz - uz).setUv(uBase + 1, 1).setColor(r, g, bl, a).setLight(light);
        out.addVertex(pose, x - lx + ux, y - ly + uy, z - lz + uz).setUv(uBase + 1, 0).setColor(r, g, bl, a).setLight(light);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, int r, int g,
                               int b, int a, float u, float v, int light) {
        out.addVertex(pose, x, y, z).setColor(r, g, b, a).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose, 0F, 1F, 0F);
    }
}
