package com.wf.wflib.mixin.carry;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.wflib.carry.client.CarriedLoad;
import com.wf.wflib.core.api.WFSystems;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class MixinLivingEntityRendererCarry {
    @Shadow
    protected EntityModel<?> model;

    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V"))
    private void wflib$carryArms(LivingEntity entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers,
                                 int light, CallbackInfo ci) {
        if (entity instanceof AbstractClientPlayer player && model instanceof HumanoidModel<?> body && WFSystems.enabled("carry")) {
            CarriedLoad.begin(player, body, partialTick);
        }
    }
}
