package com.wf.wflib.mixin.world;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.wf.wflib.world.sea.SeaLevel;

import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Height cooling follows the sea, else a raised world is snowed in down to the beach. */
@Mixin(Biome.class)
abstract class MixinBiomeSnowLine {

    @ModifyExpressionValue(method = "getHeightAdjustedTemperature", at = @At(value = "CONSTANT", args = "intValue=80"))
    private int wflib$coolingStart(int stock) {
        return SeaLevel.coolingStart();
    }

    @ModifyExpressionValue(method = "getHeightAdjustedTemperature", at = @At(value = "CONSTANT", args = "floatValue=80.0"))
    private float wflib$coolingStart(float stock) {
        return SeaLevel.coolingStart();
    }
}
