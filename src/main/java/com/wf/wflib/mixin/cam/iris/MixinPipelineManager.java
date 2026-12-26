package com.wf.wflib.mixin.cam.iris;

import com.wf.wflib.cam.api.client.FeedPass;
import net.irisshaders.iris.pipeline.PipelineManager;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/** Feed pass = no shaderpack: the pack's pipeline would resize every buffer to the feed and back, each frame. */
@Mixin(value = PipelineManager.class, remap = false)
public abstract class MixinPipelineManager {

    @Shadow
    private WorldRenderingPipeline pipeline;

    /** Iris' own first one: the constructor rewrites the global chunk format. */
    @Unique
    private WorldRenderingPipeline wflib$plain;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void wflib$keepPlain(CallbackInfo ci) {
        wflib$plain = pipeline;
    }

    @Inject(method = {"preparePipeline", "getPipelineNullable"}, at = @At("HEAD"), cancellable = true)
    private void wflib$plainFeed(CallbackInfoReturnable<WorldRenderingPipeline> cir) {
        if (FeedPass.active()) {
            cir.setReturnValue(wflib$plain);
        }
    }

    @Inject(method = "getPipeline", at = @At("HEAD"), cancellable = true)
    private void wflib$plainFeedOptional(CallbackInfoReturnable<Optional<WorldRenderingPipeline>> cir) {
        if (FeedPass.active()) {
            cir.setReturnValue(Optional.of(wflib$plain));
        }
    }
}
