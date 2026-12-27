package com.wf.wflib.flag.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.wflib.flag.api.Breeze;
import com.wf.wflib.flag.api.FlagEntity;
import com.wf.wflib.flag.api.client.FlagImages;
import com.wf.wflib.flag.api.client.FlagRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;

final class FlagEntityRenderer extends EntityRenderer<FlagEntity> {
    /** Cosine of a pole's lean above which its cloth turns with the wind. */
    private static final float UPRIGHT = 0.95f;
    private final Matrix4f pose = new Matrix4f();
    private final Vector3f up = new Vector3f();

    FlagEntityRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(FlagEntity flag, float yaw, float partialTick, PoseStack poseStack, MultiBufferSource buffers, int light) {
        pose.set(poseStack.last().pose()).rotate(flag.facing());
        if (flag.painted()) {
            FlagRenderer.painted(pose, flag.choice().image(), flag.factionFlag(), flag.roomWidth(), flag.roomHeight(), light);
            return;
        }
        long time = flag.level().getGameTime();
        int seed = flag.getId() * 37;
        if (flag.choice().banner()) {
            FlagRenderer.stillBanner(pose, flag.choice(), flag.factionFlag(), time, partialTick, seed, light);
            return;
        }
        float heading = 0;
        if (flag.facing().transform(up.set(0, 1, 0)).y > UPRIGHT) {
            Vector3f wind = flag.facing().transformInverse(Breeze.at(time + (double) partialTick));
            heading = (float) Math.atan2(-wind.z, wind.x);
        }
        FlagRenderer.stillCloth(pose, flag.choice(), flag.factionFlag(), time, partialTick, seed, heading, light);
    }

    @Override
    public ResourceLocation getTextureLocation(FlagEntity flag) {
        return FlagImages.texture(flag.choice().image(), flag.factionFlag());
    }
}
