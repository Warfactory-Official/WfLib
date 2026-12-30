package com.wf.wflib.mixin.world;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import com.wf.wflib.world.WorldSystem;
import com.wf.wflib.world.density.RouterPlan;

import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseRouter;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** {@link RouterPlan} in place of {@code mapAll}. Not with C2ME, whose compiled functions are quick to map. */
@Mixin(NoiseChunk.class)
public abstract class MixinNoiseChunkPlan {

    @Unique
    private NoiseRouter wflib$from;
    @Unique
    private RouterPlan.Wired wflib$wired;

    @Shadow
    private DensityFunction wrapNew(DensityFunction function) {
        throw new AssertionError();
    }

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/levelgen/NoiseRouter;mapAll(Lnet/minecraft/world/level/levelgen/DensityFunction$Visitor;)Lnet/minecraft/world/level/levelgen/NoiseRouter;"))
    private NoiseRouter wflib$wire(NoiseRouter router, DensityFunction.Visitor visitor, Operation<NoiseRouter> original) {
        if (!WorldSystem.active()) {
            return original.call(router, visitor);
        }
        wflib$from = router;
        wflib$wired = RouterPlan.of(router).wire(this::wrapNew);
        return wflib$wired.router();
    }

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/level/levelgen/DensityFunction;mapAll(Lnet/minecraft/world/level/levelgen/DensityFunction$Visitor;)Lnet/minecraft/world/level/levelgen/DensityFunction;"))
    private DensityFunction wflib$cell(DensityFunction cell, DensityFunction.Visitor visitor,
            Operation<DensityFunction> original) {
        return wflib$wired != null ? wflib$wired.cell() : original.call(cell, visitor);
    }

    /** The same functions of the same router: the chunk's own, caches and all. */
    @Inject(method = "cachedClimateSampler", at = @At("HEAD"), cancellable = true)
    private void wflib$climate(NoiseRouter router, List<Climate.ParameterPoint> points,
            CallbackInfoReturnable<Climate.Sampler> cir) {
        if (wflib$wired != null && router == wflib$from) {
            NoiseRouter r = wflib$wired.router();
            cir.setReturnValue(new Climate.Sampler(r.temperature(), r.vegetation(), r.continents(), r.erosion(), r.depth(),
                    r.ridges(), points));
        }
    }
}
