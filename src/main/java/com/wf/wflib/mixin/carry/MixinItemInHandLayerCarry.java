package com.wf.wflib.mixin.carry;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.wflib.carry.api.Carry;
import com.wf.wflib.carry.api.Shoulder;
import com.wf.wflib.core.api.WFSystems;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Selected hotbar item not drawn in hands full of a load. */
@Mixin(ItemInHandLayer.class)
public abstract class MixinItemInHandLayerCarry {
    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
            at = @At("HEAD"), cancellable = true)
    private void wflib$handsFull(PoseStack pose, MultiBufferSource buffers, int light, LivingEntity entity, float a, float b,
                                 float c, float d, float e, float f, CallbackInfo ci) {
        if (WFSystems.enabled("carry") && entity instanceof Player player && Carry.carrying(player) && !Shoulder.shouldering(player)) {
            ci.cancel();
        }
    }
}
