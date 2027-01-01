package com.wf.wflib.mixin.world;

import dev.worldgen.lithostitched.duck.mnbs.MNBSPLDuck;

import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;

/** Lithostitched sets its Optional only while decoding: null on a list built in code => encoding it throws. */
@Mixin(MultiNoiseBiomeSourceParameterList.class)
public abstract class MixinBiomeSourceListMigration {

    @Inject(method = "<init>", at = @At("RETURN"))
    private void wflib$noMigration(CallbackInfo ci) {
        ((MNBSPLDuck) this).lithostitched$setMigrationBiome(Optional.empty());
    }
}
