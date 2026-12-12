package com.wf.wflib.mixin.resistance;

import com.wf.wflib.resistance.FixedResistance;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.common.extensions.IFluidStateExtension;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FluidState.class)
public abstract class MixinFluidStateResistance implements IFluidStateExtension {
    @Inject(method = "getExplosionResistance()F", at = @At("HEAD"), cancellable = true)
    private void wflib$fixed(CallbackInfoReturnable<Float> cir) {
        FixedResistance fixed = (FixedResistance) ((FluidState) (Object) this).getType();
        if (fixed.wflib$fixed()) {
            cir.setReturnValue(fixed.wflib$resistance());
        }
    }

    @Override
    public float getExplosionResistance(BlockGetter level, BlockPos pos, Explosion explosion) {
        FluidState self = (FluidState) (Object) this;
        FixedResistance fixed = (FixedResistance) self.getType();
        return fixed.wflib$fixed() ? fixed.wflib$resistance() : self.getType().getExplosionResistance(self, level, pos, explosion);
    }
}
