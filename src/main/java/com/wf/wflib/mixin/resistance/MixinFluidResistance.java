package com.wf.wflib.mixin.resistance;

import com.wf.wflib.resistance.FixedResistance;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Fluid.class)
public abstract class MixinFluidResistance implements FixedResistance {
    @Unique
    private boolean wflib$fixed;

    @Unique
    private float wflib$resistance;

    @Override
    public boolean wflib$fixed() {
        return wflib$fixed;
    }

    @Override
    public float wflib$resistance() {
        return wflib$resistance;
    }

    @Override
    public void wflib$fix(float resistance) {
        wflib$resistance = resistance;
        wflib$fixed = true;
    }
}
