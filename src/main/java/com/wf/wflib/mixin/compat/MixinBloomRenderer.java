package com.wf.wflib.mixin.compat;

import com.gregtechceu.gtceu.client.bloom.BloomRenderer;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.wf.wflib.cam.api.client.FeedPass;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = BloomRenderer.class, remap = false)
public abstract class MixinBloomRenderer {

    @WrapWithCondition(method = "renderBloom", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/pipeline/RenderTarget;copyDepthFrom(Lcom/mojang/blaze3d/pipeline/RenderTarget;)V"))
    private static boolean wflib$feedOwnsDepth(RenderTarget glow, RenderTarget main) {
        return !FeedPass.active();
    }

    @WrapWithCondition(method = "renderBloom", at = @At(value = "INVOKE",
            target = "Lcom/gregtechceu/gtceu/client/bloom/BloomRenderer;processPostEffect(FLnet/minecraft/util/profiling/ProfilerFiller;)V"))
    private static boolean wflib$noFeedBlur(float partialTicks, ProfilerFiller profiler) {
        return !FeedPass.active();
    }
}
