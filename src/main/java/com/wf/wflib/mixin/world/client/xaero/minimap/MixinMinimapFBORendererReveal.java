package com.wf.wflib.mixin.world.client.xaero.minimap;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.wflib.world.WorldSystem;
import com.wf.wflib.world.reveal.client.xaero.XaeroRevealLayer;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.common.minimap.render.MinimapFBORenderer;

/** Snapshot under the minimap chunks: model-view already translated + zoomed, chunk frame {@code block - floored}. */
@Mixin(value = MinimapFBORenderer.class, remap = false)
public abstract class MixinMinimapFBORendererReveal {

    @Inject(method = "renderChunksToFBO", at = @At(value = "INVOKE",
            target = "Lxaero/common/graphics/CustomVertexConsumers;getBetterPVPRenderTypeBuffers()"
                    + "Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;"), remap = false)
    private void wflib$revealUnderlay(CallbackInfo ci, @Local(argsOnly = true) ResourceKey<Level> dimension,
            @Local(argsOnly = true, ordinal = 2) boolean cave, @Local(name = "matrixStack") PoseStack pose,
            @Local(name = "xFloored") int x, @Local(name = "zFloored") int z,
            @Local(name = "radiusBlocks") double radius, @Local(name = "halfMaxVisibleLength") double halfPx) {
        if (!WorldSystem.active() || cave || !Level.OVERWORLD.equals(dimension)) {
            return;
        }
        XaeroRevealLayer.draw(pose.last().pose(), x, z, x - radius, z - radius, x + radius, z + radius,
                radius / halfPx);
    }
}
