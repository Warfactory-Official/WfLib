package com.wf.wflib.mixin.world.client.journeymap;

import com.mojang.blaze3d.platform.NativeImage;
import com.wf.wflib.world.WorldSystem;
import com.wf.wflib.world.reveal.client.journeymap.JourneyMapReveal;

import journeymap.client.io.RegionImageHandler;
import journeymap.client.model.map.MapType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.File;
import java.util.Set;

@Mixin(value = RegionImageHandler.class, remap = false)
public abstract class MixinRegionImageHandlerReveal {

    @Inject(method = "readRegionImage", at = @At("RETURN"), cancellable = true, remap = false)
    private static void wflib$reveal(File file, CallbackInfoReturnable<NativeImage> cir) {
        if (WorldSystem.active()) {
            cir.setReturnValue(JourneyMapReveal.fill(file, cir.getReturnValue()));
        }
    }

    @Inject(method = "listImageFileNamesForMapType", at = @At("RETURN"), cancellable = true, remap = false)
    private static void wflib$revealListed(File worldDir, MapType type, CallbackInfoReturnable<Set<String>> cir) {
        if (WorldSystem.active()) {
            cir.setReturnValue(JourneyMapReveal.withSnapshot(cir.getReturnValue(), type));
        }
    }
}
