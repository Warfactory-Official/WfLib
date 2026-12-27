package com.wf.wflib.mixin.physics;

import com.wf.wflib.physics.step.TessellateBridge;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Consumer;

/**
 * Region tick end on stock Tessellate >= 1.4: {@code advance} is true once per pass, after the entity and block entity
 * phases, inside the region scope. Gated on mod {@code tessellate}.
 */
@Mixin(targets = "org.texboobcat.tessellate.region.RegionPass", remap = false)
public abstract class MixinRegionPassTickEnd {
    @Inject(method = "advance", at = @At("RETURN"))
    private void wflib$tickEnd(Consumer<?> entityTick, @Coerce Object level, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) {
            TessellateBridge.regionTickEnd((ServerLevel) level);
        }
    }
}
