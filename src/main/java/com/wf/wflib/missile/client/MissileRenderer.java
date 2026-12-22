package com.wf.wflib.missile.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import com.wf.wflib.round.api.client.RoundRenderer;
import com.wf.wflib.round.api.client.RoundRenderers;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import com.wf.wflib.missile.api.MissileEntity;
import com.wf.wflib.core.api.WFLib;
import net.minecraft.client.renderer.MultiBufferSource;
import com.wf.wflib.platform.ids.Ids;

public class MissileRenderer extends EntityRenderer<MissileEntity> {

    public MissileRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public ResourceLocation getTextureLocation(MissileEntity entity) {
        return Ids.of(WFLib.MODID, "textures/entity/missile.png");
    }

    /** {@link MissileEntity#getLook} with a {@link RoundRenderer}: drawn here, not by {@code MissileVisual}. */
    @Override
    public void render(MissileEntity entity, float entityYaw, float partialTicks,
                       PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
        ResourceLocation look = entity.getLook();
        RoundRenderer renderer = look == null ? null : RoundRenderers.get(look);
        if (renderer == null || !renderer.hasLook()) {
            return;
        }
        Vec3 travel = entity.position().subtract(entity.xo, entity.yo, entity.zo);
        Vec3 nose = travel.lengthSqr() > 1.0e-8 ? travel.normalize() : entity.getViewVector(partialTicks);
        renderer.render(entity, partialTicks, poseStack, buffer, packedLight, nose);
    }
}
