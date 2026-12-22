package com.wf.wflib.mixin.nameplate;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.nameplate.client.NameplateVisibility;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class MixinEntityRendererNameplate {
    @Inject(method = "renderNameTag", at = @At("HEAD"), cancellable = true)
    private void wflib$hideDistantNameplate(
            Entity entity, Component displayName, PoseStack poseStack, MultiBufferSource buffer, int packedLight,
            float partialTick, CallbackInfo ci) {
        if (WFSystems.enabled("nameplate") && NameplateVisibility.isHidden(entity)) {
            ci.cancel();
        }
    }

    @Redirect(
            method = "renderNameTag",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/client/gui/Font$DisplayMode;SEE_THROUGH:Lnet/minecraft/client/gui/Font$DisplayMode;",
                    opcode = Opcodes.GETSTATIC))
    private Font.DisplayMode wflib$nameplateDisplayMode(
            Entity entity, Component displayName, PoseStack poseStack, MultiBufferSource buffer, int packedLight,
            float partialTick) {
        return WFSystems.enabled("nameplate")
                ? NameplateVisibility.displayMode(entity) : Font.DisplayMode.SEE_THROUGH;
    }
}
