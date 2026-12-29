package com.wf.wflib.mixin.world;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.wf.wflib.world.sea.SeaLevel;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Level.class)
abstract class MixinLevelSeaLevel {

    @Shadow
    public abstract ResourceKey<Level> dimension();

    @ModifyReturnValue(method = "getSeaLevel", at = @At("RETURN"))
    private int wflib$generatorSeaLevel(int stock) {
        return dimension() == Level.OVERWORLD ? SeaLevel.overworld() : stock;
    }
}
