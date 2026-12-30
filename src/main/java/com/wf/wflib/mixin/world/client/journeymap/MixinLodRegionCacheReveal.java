package com.wf.wflib.mixin.world.client.journeymap;

import com.mojang.blaze3d.platform.NativeImage;

import com.wf.wflib.world.WorldSystem;
import com.wf.wflib.world.reveal.client.journeymap.JourneyMapReveal;

import journeymap.client.model.region.LodRegionCache;
import journeymap.client.texture.LodTexture;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = LodRegionCache.class, remap = false)
public abstract class MixinLodRegionCacheReveal {

    @Inject(method = "generateLodTexture", at = @At("HEAD"), cancellable = true, remap = false)
    private void wflib$paint(LodRegionCache.LodKey key, CallbackInfoReturnable<LodTexture> cir) {
        if (WorldSystem.active()) {
            NativeImage tile = JourneyMapReveal.tile(key.coord(), key.mapType(), key.lodLevel());
            if (tile != null) {
                cir.setReturnValue(new LodTexture(tile));
            }
        }
    }
}
