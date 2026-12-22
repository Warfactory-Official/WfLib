package com.wf.wflib.mixin.world.dynamictrees;

import com.dtteam.dynamictrees.api.worldgen.LevelContext;
import com.dtteam.dynamictrees.systems.poissondisc.PoissonDisc;
import com.dtteam.dynamictrees.worldgen.BiomeDatabase;
import com.dtteam.dynamictrees.worldgen.feature.DynamicTreeFeature;
import com.wf.wflib.world.WorldSystem;
import com.wf.wflib.world.road.RoadSetback;

import net.minecraft.core.BlockPos;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** One feature per chunk places every tree => {@code ConfiguredFeatureRoadSetbackMixin} sees only the chunk origin. */
@Mixin(value = DynamicTreeFeature.class, remap = false)
public abstract class DynamicTreeFeatureRoadSetbackMixin {

    @Inject(method = "generateTree", at = @At("HEAD"), cancellable = true, remap = false)
    private void wflib$roadSetback(LevelContext context, BiomeDatabase.EntryReader entry, PoissonDisc disc, BlockPos origin,
                                    BlockPos ground, CallbackInfoReturnable<DynamicTreeFeature.GeneratorResult> cir) {
        if (WorldSystem.active() && RoadSetback.refusesTree(context.accessor(), ground, disc.radius + 1)) {
            cir.setReturnValue(DynamicTreeFeature.GeneratorResult.NO_TREE);
        }
    }
}
