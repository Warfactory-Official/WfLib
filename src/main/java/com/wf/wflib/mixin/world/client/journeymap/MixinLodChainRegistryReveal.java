package com.wf.wflib.mixin.world.client.journeymap;

import com.wf.wflib.world.WorldSystem;
import com.wf.wflib.world.reveal.client.journeymap.JourneyMapReveal;

import journeymap.client.model.map.MapType;
import journeymap.client.model.region.LodChainRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;

/** Bootstrapped LOD chain replaces the disk listing as {@code MapRenderer}'s region set. */
@Mixin(value = LodChainRegistry.class, remap = false)
public abstract class MixinLodChainRegistryReveal {

    @Inject(method = "getKnownFilenames", at = @At("RETURN"), cancellable = true, remap = false)
    private void wflib$revealKnown(MapType type, CallbackInfoReturnable<Set<String>> cir) {
        if (WorldSystem.active()) {
            cir.setReturnValue(JourneyMapReveal.withSnapshot(cir.getReturnValue(), type));
        }
    }
}
